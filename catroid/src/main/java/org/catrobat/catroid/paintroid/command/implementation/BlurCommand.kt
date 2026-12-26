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
    init {
        require(radius in 1..100)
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
            setTranslate(region.left - x, region.top - y)
            postRotate(-rotation)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = false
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

    override fun run(canvas: Canvas, layerModel: LayerContracts.Model) {
        val source = layerModel.currentLayer?.bitmap ?: return
        val region = bounds(source) ?: return
        val blurred = BoxBlur(source, region, radius).render()
        drawBlur(canvas, blurred, region)
        blurred.recycle()
    }

    override fun freeResources() = Unit
}
