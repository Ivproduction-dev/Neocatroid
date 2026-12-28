package org.catrobat.catroid.paintroid.tools.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import org.catrobat.catroid.paintroid.command.implementation.EffectsCommand
import kotlin.math.roundToInt

class EffectsPreview(private val lock: Any = Any(), invalidate: (() -> Unit)? = null) {
    private val input = PreviewInput(lock)
    private val queue = PreviewQueue<EffectsCommand>(invalidate, ::render)
    private val stages = Array(4) { Stage() }
    private var original = IntArray(0)
    private var generation = 0
    private val content = LayerContent()
    private var coverage: EffectCoverage? = null
    private var emptyLayer = false
    private var overlayKey: Pair<Rect, Vignette>? = null
    private var overlayPixels = IntArray(0)
    internal var pixelCount = 0
        private set

    private class Stage {
        var parameters: Any? = null
        var pixels = IntArray(0)
    }

    internal fun isEmpty(source: Bitmap, area: Rect? = null) = synchronized(lock) {
        !source.isRecycled && content.isEmpty(source, area)
    }

    fun prepare(source: Bitmap, command: EffectsCommand, adjusting: Boolean) {
        val area = command.bounds(source) ?: return clear()
        val key = PreviewKey(source, area, command)
        pixelCount = key.width * key.height
        queue.request(key, adjusting)
    }

    private fun render(key: PreviewKey<EffectsCommand>, frame: FilterFrame, cancelled: () -> Boolean): Boolean {
        val size = key.width * key.height
        val bounds = Rect(0, 0, key.width, key.height)
        val settings = key.command.settings.scaled(key.scale)
        if (settings.editsLayer) {
            val source = input.read(key) ?: return false
            if (generation != source.generationId || generation == 0 || coverage != settings.coverage) {
                stages.forEach { it.parameters = null }
                if (original.size < size) original = IntArray(size)
                source.getPixels(original, 0, key.width, 0, 0, key.width, key.height)
                coverage = settings.coverage
                emptyLayer = coverage != EffectCoverage.DRAWING && (0 until size).none { original[it] ushr 24 != 0 } &&
                    isEmpty(key.source, key.area.takeIf { coverage == EffectCoverage.CANVAS })
                generation = source.generationId
            }
            var pixels = original
            for ((index, effect) in ORDER.withIndex()) {
                val stage = stages[index]
                val parameters = if (effect !in settings.enabled) null else when (effect) {
                    Effect.MONO -> settings.tone
                    Effect.NOISE -> settings.noise
                    Effect.GLITCH -> settings.glitch
                    Effect.VIGNETTE -> settings.vignette.takeUnless { it.separateLayer }
                }
                if (stage.parameters != parameters) {
                    for (i in index..stages.lastIndex) stages[i].parameters = null
                    if (parameters != null) {
                        if (stage.pixels.size < size) stage.pixels = IntArray(size)
                        pixels.copyInto(stage.pixels, endIndex = size)
                        val renderer = EffectRenderer(settings.copy(enabled = setOf(effect)), bounds)
                        if (!renderRows(renderer, bounds, stage.pixels, false, cancelled)) return false
                        stage.parameters = parameters
                    }
                }
                if (parameters != null) pixels = stage.pixels
            }
            frame.layer = frame.layer.buffer(key.width, key.height).also {
                it.setPixels(pixels, 0, key.width, 0, 0, key.width, key.height)
            }
        } else {
            frame.layer?.recycle()
            frame.layer = null
        }
        if (settings.addsLayer) {
            val next = bounds to settings.vignette
            if (overlayKey != next) {
                overlayKey = null
                if (overlayPixels.size < size) overlayPixels = IntArray(size)
                if (!renderRows(EffectRenderer(settings, bounds), bounds, overlayPixels, true, cancelled)) return false
                overlayKey = next
            }
            frame.overlay = frame.overlay.buffer(key.width, key.height).also {
                it.setPixels(overlayPixels, 0, key.width, 0, 0, key.width, key.height)
            }
        } else {
            frame.overlay?.recycle()
            frame.overlay = null
        }
        return true
    }

    private fun renderRows(renderer: EffectRenderer, bounds: Rect, pixels: IntArray, overlay: Boolean,
                           cancelled: () -> Boolean): Boolean {
        val batch = if (NativeFilters.available && (overlay || !emptyLayer)) bounds.height() else 32
        for (y in 0 until bounds.height() step batch) {
            if (cancelled()) return false
            renderer.process(pixels, y * bounds.width(), y, minOf(batch, bounds.height() - y), overlay, emptyLayer)
        }
        return true
    }

    private fun EffectSettings.scaled(scale: Float) = if (scale == 1f) this else copy(
        noise = noise.copy(size = (noise.size * scale).roundToInt().coerceAtLeast(1)),
        glitch = glitch.copy(rgbShift = glitch.rgbShift.scaledDistance(scale),
            thickness = (glitch.thickness * scale).roundToInt().coerceAtLeast(1),
            offset = glitch.offset.scaledDistance(scale))
    )

    private fun Int.scaledDistance(scale: Float) = if (this == 0) 0 else (this * scale).roundToInt().coerceAtLeast(1)

    fun drawLayer(canvas: Canvas, source: Bitmap, paint: Paint) {
        if (!queue.draw { frame ->
                val filtered = frame.layer
                val area = frame.area
                if (filtered == null || area.width() != source.width || area.height() != source.height) {
                    val save = canvas.save()
                    if (filtered != null) canvas.clipOutRect(area)
                    canvas.drawBitmap(source, 0f, 0f, paint)
                    canvas.restoreToCount(save)
                }
                if (filtered != null) canvas.drawBitmap(filtered, null, area, paint)
            }) canvas.drawBitmap(source, 0f, 0f, paint)
    }

    fun drawOverlay(canvas: Canvas) {
        queue.draw { frame -> frame.overlay?.let { canvas.drawBitmap(it, null, frame.area, null) } }
    }

    internal fun take(source: Bitmap, command: EffectsCommand): FilterFrame? {
        val bounds = command.bounds(source) ?: return null
        return queue.take(source, command, bounds)
    }

    fun clear() = queue.clear()

    private companion object {
        val ORDER = listOf(Effect.MONO, Effect.NOISE, Effect.GLITCH, Effect.VIGNETTE)
    }
}
