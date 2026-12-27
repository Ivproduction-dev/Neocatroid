package org.catrobat.catroid.paintroid.tools.helper

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import org.catrobat.catroid.paintroid.tools.effects.NativeFilters

internal class BlurBuffers {
    var enter = IntArray(0)
    var leave = IntArray(0)
    var sums = IntArray(0)
    var output = IntArray(0)

    fun resize(stride: Int, rows: Int) {
        if (enter.size < stride * rows) {
            enter = IntArray(stride * rows)
            leave = IntArray(enter.size)
            output = IntArray(enter.size)
        }
        if (sums.size < stride * 4) sums = IntArray(stride * 4) else sums.fill(0)
    }
}

internal class BoxBlur(private val source: Bitmap, private val bounds: Rect, private val radius: Int) {
    private val left = maxOf(0, bounds.left - radius)
    private val stride = minOf(source.width, bounds.right + radius) - left
    private val width = bounds.width()
    private val offset = bounds.left - left
    private val rows = (65536 / stride).coerceIn(1, 32)

    fun render(): Bitmap = Bitmap.createBitmap(width, bounds.height(), Bitmap.Config.ARGB_8888).also {
        renderInto(it, BlurBuffers(), source) { false }
    }

    fun renderInto(target: Bitmap, buffers: BlurBuffers, lock: Any, cancelled: () -> Boolean): Boolean {
        buffers.resize(stride, rows)
        var y = maxOf(0, bounds.top - radius - 1)
        val initialEnd = minOf(source.height, bounds.top + radius)
        while (y < initialEnd) {
            if (cancelled()) return false
            val count = minOf(rows, initialEnd - y)
            read(buffers.enter, y, count, lock)
            for (i in 0 until count) accumulate(buffers.sums, buffers.enter, i * stride, 1)
            y += count
        }
        y = bounds.top
        while (y < bounds.bottom) {
            if (cancelled()) return false
            val count = minOf(rows, bounds.bottom - y)
            read(buffers.enter, y + radius, count, lock)
            read(buffers.leave, y - radius - 1, count, lock)
            if (NativeFilters.available) {
                NativeFilters.blur(buffers.enter, buffers.leave, buffers.sums, buffers.output,
                    stride, offset, width, radius, y, count, source.height)
            } else {
                for (i in 0 until count) {
                    accumulate(buffers.sums, buffers.enter, i * stride, 1)
                    accumulate(buffers.sums, buffers.leave, i * stride, -1)
                    val height = minOf(source.height, y + i + radius + 1) - maxOf(0, y + i - radius)
                    blurRow(buffers, i * width, height)
                }
            }
            target.setPixels(buffers.output, 0, width, 0, y - bounds.top, width, count)
            y += count
        }
        return true
    }

    private fun read(pixels: IntArray, y: Int, count: Int, lock: Any) {
        val from = maxOf(y, 0)
        val to = minOf(y + count, source.height)
        if (to - from < count) pixels.fill(0, 0, count * stride)
        if (from < to) synchronized(lock) {
            source.getPixels(pixels, (from - y) * stride, stride, left, from, stride, to - from)
        }
    }

    private fun accumulate(sums: IntArray, pixels: IntArray, start: Int, sign: Int) {
        for (x in 0 until stride) {
            val p = pixels[start + x]
            val weight = (p ushr 24) * sign
            sums[4 * x] += weight
            sums[4 * x + 1] += (p ushr 16 and 255) * weight
            sums[4 * x + 2] += (p ushr 8 and 255) * weight
            sums[4 * x + 3] += (p and 255) * weight
        }
    }

    private fun blurRow(buffers: BlurBuffers, output: Int, height: Int) {
        val sums = buffers.sums
        var start = 0
        var end = 0
        var a = 0
        var r = 0L
        var g = 0L
        var b = 0L
        for (x in 0 until width) {
            while (end < minOf(stride, offset + x + radius + 1)) {
                val i = 4 * end++
                a += sums[i]
                r += sums[i + 1]
                g += sums[i + 2]
                b += sums[i + 3]
            }
            if (start < offset + x - radius) {
                val i = 4 * start++
                a -= sums[i]
                r -= sums[i + 1]
                g -= sums[i + 2]
                b -= sums[i + 3]
            }
            val count = (end - start) * height
            buffers.output[output + x] = if (a == 0) 0 else Color.argb(
                (a + count / 2) / count, ((r + a / 2) / a).toInt(),
                ((g + a / 2) / a).toInt(), ((b + a / 2) / a).toInt())
        }
    }
}
