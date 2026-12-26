/*
 * Paintroid: An image manipulation application for Android.
 *  Copyright (C) 2010-2022 The Catrobat Team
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
package org.catrobat.catroid.paintroid.tools.implementation

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.os.Bundle
import androidx.test.espresso.idling.CountingIdlingResource
import org.catrobat.catroid.paintroid.command.CommandManager
import org.catrobat.catroid.paintroid.tools.ContextCallback
import org.catrobat.catroid.paintroid.tools.ToolPaint
import org.catrobat.catroid.paintroid.tools.ToolType
import org.catrobat.catroid.paintroid.tools.Workspace
import org.catrobat.catroid.paintroid.tools.drawable.DrawableFactory
import org.catrobat.catroid.paintroid.tools.drawable.DrawableShape
import org.catrobat.catroid.paintroid.tools.drawable.DrawableStyle
import org.catrobat.catroid.paintroid.tools.drawable.LightDrawable
import org.catrobat.catroid.paintroid.tools.helper.toPoint
import org.catrobat.catroid.paintroid.tools.options.ShapeToolOptionsView
import org.catrobat.catroid.paintroid.tools.options.ToolOptionsViewController
import kotlin.math.max
import kotlin.math.min

private const val SHAPE_OFFSET = 10f
private const val MIN_SHAPE_OFFSET = 0.75f
private const val DEFAULT_OUTLINE_WIDTH = 25
private const val BUNDLE_BASE_SHAPE = "BASE_SHAPE"
private const val BUNDLE_SHAPE_DRAW_TYPE = "SHAPE_DRAW_TYPE"
private const val BUNDLE_OUTLINE_WIDTH = "OUTLINE_WIDTH"
private const val BUNDLE_LIGHT_INTENSITY = "LIGHT_INTENSITY"
private const val BUNDLE_LIGHT_SOFTNESS = "LIGHT_SOFTNESS"
private const val BUNDLE_LIGHT_CORE_SIZE = "LIGHT_CORE_SIZE"
private const val BUNDLE_LIGHT_GLOW_ENABLED = "LIGHT_GLOW_ENABLED"
private const val STROKE_MITER_MULTIPLICATOR: Int = 4

open class ShapeTool(
    shapeToolOptionsView: ShapeToolOptionsView,
    contextCallback: ContextCallback,
    toolOptionsViewController: ToolOptionsViewController,
    toolPaint: ToolPaint,
    workspace: Workspace,
    idlingResource: CountingIdlingResource,
    commandManager: CommandManager,
    override var drawTime: Long,
    private val selectedToolType: ToolType = ToolType.SHAPE
) : BaseToolWithRectangleShape(
    contextCallback, toolOptionsViewController, toolPaint, workspace, idlingResource, commandManager
), BaseToolWithRectangleShape.ShapeSizeChangedListener {
    private val shapeToolOptionsView: ShapeToolOptionsView
    private val shapePreviewPaint = Paint()
    private val shapePreviewRect = RectF()
    private val drawableFactory = DrawableFactory()
    private var baseShape = DrawableShape.RECTANGLE
    private var shapeDrawType = DrawableStyle.FILL
    private var shapeDrawable = drawableFactory.createDrawable(baseShape)
    protected var shapeOutlineWidth = DEFAULT_OUTLINE_WIDTH
        private set
    private var lightIntensity = 75
    private var lightSoftness = 60
    private var lightCoreSize = 20
    private var lightGlowEnabled = true
    val shapeBitmapPaint = Paint()

    override val toolType: ToolType
        get() = selectedToolType

    override fun handleUpAnimations(coordinate: PointF?) {
        super.handleUp(coordinate)
    }

    override fun handleDownAnimations(coordinate: PointF?) {
        super.handleDown(coordinate)
    }

    override fun toolPositionCoordinates(coordinate: PointF): PointF = coordinate

    init {
        rotationEnabled = true
        if (selectedToolType == ToolType.LIGHT2D) {
            setBaseShape(DrawableShape.POINT_LIGHT)
            val defaultSize = (min(workspace.width, workspace.height) * 0.45f).coerceIn(120f, 600f)
            boxWidth = defaultSize
            boxHeight = defaultSize
            toolPosition.set(workspace.width / 2f, workspace.height / 2f)
        }
        this.shapeToolOptionsView = shapeToolOptionsView
        this.shapeToolOptionsView.setCallback(
            object : ShapeToolOptionsView.Callback {
                override fun setToolType(shape: DrawableShape) {
                    setBaseShape(shape)
                    workspace.invalidate()
                }

                override fun setDrawType(drawType: DrawableStyle) {
                    shapeDrawType = drawType
                    workspace.invalidate()
                }

                override fun setOutlineWidth(outlineWidth: Int) {
                    shapeOutlineWidth = outlineWidth
                    workspace.invalidate()
                }

                override fun setLightIntensity(intensity: Int) {
                    lightIntensity = intensity.coerceIn(1, 100)
                    workspace.invalidate()
                }

                override fun setLightSoftness(softness: Int) {
                    lightSoftness = softness.coerceIn(10, 100)
                    updateLightDrawableProperties()
                    workspace.invalidate()
                }

                override fun setLightCoreSize(coreSize: Int) {
                    lightCoreSize = coreSize.coerceIn(0, 80)
                    updateLightDrawableProperties()
                    workspace.invalidate()
                }

                override fun setLightGlowEnabled(enabled: Boolean) {
                    lightGlowEnabled = enabled
                    workspace.invalidate()
                }

                override fun resetSquareAspectRatio() {
                    val size = max(boxWidth, boxHeight).coerceIn(100f, max(workspace.width, workspace.height).toFloat())
                    boxWidth = size
                    boxHeight = size
                    createAndSetShapeSizeText(boxWidth, boxHeight)
                    workspace.invalidate()
                }
            })
        toolOptionsViewController.showDelayed()
        setShapeSizeChangedListener(this)
        createAndSetShapeSizeText(boxWidth, boxHeight)
    }

    fun getBaseShape(): DrawableShape = baseShape

    fun setBaseShape(shape: DrawableShape) {
        baseShape = shape
        shapeDrawable = drawableFactory.createDrawable(shape)
        updateLightDrawableProperties()
    }

    private fun updateLightDrawableProperties() {
        (shapeDrawable as? LightDrawable)?.let {
            it.softness = lightSoftness
            it.coreSize = lightCoreSize
        }
    }

    override fun changePaintColor(color: Int, invalidate: Boolean) {
        super.changePaintColor(color, invalidate)
        if (invalidate) workspace.invalidate()
    }

    override fun onSaveInstanceState(bundle: Bundle?) {
        super.onSaveInstanceState(bundle)
        bundle?.apply {
            putSerializable(BUNDLE_BASE_SHAPE, baseShape)
            putSerializable(BUNDLE_SHAPE_DRAW_TYPE, shapeDrawType)
            putInt(BUNDLE_OUTLINE_WIDTH, shapeOutlineWidth)
            putInt(BUNDLE_LIGHT_INTENSITY, lightIntensity)
            putInt(BUNDLE_LIGHT_SOFTNESS, lightSoftness)
            putInt(BUNDLE_LIGHT_CORE_SIZE, lightCoreSize)
            putBoolean(BUNDLE_LIGHT_GLOW_ENABLED, lightGlowEnabled)
        }
    }

    override fun onRestoreInstanceState(bundle: Bundle?) {
        super.onRestoreInstanceState(bundle)
        val newBaseShape = bundle?.getSerializable(BUNDLE_BASE_SHAPE) as DrawableShape? ?: return
        val newShapeDrawType =
            bundle?.getSerializable(BUNDLE_SHAPE_DRAW_TYPE) as DrawableStyle? ?: return
        val newShapeOutlineWidth = bundle?.getInt(BUNDLE_OUTLINE_WIDTH) ?: return
        lightIntensity = bundle.getInt(BUNDLE_LIGHT_INTENSITY, lightIntensity)
        lightSoftness = bundle.getInt(BUNDLE_LIGHT_SOFTNESS, lightSoftness)
        lightCoreSize = bundle.getInt(BUNDLE_LIGHT_CORE_SIZE, lightCoreSize)
        lightGlowEnabled = bundle.getBoolean(BUNDLE_LIGHT_GLOW_ENABLED, lightGlowEnabled)
        shapeToolOptionsView.setLightIntensity(lightIntensity)
        shapeToolOptionsView.setLightSoftness(lightSoftness)
        shapeToolOptionsView.setLightCoreSize(lightCoreSize)
        shapeToolOptionsView.setLightGlowEnabled(lightGlowEnabled)
        updateLightDrawableProperties()
        if (baseShape != newBaseShape || shapeDrawType != newShapeDrawType || selectedToolType == ToolType.BLUR) {
            baseShape = newBaseShape
            shapeDrawType = newShapeDrawType
            shapeOutlineWidth = newShapeOutlineWidth
            shapeDrawable = drawableFactory.createDrawable(newBaseShape)
            updateLightDrawableProperties()
            shapeToolOptionsView.setShapeActivated(newBaseShape)
            shapeToolOptionsView.setDrawTypeActivated(newShapeDrawType)
            shapeToolOptionsView.setShapeOutlineWidth(newShapeOutlineWidth)
        }
    }

    override fun drawBitmap(canvas: Canvas, boxWidth: Float, boxHeight: Float) {
        shapePreviewPaint.set(toolPaint.previewPaint)
        preparePaint(shapePreviewPaint)
        applyLightIntensity(shapePreviewPaint)
        prepareShapeRectangle(shapePreviewRect, boxWidth, boxHeight)
        shapeDrawable.draw(canvas, shapePreviewRect, shapePreviewPaint)
    }

    private fun prepareShapeRectangle(shapeRect: RectF, boxWidth: Float, boxHeight: Float) {
        shapeRect.setEmpty()
        val zoomScaling = if (workspace.scale > 1) workspace.scale else 1f
        var shapeOffset = SHAPE_OFFSET / zoomScaling
        shapeOffset = if (shapeOffset > MIN_SHAPE_OFFSET) shapeOffset else MIN_SHAPE_OFFSET
        shapeRect.inset(shapeOffset - boxWidth / 2, shapeOffset - boxHeight / 2)
        if (shapePreviewPaint.style == Paint.Style.STROKE) {
            shapeRect.inset(shapeOutlineWidth / 2f, shapeOutlineWidth / 2f)
        }
    }

    private fun preparePaint(paint: Paint) {
        paint.xfermode = null
        when (shapeDrawType) {
            DrawableStyle.FILL -> {
                paint.style = Paint.Style.FILL
                paint.strokeJoin = Paint.Join.MITER
            }
            DrawableStyle.STROKE -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = shapeOutlineWidth.toFloat()
                paint.strokeCap = Paint.Cap.BUTT
                paint.strokeJoin = Paint.Join.MITER
                paint.strokeMiter *= STROKE_MITER_MULTIPLICATOR
                val antiAlias = shapeOutlineWidth > 1
                paint.isAntiAlias = antiAlias
            }
        }
    }

    override fun onClickOnButton() {
        if (toolPosition.x in -boxWidth / 2..workspace.width + boxWidth / 2 && toolPosition.y in -boxHeight / 2..workspace.height + boxHeight / 2) {
            shapeBitmapPaint.set(toolPaint.paint)
            val shapeRect = RectF()
            preparePaint(shapeBitmapPaint)
            applyLightIntensity(shapeBitmapPaint)
            prepareShapeRectangle(shapeRect, boxWidth, boxHeight)
            val command = commandFactory.createGeometricFillCommand(
                shapeDrawable,
                toPoint(toolPosition),
                shapeRect,
                boxRotation,
                shapeBitmapPaint
            )
            commandManager.addCommand(command)
            highlightBox()
        }
    }

    private fun applyLightIntensity(paint: Paint) {
        if (baseShape == DrawableShape.POINT_LIGHT ||
            baseShape == DrawableShape.AURA_LIGHT ||
            baseShape == DrawableShape.SPOT_LIGHT
        ) {
            paint.alpha = (paint.alpha * lightIntensity / 100).coerceIn(0, 255)
            if (lightGlowEnabled) {
                paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            } else {
                paint.xfermode = null
            }
        }
    }

    fun changeShapeToolLayoutVisibility(willHide: Boolean, disabled: Boolean = false) {
        changeToolLayoutVisibility(shapeToolOptionsView.getShapeToolOptionsLayout(), willHide, disabled)
    }

    override fun onShapeSizeChanged(shapeText: String) {
        shapeToolOptionsView.setShapeSizeText(shapeText)
    }

    override fun onToggleVisibility(isVisible: Boolean) {
        shapeToolOptionsView.toggleShapeSizeVisibility(isVisible)
    }
}
