/*
 * Paintroid: An image manipulation application for Android.
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.paintroid.model

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.catrobat.catroid.paintroid.contract.LayerContracts
import org.catrobat.catroid.paintroid.tools.Tool
import org.catrobat.catroid.paintroid.tools.implementation.BlurTool
import org.catrobat.catroid.paintroid.tools.implementation.EffectsTool

open class LayerModel : LayerContracts.Model {
    override var currentLayer: LayerContracts.Layer? = null
    override var width = 0
    override var height = 0
    override val layers: ArrayList<LayerContracts.Layer> = arrayListOf()
    override val layerCount: Int
        get() = layers.size
    private var alphaPaint = Paint().apply { isFilterBitmap = false }

    override fun reset() {
        layers.clear()
    }

    override fun getLayerAt(index: Int): LayerContracts.Layer? = layers.getOrNull(index)

    override fun getLayerIndexOf(layer: LayerContracts.Layer): Int = layers.indexOf(layer)

    @SuppressWarnings("SwallowedException", "TooGenericExceptionCaught")
    override fun addLayerAt(index: Int, layer: LayerContracts.Layer): Boolean = try {
        layers.add(index, layer)
        true
    } catch (e: IndexOutOfBoundsException) {
        false
    }

    override fun listIterator(index: Int): ListIterator<LayerContracts.Layer> =
        layers.listIterator(index)

    override fun setLayerAt(position: Int, layer: LayerContracts.Layer) {
        layers[position] = layer
    }

    @SuppressWarnings("SwallowedException", "TooGenericExceptionCaught")
    override fun removeLayerAt(position: Int): Boolean = try {
        layers.removeAt(position)
        true
    } catch (e: IndexOutOfBoundsException) {
        false
    }

    @Synchronized
    override fun getBitmapOfAllLayers(): Bitmap? {
        if (layers.isEmpty()) {
            return null
        }
        val referenceBitmap = layers[0].bitmap
        val bitmap = Bitmap.createBitmap(referenceBitmap.width, referenceBitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = bitmap?.let { Canvas(it) }

        drawLayersOntoCanvas(canvas)

        return bitmap
    }

    override fun getBitmapListOfAllLayers(): List<Bitmap?> = layers.map { it.bitmap }

    private fun updateAlphaPaint(layer: LayerContracts.Layer) {
        alphaPaint.alpha = layer.getValueForOpacityPercentage()
    }

    fun drawLayersOntoCanvas(canvas: Canvas?) {
        for (i in layers.size - 1 downTo 0) {
            val layer = layers[i]
            if (layer.isVisible) {
                updateAlphaPaint(layer)
                canvas?.drawBitmap(layer.bitmap, 0f, 0f, alphaPaint)
            }
        }
    }

    fun drawLayersOntoCanvasCorrectOrder(
        surfaceViewCanvas: Canvas?,
        currentLayerIndex: Int?,
        drawingBoardCanvas: Canvas?,
        tool: Tool?
    ) {
        val effects = tool as? EffectsTool
        val preview = if (effects != null && currentLayerIndex != null) {
            getLayerAt(currentLayerIndex)?.takeIf { it.isVisible }?.let { effects.previewFor(it.bitmap) }
        } else null
        for (layerIndex in layers.size - 1 downTo 0) {
            val layer = layers[layerIndex]
            if (layer.isVisible) {
                updateAlphaPaint(layer)
                if (layerIndex == currentLayerIndex && preview != null) {
                    surfaceViewCanvas?.let { preview.drawLayer(it, layer.bitmap, alphaPaint) }
                    drawingBoardCanvas?.let { preview.drawLayer(it, layer.bitmap, alphaPaint) }
                    continue
                }
                if (layerIndex == currentLayerIndex && tool is BlurTool) {
                    surfaceViewCanvas?.let { tool.drawLayer(it, layer.bitmap, alphaPaint) }
                    drawingBoardCanvas?.let { tool.drawLayer(it, layer.bitmap, alphaPaint) }
                    continue
                }
                surfaceViewCanvas?.drawBitmap(layer.bitmap, 0f, 0f, alphaPaint)
                drawingBoardCanvas?.drawBitmap(layer.bitmap, 0f, 0f, alphaPaint)
                if (surfaceViewCanvas != null && layerIndex == currentLayerIndex && effects == null) {
                    tool?.draw(surfaceViewCanvas)
                }
                if (drawingBoardCanvas != null && layerIndex == currentLayerIndex && effects == null) {
                    tool?.draw(drawingBoardCanvas)
                }
            }
        }
        if (effects != null) {
            surfaceViewCanvas?.let {
                preview?.drawOverlay(it)
                effects.draw(it)
            }
            drawingBoardCanvas?.let {
                preview?.drawOverlay(it)
                effects.draw(it)
            }
        }
    }

    fun drawLayersOntoCanvasCorrectOrderEraser(
        surfaceViewCanvas: Canvas?,
        currentLayerIndex: Int?,
        tool: Tool?
    ) {
        var bitmapWithEraseApplied: Bitmap?
        var eraseAppliedCanvas: Canvas?
        for (layerIndex in layers.size - 1 downTo 0) {
            val layer = layers[layerIndex]
            if (layer.isVisible) {
                updateAlphaPaint(layer)
                surfaceViewCanvas?.drawBitmap(layer.bitmap, 0f, 0f, alphaPaint)
                if (surfaceViewCanvas != null && layerIndex == currentLayerIndex) {
                    bitmapWithEraseApplied = currentLayer?.bitmap
                    eraseAppliedCanvas = bitmapWithEraseApplied?.let { Canvas(it) }
                    eraseAppliedCanvas?.let { tool?.draw(it) }
                    bitmapWithEraseApplied?.let { surfaceViewCanvas.drawBitmap(it, 0f, 0f, alphaPaint) }
                }
            }
        }
    }
}
