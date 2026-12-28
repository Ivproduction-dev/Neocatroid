package org.catrobat.catroid.paintroid.tools.effects

import android.graphics.Bitmap
import android.graphics.Rect
import java.lang.ref.WeakReference

internal class LayerContent {
    private var source = WeakReference<Bitmap>(null)
    private var generation = 0
    private var region: Rect? = null
    private var empty = false

    fun isEmpty(bitmap: Bitmap, area: Rect? = null): Boolean {
        if (source.get() !== bitmap || generation != bitmap.generationId || region != area) {
            val current = bitmap.generationId
            empty = bitmap.isEmptyLayer(area)
            region = area?.let { Rect(it) }
            generation = current
            source = WeakReference(bitmap)
        }
        return empty
    }
}

internal fun Bitmap.isEmptyLayer(area: Rect? = null): Boolean {
    val w = area?.width() ?: width
    val h = area?.height() ?: height
    if (w <= 0 || h <= 0) return true
    if (!hasAlpha()) return false
    val rows = (65536 / w).coerceIn(1, h)
    val pixels = IntArray(w * rows)
    for (y in 0 until h step rows) {
        val count = minOf(rows, h - y)
        getPixels(pixels, 0, w, area?.left ?: 0, (area?.top ?: 0) + y, w, count)
        for (i in 0 until w * count) if (pixels[i] ushr 24 != 0) return false
    }
    return true
}
