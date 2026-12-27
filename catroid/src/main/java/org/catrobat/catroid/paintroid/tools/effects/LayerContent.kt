package org.catrobat.catroid.paintroid.tools.effects

import android.graphics.Bitmap
import java.lang.ref.WeakReference

internal class LayerContent {
    private var source = WeakReference<Bitmap>(null)
    private var generation = 0
    private var empty = false

    fun isEmpty(bitmap: Bitmap): Boolean {
        if (source.get() !== bitmap || generation != bitmap.generationId) {
            val current = bitmap.generationId
            empty = bitmap.isEmptyLayer()
            generation = current
            source = WeakReference(bitmap)
        }
        return empty
    }
}

internal fun Bitmap.isEmptyLayer(): Boolean {
    if (!hasAlpha()) return false
    val rows = (65536 / width).coerceIn(1, height)
    val pixels = IntArray(width * rows)
    for (y in 0 until height step rows) {
        val count = minOf(rows, height - y)
        getPixels(pixels, 0, width, 0, y, width, count)
        for (i in 0 until width * count) if (pixels[i] ushr 24 != 0) return false
    }
    return true
}
