package org.catrobat.catroid.paintroid.command.implementation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import org.catrobat.catroid.paintroid.command.Command
import org.catrobat.catroid.paintroid.contract.LayerContracts
import org.catrobat.catroid.paintroid.model.Layer
import org.catrobat.catroid.paintroid.tools.effects.EffectRenderer
import org.catrobat.catroid.paintroid.tools.effects.EffectSettings
import org.catrobat.catroid.paintroid.tools.effects.FilterFrame

data class EffectsCommand(val settings: EffectSettings, val selection: Rect? = null) : Command {
    @Transient internal var prepared: FilterFrame? = null

    fun bounds(source: Bitmap): Rect? {
        val bounds = Rect(0, 0, source.width, source.height)
        return bounds.takeIf { selection == null || it.intersect(selection) }
    }

    internal fun prepare(model: LayerContracts.Model) {
        if (prepared != null) return
        val source = synchronized(model) { model.currentLayer?.bitmap } ?: return
        val area = bounds(source) ?: return
        val frame = FilterFrame()
        frame.bind(source, area)
        val renderer = EffectRenderer(settings, area)
        if (settings.editsLayer) {
            val target = Bitmap.createBitmap(area.width(), area.height(), Bitmap.Config.ARGB_8888)
            frame.layer = target
            renderer.render(source, target, model, false)
        }
        if (settings.addsLayer) {
            val target = Bitmap.createBitmap(area.width(), area.height(), Bitmap.Config.ARGB_8888)
            frame.overlay = target
            renderer.overlay(target)
        }
        prepared = frame
    }

    override fun run(canvas: Canvas, layerModel: LayerContracts.Model) {
        val frame = prepared
        prepared = null
        try {
            val source = layerModel.currentLayer?.bitmap ?: return
            val area = bounds(source) ?: return
            val cached = frame?.takeIf { it.fits(source, area) }
            val renderer by lazy(LazyThreadSafetyMode.NONE) { EffectRenderer(settings, area) }
            if (settings.editsLayer) {
                val pixels = cached?.layer
                if (pixels == null) renderer.filter(source) else {
                    val replace = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
                    canvas.drawBitmap(pixels, null, area, replace)
                }
            }
            if (settings.addsLayer) {
                val pixels = cached?.overlay
                val overlay = if (pixels != null && pixels.width == source.width && pixels.height == source.height) {
                    cached.overlay = null
                    pixels
                } else {
                    Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also {
                        if (pixels == null) renderer.overlay(it) else Canvas(it).drawBitmap(pixels, null, area, null)
                    }
                }
                val layer = Layer(overlay)
                layerModel.addLayerAt(0, layer)
                layerModel.currentLayer = layer
            }
        } finally {
            frame?.release()
        }
    }

    override fun freeResources() {
        prepared?.release()
        prepared = null
    }
}
