package org.catrobat.catroid.paintroid.tools.effects

import android.graphics.Color

// Move the silhouette with the bands. A missing channel at its edge exposes the complementary colour.
internal fun shiftedPixel(row: IntArray, center: Int, shift: Int, brightness: Int, delta: Int): Int {
    val red = row[(center + shift).coerceIn(0, row.lastIndex)]
    val green = row[center.coerceIn(0, row.lastIndex)]
    val blue = row[(center - shift).coerceIn(0, row.lastIndex)]
    val alpha = maxOf(Color.alpha(red), Color.alpha(green), Color.alpha(blue))
    if (alpha == 0) return Color.TRANSPARENT
    fun channel(sample: Int, value: Int): Int {
        val intensity = 255 - (255 - value) * Color.alpha(sample) / alpha
        return (intensity * brightness / 100 + delta).coerceIn(0, 255)
    }
    return Color.argb(alpha, channel(red, Color.red(red)), channel(green, Color.green(green)), channel(blue, Color.blue(blue)))
}
