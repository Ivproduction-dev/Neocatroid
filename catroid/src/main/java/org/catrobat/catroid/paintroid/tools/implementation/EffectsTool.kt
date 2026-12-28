package org.catrobat.catroid.paintroid.tools.implementation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.os.Bundle
import androidx.test.espresso.idling.CountingIdlingResource
import org.catrobat.catroid.R
import org.catrobat.catroid.paintroid.command.CommandManager
import org.catrobat.catroid.paintroid.command.implementation.EffectsCommand
import org.catrobat.catroid.paintroid.common.MAX_LAYERS
import org.catrobat.catroid.paintroid.tools.ContextCallback
import org.catrobat.catroid.paintroid.tools.Tool
import org.catrobat.catroid.paintroid.tools.ToolPaint
import org.catrobat.catroid.paintroid.tools.ToolType
import org.catrobat.catroid.paintroid.tools.Workspace
import org.catrobat.catroid.paintroid.tools.effects.Effect
import org.catrobat.catroid.paintroid.tools.effects.EffectCoverage
import org.catrobat.catroid.paintroid.tools.effects.EffectsPreview
import org.catrobat.catroid.paintroid.tools.effects.EffectsState
import org.catrobat.catroid.paintroid.tools.options.EffectsToolOptionsView
import org.catrobat.catroid.paintroid.tools.options.ToolOptionsViewController
import org.catrobat.catroid.paintroid.tools.options.ToolOptionsVisibilityController
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val BUNDLE_EFFECTS = "PAINTROID_EFFECTS"
private const val BUNDLE_EDITED = "PAINTROID_EFFECTS_EDITED"

