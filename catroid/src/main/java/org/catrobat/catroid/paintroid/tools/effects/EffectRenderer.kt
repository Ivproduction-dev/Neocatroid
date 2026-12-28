package org.catrobat.catroid.paintroid.tools.effects

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class EffectRenderer(settings: EffectSettings, private val area: Rect) {
    private val coverage = settings.coverage
    private val includeBackground = coverage == EffectCoverage.CANVAS
    private val width = area.width()
    private val height = area.height()
    private val batch = (65536 / width.coerceAtLeast(1)).coerceIn(1, 32)
    private val tone = settings.tone.takeIf { Effect.MONO in settings.enabled && it.amount > 0 }
    private val noise = settings.noise.takeIf { Effect.NOISE in settings.enabled && it.amount > 0 && it.density > 0 }
    private val glitch = settings.glitch.takeIf { Effect.GLITCH in settings.enabled }
    private val vignette = settings.vignette.takeIf { Effect.VIGNETTE in settings.enabled && it.amount > 0 }
    private val shifts = glitch?.let(::stripeOffsets) ?: IntArray(0)
    private val palette = tone?.let { t -> IntArray(256) { t.tint(it) } } ?: IntArray(0)
    private val toneAlpha = (tone?.amount ?: 0) * 255 / 100
    private val centerX = (vignette?.centerX ?: 0f) * width
    private val centerY = (vignette?.centerY ?: 0f) * height
    private val radius = (vignette?.radius ?: 0) / 100f
    private val softness = max(0.001f, (vignette?.softness ?: 0) / 100f)
    private val strength = (vignette?.let { Color.alpha(it.color) * it.amount } ?: 0) / 100f
    private val scratch = IntArray(if (glitch == null) 0 else width)

    private val parameters = intArrayOf(toneAlpha, noise?.mode?.ordinal ?: -1, noise?.amount ?: 0,
        noise?.size ?: 1, noise?.density ?: 0, noise?.seed ?: 0, glitch?.rgbShift ?: -1,
        glitch?.interference ?: 0, glitch?.scanlines ?: 0, glitch?.seed ?: 0,
        vignette?.shape?.ordinal ?: -1, vignette?.color ?: 0, centerX.toBits(), centerY.toBits(),
        radius.toBits(), softness.toBits(), strength.toBits(), if (vignette?.inverted == true) 1 else 0, 0,
        when (coverage) {
            EffectCoverage.LEGACY -> 0
            EffectCoverage.DRAWING -> 1
            EffectCoverage.CANVAS -> 2
        })

    fun filter(bitmap: Bitmap) = render(bitmap, bitmap, bitmap, false)
    fun overlay(bitmap: Bitmap) = render(null, bitmap, bitmap, true)

    internal fun render(source: Bitmap?, target: Bitmap, lock: Any, overlay: Boolean) {
        val emptyLayer = source != null && coverage != EffectCoverage.DRAWING && synchronized(lock) {
            source.isEmptyLayer(area.takeIf { includeBackground })
        }
        val block = IntArray(width * min(batch, height))
        val local = target.width == width && target.height == height
        for (y in 0 until height step batch) {
            val rows = min(batch, height - y)
            if (source != null) synchronized(lock) {
                source.getPixels(block, 0, width, area.left, area.top + y, width, rows)
            }
            process(block, 0, y, rows, overlay, emptyLayer)
            target.setPixels(block, 0, width, if (local) 0 else area.left, if (local) y else area.top + y, width, rows)
        }
    }

    internal fun process(pixels: IntArray, start: Int, top: Int, rows: Int, overlay: Boolean = false,
                         emptyLayer: Boolean = false) {
        val tint = vignette?.takeIf { it.separateLayer == overlay }
        if (emptyLayer && !overlay) {
            for (y in top until top + rows) {
                val base = start + (y - top) * width
                val dy = abs(y + 0.5f - centerY) * 2f
                for (x in 0 until width) {
                    var pixel = pixels[base + x]
                    if (noise != null) pixel = noise.grainAt(x, y)
                    if (glitch != null) pixel = ColorUtils.compositeColors(glitch.stripeAt(x, y), pixel)
                    if (tint != null) {
                        val color = ColorUtils.setAlphaComponent(tint.color, tint.alphaAt(x, dy, onEmpty = true))
                        pixel = ColorUtils.compositeColors(color, pixel)
                    }
                    pixels[base + x] = pixel
                }
            }
            return
        }
        if (NativeFilters.available) {
            parameters[10] = tint?.shape?.ordinal ?: -1
            parameters[18] = if (overlay) 1 else 0
            NativeFilters.filter(pixels, start, width, height, top, rows, parameters, palette, shifts, scratch)
            return
        }
        for (y in top until top + rows) {
            val base = start + (y - top) * width
            val dy = abs(y + 0.5f - centerY) * 2f
            val brightness = if (y % 2 == 0) 100 else 100 - (glitch?.scanlines ?: 0)
            if (!overlay && (tone != null || noise != null)) {
                for (x in 0 until width) {
                    var p = pixels[base + x]
                    if (p ushr 24 == 0) {
                        if (includeBackground && noise != null) pixels[base + x] = noise.grainAt(x, y)
                        continue
                    }
                    if (tone != null) {
                        val luma = (77 * Color.red(p) + 150 * Color.green(p) + 29 * Color.blue(p)) shr 8
                        p = blend(p, palette[luma], toneAlpha)
                    }
                    if (noise != null) p = noise.addNoise(p, x, y)
                    pixels[base + x] = p
                }
            }
            if (overlay && tint != null) {
                for (x in 0 until width) pixels[base + x] = (tint.alphaAt(x, dy) shl 24) or (tint.color and 0xffffff)
                continue
            }
            if (glitch == null && tint == null) continue
            if (glitch != null) pixels.copyInto(scratch, 0, base, base + width)
            for (x in 0 until width) {
                var p = pixels[base + x]
                if (!includeBackground && p ushr 24 == 0) continue
                if (glitch != null) {
                    val center = x + shifts[y]
                    val delta = if (glitch.interference == 0) 0 else
                        ((sample(x, y, glitch.seed) and 255) - 128) * glitch.interference / 100
                    p = if (includeBackground) shiftedPixel(scratch, center, glitch.rgbShift, brightness, delta)
                    else Color.argb(Color.alpha(p),
                        (Color.red(visible(center + glitch.rgbShift, p)) * brightness / 100 + delta).channel(),
                        (Color.green(visible(center, p)) * brightness / 100 + delta).channel(),
                        (Color.blue(visible(center - glitch.rgbShift, p)) * brightness / 100 + delta).channel())
                }
                if (tint != null) {
                    val alpha = tint.alphaAt(x, dy)
                    p = if (includeBackground && Color.alpha(p) < 255) {
                        ColorUtils.compositeColors(ColorUtils.setAlphaComponent(tint.color, alpha), p)
                    } else blend(p, tint.color, alpha)
                }
                pixels[base + x] = p
            }
        }
    }

    private fun visible(x: Int, fallback: Int): Int {
        val p = scratch[x.coerceIn(0, width - 1)]
        return if (p ushr 24 == 0) fallback else p
    }

    private fun Vignette.alphaAt(x: Int, dy: Float, onEmpty: Boolean = false): Int {
        val dx = abs(x + 0.5f - this@EffectRenderer.centerX) * 2f
        val distance = when (shape) {
            Vignette.Shape.CIRCLE -> sqrt(dx * dx + dy * dy) / min(width, height)
            Vignette.Shape.OVAL -> sqrt(dx / width * (dx / width) + dy / height * (dy / height))
            Vignette.Shape.RECTANGLE -> max(dx / width, dy / height)
        }
        val t = ((distance - this@EffectRenderer.radius) / this@EffectRenderer.softness).coerceIn(0f, 1f)
        val fade = t * t * (3f - 2f * t)
        val opacity = if (inverted) 1f - fade else fade
        val coverage = if (onEmpty) 1f - (1f - opacity) * (1f - opacity) * (1f - opacity) else opacity
        return (strength * coverage).roundToInt()
    }

    private fun Tone.tint(luminance: Int): Int {
        val gray = (128 + (luminance - 128) * (100 + contrast) / 100 + brightness * 255 / 100).channel()
        return when (mode) {
            Tone.Mode.GRAYSCALE -> Color.rgb(gray, gray, gray)
            Tone.Mode.THRESHOLD -> if (gray < threshold) Color.BLACK else Color.WHITE
            Tone.Mode.SEPIA -> Color.rgb((gray * 120 / 100).channel(), gray, gray * 76 / 100)
        }
    }

    private fun Noise.grainAt(x: Int, y: Int): Int {
        val bits = sample(x / size, y / size, seed)
        if ((bits ushr 24) * 100 >= density * 256) return Color.TRANSPARENT
        val r = bits and 255
        val g = (bits ushr 8) and 255
        val b = (bits ushr 16) and 255
        val alpha = amount * 2
        if (mode == Noise.Mode.COLOR) return Color.argb(alpha, r, g, b)
        val gray = if (mode == Noise.Mode.FILM) (r + g + b) / 3 else r
        return Color.argb(alpha, gray, gray, gray)
    }

    private fun Glitch.stripeAt(x: Int, y: Int): Int {
        val shift = shifts[y]
        val grain = sample(x, y, seed) and 255
        val line = if (y % 2 == 0) 0 else scanlines
        val alpha = min(230, line * 2 + grain * interference / 100 + abs(shift) * 10 + rgbShift * 8)
        val center = x + shift
        val band = sample(y / thickness, 0, seed) ushr 2
        val span = max(1, width / 12)
        fun channel(dx: Int) = if (((center + dx + band) / span) % 2 == 0) 8 else 255
        val separation = min(rgbShift * 3, max(1, span / 2))
        return Color.argb(alpha, channel(separation), channel(0), channel(-separation))
    }

    private fun Noise.addNoise(pixel: Int, x: Int, y: Int): Int {
        val bits = sample(x / size, y / size, seed)
        if ((bits ushr 24) * 100 >= density * 256) return pixel
        val r = (bits and 255) - 128
        val g = ((bits ushr 8) and 255) - 128
        val b = ((bits ushr 16) and 255) - 128
        val delta = when (mode) {
            Noise.Mode.MONO -> r * amount / 100
            Noise.Mode.COLOR -> return Color.argb(Color.alpha(pixel), (Color.red(pixel) + r * amount / 100).channel(),
                (Color.green(pixel) + g * amount / 100).channel(), (Color.blue(pixel) + b * amount / 100).channel())
            Noise.Mode.FILM -> {
                val light = (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3
                if (coverage == EffectCoverage.LEGACY) (r + g + b) * amount * (160 - abs(128 - light)) / 32000
                else (r + g + b) * amount / 150
            }
        }
        return Color.argb(Color.alpha(pixel), (Color.red(pixel) + delta).channel(),
            (Color.green(pixel) + delta).channel(), (Color.blue(pixel) + delta).channel())
    }

    private fun stripeOffsets(effect: Glitch): IntArray {
        val offsets = IntArray(height)
        val count = min(effect.bands, height)
        for (band in 0 until count) {
            val bits = sample(band, 0, effect.seed) ushr 1
            val start = (band * height + bits % height) / count
            offsets.fill(bits % (effect.offset * 2 + 1) - effect.offset, start, min(height, start + effect.thickness))
        }
        return offsets
    }

    private fun blend(pixel: Int, tint: Int, alpha: Int): Int {
        if (alpha == 0) return pixel
        val keep = 255 - alpha
        return Color.argb(Color.alpha(pixel), (Color.red(pixel) * keep + Color.red(tint) * alpha + 127) / 255,
            (Color.green(pixel) * keep + Color.green(tint) * alpha + 127) / 255,
            (Color.blue(pixel) * keep + Color.blue(tint) * alpha + 127) / 255)
    }

    private fun Int.channel() = coerceIn(0, 255)
    private fun sample(x: Int, y: Int, seed: Int): Int {
        var bits = x * 374761393 + y * 668265263 + seed * 1442695041
        bits = (bits xor (bits ushr 13)) * 1274126177
        return bits xor (bits ushr 16)
    }
}
