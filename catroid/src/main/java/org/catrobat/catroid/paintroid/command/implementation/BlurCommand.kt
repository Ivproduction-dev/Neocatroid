package org.catrobat.catroid.paintroid.command.implementation

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import org.catrobat.catroid.paintroid.command.Command
import org.catrobat.catroid.paintroid.contract.LayerContracts
import org.catrobat.catroid.paintroid.tools.drawable.DrawableFactory
import org.catrobat.catroid.paintroid.tools.drawable.DrawableShape
import org.catrobat.catroid.paintroid.tools.effects.FilterFrame
import org.catrobat.catroid.paintroid.tools.helper.BlurBuffers
import org.catrobat.catroid.paintroid.tools.helper.BoxBlur

data class BlurCommand(
    val shape: DrawableShape,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotation: Float,
    val radius: Int
) : Command {
    @Transient internal var prepared: FilterFrame? = null

    companion object {
        const val MAX_RADIUS = 100
    }

    init {
        require(radius in 1..MAX_RADIUS)
    }

    private fun shapeRect() = RectF(-width / 2, -height / 2, width / 2, height / 2)

    fun bounds(source: Bitmap): Rect? {
        if (width <= 0f || height <= 0f) return null
        val rect = shapeRect()
        Matrix().apply { setRotate(rotation) }.mapRect(rect)
        rect.offset(x, y)
        val bounds = Rect()
        rect.roundOut(bounds)
        return bounds.takeIf { !it.isEmpty && it.intersect(0, 0, source.width, source.height) }
    }

    fun drawBlur(canvas: Canvas, blurred: Bitmap, region: Rect) {
        val textureToShape = Matrix().apply {
            setScale(region.width().toFloat() / blurred.width, region.height().toFloat() / blurred.height)
            postTranslate(region.left - x, region.top - y)
            postRotate(-rotation)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = blurred.width != region.width() || blurred.height != region.height()
            shader = BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(textureToShape)
            }
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
        }
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(rotation)
        DrawableFactory().createDrawable(shape).draw(canvas, shapeRect(), paint)
        canvas.restore()
    }

    internal fun paddedBounds(source: Bitmap, bounds: Rect, padding: Int = radius) = Rect(bounds).apply {
        inset(-padding, -padding)
        intersect(0, 0, source.width, source.height)
    }

    internal fun prepare(model: LayerContracts.Model) {
        if (prepared != null) return
        val source = synchronized(model) { model.currentLayer?.bitmap } ?: return
        val region = bounds(source) ?: return
        val generation = source.generationId
        val output = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
        val completed = BoxBlur(source, region, radius).renderInto(output, BlurBuffers(), model) {
            source.isRecycled || source.generationId != generation
        }
        if (!completed) return output.recycle()
        prepared = FilterFrame().also {
            it.bind(source, region, generation)
            it.layer = output
        }
    }

    override fun run(canvas: Canvas, layerModel: LayerContracts.Model) {
        val frame = prepared
        prepared = null
        try {
            val source = layerModel.currentLayer?.bitmap ?: return
            val region = bounds(source) ?: return
            val cached = frame?.takeIf { it.fits(source, it.area) && it.area.contains(region) }
            val blurred = cached?.layer ?: BoxBlur(source, region, radius).render()
            try {
                drawBlur(canvas, blurred, cached?.area ?: region)
            } finally {
                if (cached == null) blurred.recycle()
            }
        } finally {
            frame?.release()
        }
    }

    override fun freeResources() {
        prepared?.release()
        prepared = null
    }
}
