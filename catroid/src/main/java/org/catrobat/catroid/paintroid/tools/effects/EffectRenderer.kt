package org.catrobat.catroid.paintroid.tools.effects

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Each filter reads just one scanline, so the same renderer can edit a layer in place. */
class EffectRenderer(settings: EffectSettings, private val area: Rect) {
    private val width = area.width()
    private val height = area.height()
    private val tone = settings.tone.takeIf { Effect.MONO in settings.enabled && it.amount > 0 }
    private val noise = settings.noise.takeIf { Effect.NOISE in settings.enabled && it.amount > 0 }
    private val glitch = settings.glitch.takeIf { Effect.GLITCH in settings.enabled }
    private val shifts = glitch?.let { stripeOffsets(it) }
    private val vignette = settings.vignette.takeIf { Effect.VIGNETTE in settings.enabled }

    fun filter(bitmap: Bitmap) {
        val row = IntArray(width)
        val shifted = if (glitch == null) row else IntArray(width)
        val tint = vignette?.takeUnless { it.separateLayer }
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, area.left, area.top + y, width, 1)
            if (tone != null) {
                for (x in row.indices) row[x] = tone.applyTone(row[x])
            }
            if (noise != null) {
                for (x in row.indices) row[x] = noise.addNoise(row[x], x, y)
            }
            if (glitch != null && shifts != null) {
                glitch.distort(row, shifted, y, shifts[y])
            }
            if (tint != null) {
                for (x in shifted.indices) shifted[x] = blend(shifted[x], tint.color, tint.alphaAt(x, y))
            }
            bitmap.setPixels(shifted, 0, width, area.left, area.top + y, width, 1)
        }
    }

    fun overlay(bitmap: Bitmap) {
        val tint = vignette ?: return
        val row = IntArray(width)
        val rgb = tint.color and 0xFFFFFF
        for (y in 0 until height) {
            for (x in row.indices) row[x] = (tint.alphaAt(x, y) shl 24) or rgb
            bitmap.setPixels(row, 0, width, area.left, area.top + y, width, 1)
        }
    }

    private fun Vignette.alphaAt(x: Int, y: Int): Int {
        val dx = abs(x + 0.5f - centerX * width) * 2f
        val dy = abs(y + 0.5f - centerY * height) * 2f
        val distance = when (shape) {
            Vignette.Shape.CIRCLE -> sqrt(dx * dx + dy * dy) / min(width, height)
            Vignette.Shape.OVAL -> sqrt(dx / width * (dx / width) + dy / height * (dy / height))
            Vignette.Shape.RECTANGLE -> max(dx / width, dy / height)
        }
        val edge = (distance - radius / 100f) / max(0.001f, softness / 100f)
        val t = edge.coerceIn(0f, 1f)
        val fade = t * t * (3f - 2f * t)
        return (Color.alpha(color) * amount / 100f * if (inverted) 1f - fade else fade).roundToInt()
    }

    private fun Tone.applyTone(pixel: Int): Int {
        val luminance = (77 * Color.red(pixel) + 150 * Color.green(pixel) + 29 * Color.blue(pixel)) shr 8
        val gray = (128 + (luminance - 128) * (100 + contrast) / 100 + brightness * 255 / 100).channel()
        val tint = when (mode) {
            Tone.Mode.GRAYSCALE -> Color.rgb(gray, gray, gray)
            Tone.Mode.THRESHOLD -> if (gray < threshold) Color.BLACK else Color.WHITE
            Tone.Mode.SEPIA -> Color.rgb((gray * 120 / 100).channel(), gray, gray * 76 / 100)
        }
        return blend(pixel, tint, amount * 255 / 100)
    }

    private fun Noise.addNoise(pixel: Int, x: Int, y: Int): Int {
        if (Color.alpha(pixel) == 0) return pixel
        val bits = sample(x / size, y / size, seed)
        if ((bits ushr 24) * 100 >= density * 256) return pixel
        val r = (bits and 255) - 128
        val g = ((bits ushr 8) and 255) - 128
        val b = ((bits ushr 16) and 255) - 128
        return when (mode) {
            Noise.Mode.MONO -> brighten(pixel, r * amount / 100)
            Noise.Mode.COLOR -> Color.argb(
                Color.alpha(pixel), (Color.red(pixel) + r * amount / 100).channel(),
                (Color.green(pixel) + g * amount / 100).channel(), (Color.blue(pixel) + b * amount / 100).channel()
            )
            Noise.Mode.FILM -> {
                val light = (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3
                val weight = 160 - abs(128 - light)
                brighten(pixel, (r + g + b) * amount * weight / 32000)
            }
        }
    }

    private fun stripeOffsets(effect: Glitch): IntArray {
        val offsets = IntArray(height)
        val count = min(effect.bands, height)
        for (band in 0 until count) {
            val bits = sample(band, 0, effect.seed)
            val start = (band * height + (bits ushr 1) % height) / count
            val offset = (bits ushr 1) % (effect.offset * 2 + 1) - effect.offset
            offsets.fill(offset, start, min(height, start + effect.thickness))
        }
        return offsets
    }

    private fun Glitch.distort(row: IntArray, output: IntArray, y: Int, shift: Int) {
        val brightness = if (y % 2 == 0) 100 else 100 - scanlines
        for (x in row.indices) {
            val pixel = row[x]
            if (Color.alpha(pixel) == 0) {
                output[x] = pixel
                continue
            }
            val center = x + shift
            val delta = ((sample(x, y, seed) and 255) - 128) * interference / 100
            val red = row.visibleOr(center + rgbShift, pixel)
            val green = row.visibleOr(center, pixel)
            val blue = row.visibleOr(center - rgbShift, pixel)
            output[x] = Color.argb(
                Color.alpha(pixel), (Color.red(red) * brightness / 100 + delta).channel(),
                (Color.green(green) * brightness / 100 + delta).channel(),
                (Color.blue(blue) * brightness / 100 + delta).channel()
            )
        }
    }

    private fun IntArray.visibleOr(x: Int, fallback: Int): Int {
        val pixel = this[x.coerceIn(0, lastIndex)]
        return if (Color.alpha(pixel) == 0) fallback else pixel
    }

    private fun brighten(pixel: Int, delta: Int) = Color.argb(
        Color.alpha(pixel), (Color.red(pixel) + delta).channel(),
        (Color.green(pixel) + delta).channel(), (Color.blue(pixel) + delta).channel()
    )

    private fun blend(pixel: Int, tint: Int, alpha: Int): Int {
        if (alpha == 0 || Color.alpha(pixel) == 0) return pixel
        val keep = 255 - alpha
        return Color.argb(
            Color.alpha(pixel), (Color.red(pixel) * keep + Color.red(tint) * alpha + 127) / 255,
            (Color.green(pixel) * keep + Color.green(tint) * alpha + 127) / 255,
            (Color.blue(pixel) * keep + Color.blue(tint) * alpha + 127) / 255
        )
    }

    private fun Int.channel() = coerceIn(0, 255)

    // Coordinate-based samples keep the texture fixed while adjusting intensity or replaying history.
    private fun sample(x: Int, y: Int, seed: Int): Int {
        var bits = x * 374761393 + y * 668265263 + seed * 1442695041
        bits = (bits xor (bits ushr 13)) * 1274126177
        return bits xor (bits ushr 16)
    }
}
