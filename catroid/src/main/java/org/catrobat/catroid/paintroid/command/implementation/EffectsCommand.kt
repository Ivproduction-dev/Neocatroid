package org.catrobat.catroid.paintroid.command.implementation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import org.catrobat.catroid.paintroid.command.Command
import org.catrobat.catroid.paintroid.contract.LayerContracts
import org.catrobat.catroid.paintroid.model.Layer
import org.catrobat.catroid.paintroid.tools.effects.EffectRenderer
import org.catrobat.catroid.paintroid.tools.effects.EffectSettings

data class EffectsCommand(val settings: EffectSettings, val selection: Rect? = null) : Command {
    fun bounds(source: Bitmap): Rect? {
        val bounds = Rect(0, 0, source.width, source.height)
        return bounds.takeIf { selection == null || it.intersect(selection) }
    }

    override fun run(canvas: Canvas, layerModel: LayerContracts.Model) {
        val source = layerModel.currentLayer?.bitmap ?: return
        val renderer = EffectRenderer(settings, bounds(source) ?: return)
        if (settings.editsLayer) renderer.filter(source)
        if (settings.addsLayer) {
            val overlay = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            renderer.overlay(overlay)
            val layer = Layer(overlay)
            layerModel.addLayerAt(0, layer)
            layerModel.currentLayer = layer
        }
    }

    override fun freeResources() = Unit
}
