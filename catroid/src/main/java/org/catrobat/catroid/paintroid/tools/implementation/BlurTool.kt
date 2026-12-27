package org.catrobat.catroid.paintroid.tools.implementation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import androidx.test.espresso.idling.CountingIdlingResource
import org.catrobat.catroid.R
import org.catrobat.catroid.paintroid.command.CommandManager
import org.catrobat.catroid.paintroid.command.implementation.BlurCommand
import org.catrobat.catroid.paintroid.tools.ContextCallback
import org.catrobat.catroid.paintroid.tools.ToolPaint
import org.catrobat.catroid.paintroid.tools.ToolType
import org.catrobat.catroid.paintroid.tools.Workspace
import org.catrobat.catroid.paintroid.tools.drawable.DrawableFactory
import org.catrobat.catroid.paintroid.tools.drawable.DrawableShape
import org.catrobat.catroid.paintroid.tools.effects.BlurPreview
import org.catrobat.catroid.paintroid.tools.effects.LayerContent
import org.catrobat.catroid.paintroid.tools.options.ShapeToolOptionsView
import org.catrobat.catroid.paintroid.tools.options.ToolOptionsViewController

private const val BUNDLE_BLUR_PREVIEW = "BLUR_PREVIEW"

class BlurTool(
    shapeToolOptionsView: ShapeToolOptionsView,
    contextCallback: ContextCallback,
    toolOptionsViewController: ToolOptionsViewController,
    toolPaint: ToolPaint,
    workspace: Workspace,
    idlingResource: CountingIdlingResource,
    commandManager: CommandManager,
    drawTime: Long
) : ShapeTool(
    shapeToolOptionsView, contextCallback, toolOptionsViewController, toolPaint,
    workspace, idlingResource, commandManager, drawTime, ToolType.BLUR
) {
    @Volatile private var inactiveSelection: BlurCommand? = null
    private val preview = BlurPreview(workspace.layerModel, workspace::invalidate)
    private val content = LayerContent()

    init {
        workspace.bitmapOfCurrentLayer?.let { showHintIfEmpty(it) }
    }

    private fun showHintIfEmpty(source: Bitmap): Boolean {
        if (!synchronized(workspace.layerModel) { content.isEmpty(source) }) return false
        contextCallback.showNotification(R.string.pocketpaint_empty_layer_hint)
        return true
    }

    private fun selection() = BlurCommand(
        getBaseShape(), toolPosition.x, toolPosition.y, boxWidth, boxHeight, boxRotation, shapeOutlineWidth
    )

    fun hasPendingBlur() = selection() != inactiveSelection

    fun dismissPreview() {
        inactiveSelection = selection()
        preview.clear()
    }

    fun drawLayer(canvas: Canvas, source: Bitmap, layerPaint: Paint) {
        val command = selection()
        val bounds = if (command == inactiveSelection) null else command.bounds(source)
        if (bounds == null || !Rect.intersects(bounds, canvas.clipBounds)) {
            canvas.drawBitmap(source, 0f, 0f, layerPaint)
        } else {
            preview.prepare(source, command, bounds)
            val shown = preview.draw(canvas, source, layerPaint, command, bounds)
            if (!shown) canvas.drawBitmap(source, 0f, 0f, layerPaint)
        }
        draw(canvas)
    }

    override fun drawBitmap(canvas: Canvas, boxWidth: Float, boxHeight: Float) {
        val shape = getBaseShape()
        if (shape == DrawableShape.RECTANGLE || shape == DrawableShape.PIXEL || !hasPendingBlur()) return
        val rect = RectF(-boxWidth / 2, -boxHeight / 2, boxWidth / 2, boxHeight / 2)
        linePaint.color = secondaryShapeColor
        linePaint.strokeWidth = toolStrokeWidth
        DrawableFactory().createDrawable(shape).draw(canvas, rect, linePaint)
    }

    override fun onClickOnButton() {
        val layer = workspace.layerModel.currentLayer ?: return
        val command = selection()
        if (!layer.isVisible || showHintIfEmpty(layer.bitmap)) return
        val bounds = command.bounds(layer.bitmap) ?: return
        command.prepared = preview.take(layer.bitmap, command, bounds)
        preview.clear()
        inactiveSelection = command
        commandManager.addCommand(command)
        highlightBox()
    }

    override fun onSaveInstanceState(bundle: Bundle?) {
        super.onSaveInstanceState(bundle)
        bundle?.putBoolean(BUNDLE_BLUR_PREVIEW, hasPendingBlur())
    }

    override fun onRestoreInstanceState(bundle: Bundle?) {
        super.onRestoreInstanceState(bundle)
        if (bundle?.getBoolean(BUNDLE_BLUR_PREVIEW, true) == false) dismissPreview()
        createAndSetShapeSizeText(boxWidth, boxHeight)
    }
}
