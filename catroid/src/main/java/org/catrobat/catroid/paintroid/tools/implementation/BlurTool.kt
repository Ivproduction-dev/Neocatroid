package org.catrobat.catroid.paintroid.tools.implementation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import androidx.test.espresso.idling.CountingIdlingResource
import org.catrobat.catroid.paintroid.command.CommandManager
import org.catrobat.catroid.paintroid.command.implementation.BlurCommand
import org.catrobat.catroid.paintroid.tools.ContextCallback
import org.catrobat.catroid.paintroid.tools.ToolPaint
import org.catrobat.catroid.paintroid.tools.ToolType
import org.catrobat.catroid.paintroid.tools.Workspace
import org.catrobat.catroid.paintroid.tools.drawable.DrawableFactory
import org.catrobat.catroid.paintroid.tools.drawable.DrawableShape
import org.catrobat.catroid.paintroid.tools.helper.BoxBlur
import org.catrobat.catroid.paintroid.tools.options.ShapeToolOptionsView
import org.catrobat.catroid.paintroid.tools.options.ToolOptionsViewController

private const val BUNDLE_BLUR_PREVIEW = "BLUR_PREVIEW"
private const val PREVIEW_MARGIN = 64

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
    private var preview: Bitmap? = null
    private val previewBounds = Rect()
    private var previewGeneration = 0
    private var previewRadius = 0
    private val bitmapPaint = Paint().apply { isFilterBitmap = false }

    private fun selection() = BlurCommand(
        getBaseShape(), toolPosition.x, toolPosition.y, boxWidth, boxHeight, boxRotation, shapeOutlineWidth
    )

    fun hasPendingBlur() = selection() != inactiveSelection

    fun dismissPreview() {
        inactiveSelection = selection()
    }

    fun drawLayer(canvas: Canvas, source: Bitmap, layerPaint: Paint) {
        val command = selection()
        val bounds = if (command == inactiveSelection) null else command.bounds(source)
        if (bounds == null || !bounds.intersect(canvas.clipBounds)) {
            preview?.recycle()
            preview = null
            canvas.drawBitmap(source, 0f, 0f, layerPaint)
        } else {
            val blurred = getPreview(source, bounds, command.radius)
            val saveCount = canvas.save()
            canvas.clipRect(0, 0, source.width, source.height)
            canvas.saveLayer(null, layerPaint)
            canvas.drawBitmap(source, 0f, 0f, bitmapPaint)
            command.drawBlur(canvas, blurred, previewBounds)
            canvas.restoreToCount(saveCount)
        }
        draw(canvas)
    }

    private fun getPreview(source: Bitmap, bounds: Rect, radius: Int): Bitmap {
        val cached = preview
        if (cached != null && previewGeneration == source.generationId &&
            previewRadius == radius && previewBounds.contains(bounds)) {
            return cached
        }
        cached?.recycle()
        previewBounds.set(bounds)
        previewBounds.inset(-PREVIEW_MARGIN, -PREVIEW_MARGIN)
        previewBounds.intersect(0, 0, source.width, source.height)
        previewGeneration = source.generationId
        previewRadius = radius
        return BoxBlur(source, previewBounds, radius).render().also { preview = it }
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
        if (!layer.isVisible || command.bounds(layer.bitmap) == null) return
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
