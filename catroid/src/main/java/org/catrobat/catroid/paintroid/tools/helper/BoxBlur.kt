package org.catrobat.catroid.paintroid.tools.helper

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.min

internal class BoxBlur(private val source: Bitmap, private val bounds: Rect, private val radius: Int) {
    private val left = max(0, bounds.left - radius)
    private val right = min(source.width, bounds.right + radius)
    private val row = IntArray(right - left)
    private val alpha = IntArray(row.size)
    private val red = IntArray(row.size)
    private val green = IntArray(row.size)
    private val blue = IntArray(row.size)

    fun render(): Bitmap {
        val bitmap = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
        for (y in max(0, bounds.top - radius) until min(source.height, bounds.top + radius)) {
            accumulateRow(y, 1)
        }
        for (y in bounds.top until bounds.bottom) {
            if (y + radius < source.height) accumulateRow(y + radius, 1)
            val height = min(source.height, y + radius + 1) - max(0, y - radius)
            blurRow(height)
            bitmap.setPixels(row, 0, bounds.width(), 0, y - bounds.top, bounds.width(), 1)
            if (y >= radius) accumulateRow(y - radius, -1)
        }
        return bitmap
    }

    private fun accumulateRow(y: Int, sign: Int) {
        source.getPixels(row, 0, row.size, left, y, row.size, 1)
        for (x in row.indices) {
            val pixel = row[x]
            val weight = Color.alpha(pixel) * sign
            alpha[x] += weight
            red[x] += Color.red(pixel) * weight
            green[x] += Color.green(pixel) * weight
            blue[x] += Color.blue(pixel) * weight
        }
    }

    private fun blurRow(height: Int) {
        var start = 0
        var end = 0
        var a = 0
        var r = 0L
        var g = 0L
        var b = 0L
        for (x in bounds.left until bounds.right) {
            while (end < min(right, x + radius + 1) - left) {
                a += alpha[end]
                r += red[end]
                g += green[end]
                b += blue[end]
                end++
            }
            if (start < x - radius - left) {
                a -= alpha[start]
                r -= red[start]
                g -= green[start]
                b -= blue[start]
                start++
            }
            val count = (end - start) * height
            row[x - bounds.left] = if (a == 0) Color.TRANSPARENT else Color.argb(
                (a + count / 2) / count,
                ((r + a / 2) / a).toInt(),
                ((g + a / 2) / a).toInt(),
                ((b + a / 2) / a).toInt()
            )
        }
    }
}
