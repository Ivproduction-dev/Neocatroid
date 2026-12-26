package org.catrobat.catroid.paintroid.tools.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import org.catrobat.catroid.paintroid.command.implementation.EffectsCommand
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val INTERACTIVE_PIXELS = 360_000f

/** Used only on the drawing thread, under DrawingSurface's layer lock. */
class EffectsPreview {
    private val bounds = Rect()
    private val selection = Rect()
    private val copy = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    private var layer: Bitmap? = null
    private var overlay: Bitmap? = null
    private var generation = 0
    private var lastCommand: EffectsCommand? = null

    fun prepare(source: Bitmap, command: EffectsCommand, adjusting: Boolean) {
        val area = command.bounds(source)
        if (area == null || area.isEmpty) {
            clear()
            return
        }
        val scale = if (adjusting) sqrt(INTERACTIVE_PIXELS / area.width() / area.height()).coerceAtMost(1f) else 1f
        val width = (area.width() * scale).roundToInt().coerceAtLeast(1)
        val height = (area.height() * scale).roundToInt().coerceAtLeast(1)
        if (source.generationId == generation && command == lastCommand &&
            bounds.width() == width && bounds.height() == height) return

        selection.set(area)
        bounds.set(0, 0, width, height)
        val settings = command.settings
        val renderer = EffectRenderer(if (scale == 1f) settings else settings.scaled(scale), bounds)
        layer = buffer(layer, settings.editsLayer)
        layer?.let {
            copy.isFilterBitmap = scale < 1f
            Canvas(it).drawBitmap(source, selection, bounds, copy)
            renderer.filter(it)
        }
        overlay = buffer(overlay, settings.addsLayer)
        overlay?.let(renderer::overlay)
        generation = source.generationId
        lastCommand = command
    }

    private fun EffectSettings.scaled(scale: Float) = copy(
        noise = noise.copy(size = (noise.size * scale).roundToInt().coerceAtLeast(1)),
        glitch = glitch.copy(
            rgbShift = (glitch.rgbShift * scale).roundToInt(),
            thickness = (glitch.thickness * scale).roundToInt().coerceAtLeast(1),
            offset = (glitch.offset * scale).roundToInt()
        )
    )

    private fun buffer(previous: Bitmap?, needed: Boolean): Bitmap? {
        if (needed && previous != null && previous.width == bounds.width() && previous.height == bounds.height()) {
            return previous
        }
        previous?.recycle()
        return if (needed) Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888) else null
    }

    fun drawLayer(canvas: Canvas, source: Bitmap, paint: Paint) {
        val filtered = layer
        if (filtered == null) {
            canvas.drawBitmap(source, 0f, 0f, paint)
            return
        }
        if (selection.width() != source.width || selection.height() != source.height) {
            canvas.save()
            canvas.clipOutRect(selection)
            canvas.drawBitmap(source, 0f, 0f, paint)
            canvas.restore()
        }
        canvas.drawBitmap(filtered, null, selection, paint)
    }

    fun drawOverlay(canvas: Canvas) {
        overlay?.let { canvas.drawBitmap(it, null, selection, null) }
    }

    fun clear() {
        layer = buffer(layer, false)
        overlay = buffer(overlay, false)
        lastCommand = null
    }
}