class EffectsTool(
    private val options: EffectsToolOptionsView,
    contextCallback: ContextCallback,
    toolOptionsViewController: ToolOptionsViewController,
    toolPaint: ToolPaint,
    workspace: Workspace,
    idlingResource: CountingIdlingResource,
    commandManager: CommandManager,
    override var drawTime: Long
) : BaseToolWithRectangleShape(
    contextCallback, toolOptionsViewController, toolPaint, workspace, idlingResource, commandManager
), EffectsToolOptionsView.Callback {
    override val toolType = ToolType.EFFECTS
    @Volatile override var state = EffectsState()
        private set
    @Volatile override var comparing = false
        private set
    @Volatile private var interactive = false
    @Volatile private var movingCenter = false
    private var movingBox = false
    private val boxAtTouchDown = Bundle()
    private var stateAtTouchDown = state
    private var edited = false
    private var editedAtTouchDown = false
    private val preview = EffectsPreview(workspace.layerModel, workspace::invalidate)
    private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init {
        boxWidth = workspace.width * 0.65f
        boxHeight = workspace.height * 0.65f
        toolPosition.set(workspace.width / 2f, workspace.height / 2f)
        options.setCallback(this)
        toolOptionsViewController.setCallback(object : ToolOptionsVisibilityController.Callback {
            override fun onHide() {
                if (comparing) showOriginal(false)
            }

            override fun onShow() = Unit
        })
        workspace.bitmapOfCurrentLayer?.let(options::setSource)
        options.refresh(true)
        toolOptionsViewController.showDelayed()
    }

    override fun update(next: EffectsState, rebuildControls: Boolean) {
        val selectedMono = Effect.MONO in next.settings.enabled && Effect.MONO !in state.settings.enabled
        val toggledCombineOnly = next.combine != state.combine && next.settings == state.settings
        edited = next.settings.enabled.isNotEmpty() && (edited || !toggledCombineOnly)
        comparing = false
        state = next
        if (selectedMono && workspace.bitmapOfCurrentLayer?.let { preview.isEmpty(it, selection()) } == true) {
            showEmptyHint()
        }
        refresh(rebuildControls)
    }

    private fun showEmptyHint() {
        contextCallback.showNotification(if (state.selectionOnly) R.string.pocketpaint_fx_empty_area else R.string.pocketpaint_empty_layer_hint)
    }

    private fun refresh(rebuildControls: Boolean) {
        if (!comparing && command() != null) {
            toolOptionsViewController.showCheckmark()
        } else {
            toolOptionsViewController.hideCheckmark()
        }
        options.refresh(rebuildControls)
        workspace.invalidate()
    }

    override fun showOriginal(show: Boolean) {
        comparing = show
        refresh(false)
    }

    override fun setAdjusting(adjusting: Boolean) {
        interactive = adjusting
        if (!adjusting) workspace.invalidate()
    }

    private fun area(): Rect {
        if (!state.selectionOnly) return Rect(0, 0, workspace.width, workspace.height)
        return Rect(
            (toolPosition.x - boxWidth / 2).roundToInt().coerceIn(0, workspace.width),
            (toolPosition.y - boxHeight / 2).roundToInt().coerceIn(0, workspace.height),
            (toolPosition.x + boxWidth / 2).roundToInt().coerceIn(0, workspace.width),
            (toolPosition.y + boxHeight / 2).roundToInt().coerceIn(0, workspace.height)
        )
    }

    private fun selection() = if (state.selectionOnly) area() else null

    private fun command(): EffectsCommand? {
        val settings = state.settings
        if (!settings.editsLayer && !settings.addsLayer) return null
        val selection = selection()
        if (selection?.isEmpty == true) return null
        return EffectsCommand(settings, selection)
    }

    fun previewFor(source: Bitmap): EffectsPreview? {
        if (comparing) return null
        val command = command()
        if (command == null) {
            preview.clear()
            return null
        }
        preview.prepare(source, command, interactive)
        return preview
    }

    override fun onClickOnButton() {
        applyPendingEffect()
    }

    // Opening the panel shows a sample vignette. Only explicit confirmation should keep that sample.
    internal fun hasPendingChanges() = edited && command() != null

    internal fun applyPendingEffect(): Boolean {
        val command = command() ?: return true
        val layer = workspace.layerModel.currentLayer ?: return false
        if (comparing) return false
        if (!layer.isVisible) {
            contextCallback.showNotification(R.string.no_tools_on_hidden_layer)
            return false
        }
        val withoutTone = command.settings.copy(enabled = command.settings.enabled - Effect.MONO)
        if (!withoutTone.addsLayer && (!withoutTone.editsLayer || withoutTone.coverage == EffectCoverage.DRAWING) &&
            preview.isEmpty(layer.bitmap, command.selection)) {
            showEmptyHint()
            dismissPreview()
            return true
        }
        if (command.settings.addsLayer && workspace.layerModel.layerCount >= MAX_LAYERS) {
            contextCallback.showNotification(R.string.layer_too_many_layers)
            return false
        }
        command.prepared = preview.take(layer.bitmap, command)
        dismissPreview()
        commandManager.addCommand(command)
        return true
    }

    fun dismissPreview() {
        preview.clear()
        update(state.copy(settings = state.settings.copy(enabled = emptySet())), false)
    }

    private fun editingCenter() = state.selected == Effect.VIGNETTE && Effect.VIGNETTE in state.settings.enabled

    private fun center(area: Rect): PointF {
        val vignette = state.settings.vignette
        return PointF(area.left + area.width() * vignette.centerX, area.top + area.height() * vignette.centerY)
    }

    private fun placeCenter(point: PointF) {
        val bounds = area()
        if (bounds.isEmpty) return
        val settings = state.settings
        val vignette = settings.vignette.copy(
            centerX = ((point.x - bounds.left) / bounds.width()).coerceIn(0f, 1f),
            centerY = ((point.y - bounds.top) / bounds.height()).coerceIn(0f, 1f)
        )
        state = state.copy(settings = settings.copy(vignette = vignette))
        edited = true
        workspace.invalidate()
    }

    override fun handleDown(coordinate: PointF?): Boolean {
        if (coordinate == null) return false
        if (comparing) showOriginal(false)
        stateAtTouchDown = state
        editedAtTouchDown = edited
        val center = center(area())
        movingCenter = editingCenter() && (!state.selectionOnly ||
            hypot(coordinate.x - center.x, coordinate.y - center.y) <= getInverselyProportionalSizeForZoom(20f))
        movingBox = state.selectionOnly && !movingCenter
        if (movingBox) {
            super.onSaveInstanceState(boxAtTouchDown)
            return super.handleDown(coordinate)
        }
        if (movingCenter) placeCenter(coordinate)
        return movingCenter
    }

    override fun handleMove(coordinate: PointF?, shouldAnimate: Boolean): Boolean {
        if (coordinate == null || (!movingCenter && !movingBox)) return false
        interactive = true
        if (movingBox) {
            edited = true
            return super.handleMove(coordinate, shouldAnimate)
        }
        placeCenter(coordinate)
        return true
    }

    override fun handleUp(coordinate: PointF?): Boolean {
        if (movingCenter && coordinate != null) placeCenter(coordinate)
        if (movingBox) {
            super.handleUp(coordinate)
            refresh(false)
        }
        movingBox = false
        movingCenter = false
        setAdjusting(false)
        return true
    }

    override fun handleDownAnimations(coordinate: PointF?) = Unit
    override fun handleUpAnimations(coordinate: PointF?) = Unit
    override fun toolPositionCoordinates(coordinate: PointF) = coordinate

    override fun draw(canvas: Canvas) {
        if (comparing) return
        if (state.selectionOnly) super.draw(canvas)
        if (editingCenter() && (movingCenter || state.selectionOnly)) {
            val center = center(area())
            val unit = getInverselyProportionalSizeForZoom(1f)
            marker.color = Color.BLACK
            marker.strokeWidth = 4 * unit
            canvas.drawCircle(center.x, center.y, 7 * unit, marker)
            marker.color = Color.WHITE
            marker.strokeWidth = 2 * unit
            canvas.drawCircle(center.x, center.y, 7 * unit, marker)
        }
    }

    override fun resetInternalState(stateChange: Tool.StateChange) {
        if (stateChange == Tool.StateChange.MOVE_CANCELED) {
            if (movingBox) super.onRestoreInstanceState(boxAtTouchDown)
            if (movingCenter) state = stateAtTouchDown
            if (movingBox || movingCenter) edited = editedAtTouchDown
            handleUp(null)
        } else {
            workspace.bitmapOfCurrentLayer?.let(options::setSource)
        }
    }

    override fun onSaveInstanceState(bundle: Bundle?) {
        super.onSaveInstanceState(bundle)
        bundle?.putSerializable(BUNDLE_EFFECTS, state)
        bundle?.putBoolean(BUNDLE_EDITED, edited)
    }

    override fun onRestoreInstanceState(bundle: Bundle?) {
        super.onRestoreInstanceState(bundle)
        bundle ?: return
        val restored = bundle.getSerializable(BUNDLE_EFFECTS) as? EffectsState ?: return
        state = restored
        edited = bundle.getBoolean(BUNDLE_EDITED)
        refresh(true)
    }
}
