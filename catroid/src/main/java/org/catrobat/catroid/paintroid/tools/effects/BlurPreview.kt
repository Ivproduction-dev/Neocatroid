package org.catrobat.catroid.paintroid.tools.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import org.catrobat.catroid.paintroid.command.implementation.BlurCommand
import org.catrobat.catroid.paintroid.tools.drawable.DrawableShape
import org.catrobat.catroid.paintroid.tools.helper.BlurBuffers
import org.catrobat.catroid.paintroid.tools.helper.BoxBlur
import kotlin.math.roundToInt

private const val PAN_MARGIN = 64
private const val PADDING = BlurCommand.MAX_RADIUS + PAN_MARGIN

internal class BlurPreview(lock: Any, invalidate: (() -> Unit)? = null) {
    private val input = PreviewInput(lock)
    private val queue = PreviewQueue<Int>(invalidate, ::render)
    private val buffers = BlurBuffers()
    private var integral = IntArray(0)
    private var pixels = IntArray(0)
    private var generation = 0
    @Volatile private var window = Rect()
    private val originalPaint = Paint().apply { isFilterBitmap = false }
    private val scaledPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun prepare(source: Bitmap, command: BlurCommand, bounds: Rect) {
        val required = command.paddedBounds(source, bounds)
        val previous = window
        val canShowExact = required.pixelCount() <= PREVIEW_PIXELS
        if (!previous.contains(required) || previous.right > source.width || previous.bottom > source.height ||
            canShowExact && previous.pixelCount() > PREVIEW_PIXELS) {
            var padding = PADDING
            var area = command.paddedBounds(source, bounds, padding)
            while (canShowExact && area.pixelCount() > PREVIEW_PIXELS) {
                padding = (padding + command.radius) / 2
                area = command.paddedBounds(source, bounds, padding)
            }
            window = area
        }
        val key = PreviewKey(source, window, command.radius)
        val scaledRadius = (command.radius * key.scale).roundToInt().coerceAtLeast(1)
        queue.request(if (scaledRadius == command.radius) key else key.copy(command = scaledRadius))
    }

    private fun Rect.pixelCount() = width().toLong() * height()

    private fun render(key: PreviewKey<Int>, frame: FilterFrame, cancelled: () -> Boolean): Boolean {
        val source = input.read(key) ?: return false
        if (cancelled()) return false
        val w = source.width
        val h = source.height
        val target = frame.layer.buffer(w, h)
        frame.layer = target
        if (!NativeFilters.available) {
            return BoxBlur(source, Rect(0, 0, w, h), key.command).renderInto(target, buffers, source, cancelled)
        }
        val rebuild = generation != source.generationId || generation == 0
        if (rebuild) {
            val size = (w + 1) * (h + 1) * 4
            if (integral.size < size) integral = IntArray(size)
            if (pixels.size < w * h) pixels = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)
        }
        NativeFilters.previewBlur(pixels, integral, w, h, key.command, rebuild)
        generation = source.generationId
        if (cancelled()) return false
        target.setPixels(pixels, 0, w, 0, 0, w, h)
        return true
    }

    fun draw(canvas: Canvas, source: Bitmap, paint: Paint, command: BlurCommand, bounds: Rect) = queue.draw { frame ->
        val blurred = requireNotNull(frame.layer)
        val save = canvas.save()
        canvas.clipOutRect(bounds)
        canvas.drawBitmap(source, 0f, 0f, paint)
        canvas.restoreToCount(save)
        canvas.save()
        canvas.clipRect(bounds)
        if (command.shape == DrawableShape.RECTANGLE && command.rotation == 0f &&
            command.x - command.width / 2 == bounds.left.toFloat() && command.y - command.height / 2 == bounds.top.toFloat() &&
            command.width == bounds.width().toFloat() && command.height == bounds.height().toFloat()) {
            scaledPaint.alpha = paint.alpha
            val scaled = blurred.width != frame.area.width() || blurred.height != frame.area.height()
            canvas.drawBitmap(blurred, null, frame.area, if (scaled) scaledPaint else paint)
        } else {
            canvas.saveLayer(null, paint)
            canvas.drawBitmap(source, 0f, 0f, originalPaint)
            command.drawBlur(canvas, blurred, frame.area)
        }
        canvas.restoreToCount(save)
    }

    fun take(source: Bitmap, command: BlurCommand, bounds: Rect): FilterFrame? {
        val area = window
        if (!area.contains(command.paddedBounds(source, bounds))) return null
        return queue.take(source, command.radius, area)
    }

    fun clear() = queue.clear()
}
