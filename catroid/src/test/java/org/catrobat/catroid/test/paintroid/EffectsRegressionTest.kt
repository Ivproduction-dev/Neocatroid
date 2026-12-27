package org.catrobat.catroid.test.paintroid

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.test.espresso.idling.CountingIdlingResource
import org.catrobat.catroid.paintroid.command.implementation.DefaultCommandFactory
import org.catrobat.catroid.paintroid.command.implementation.DefaultCommandManager
import org.catrobat.catroid.paintroid.command.implementation.EffectsCommand
import org.catrobat.catroid.paintroid.common.CommonFactory
import org.catrobat.catroid.paintroid.model.LayerModel
import org.catrobat.catroid.paintroid.tools.effects.Effect
import org.catrobat.catroid.paintroid.tools.effects.EffectSettings
import org.catrobat.catroid.paintroid.tools.effects.EffectsPreview
import org.catrobat.catroid.paintroid.tools.effects.Glitch
import org.catrobat.catroid.paintroid.tools.implementation.DefaultContextCallback
import org.catrobat.catroid.paintroid.tools.implementation.DefaultToolPaint
import org.catrobat.catroid.paintroid.tools.implementation.DefaultWorkspace
import org.catrobat.catroid.paintroid.tools.implementation.EffectsTool
import org.catrobat.catroid.paintroid.tools.options.EffectsToolOptionsView
import org.catrobat.catroid.paintroid.tools.options.ToolOptionsViewController
import org.catrobat.catroid.paintroid.ui.Perspective
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EffectsRegressionTest {
    private val context = RuntimeEnvironment.getApplication()
    private val layers = LayerModel()
    private val history = DefaultCommandManager(CommonFactory(), layers)
    private val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)

    private fun open(): EffectsTool {
        history.setInitialStateCommand(DefaultCommandFactory().createInitCommand(image))
        history.reset()
        return EffectsTool(mock(EffectsToolOptionsView::class.java), DefaultContextCallback(context),
            mock(ToolOptionsViewController::class.java), DefaultToolPaint(context),
            DefaultWorkspace(layers, Perspective(64, 64)) {}, CountingIdlingResource("effects"), history, 0L)
    }

    @Test fun hiddenLayerPreventsSaveAndRetainsPreviewSettings() {
        image.eraseColor(Color.RED)
        val tool = open()
        tool.update(tool.state.select(Effect.MONO))
        val layer = requireNotNull(layers.currentLayer)
        layer.isVisible = false
        assertFalse(tool.applyPendingEffect())
        assertFalse(history.isUndoAvailable)
        layer.isVisible = true
        assertTrue(tool.applyPendingEffect())
        assertEquals(Color.rgb(76, 76, 76), layer.bitmap.getPixel(32, 32))
    }

    @Test fun noiseCoversEmptySelectionWithoutTouchingDrawingOutsideIt() {
        image.setPixel(0, 0, Color.RED)
        val tool = open()
        tool.update(tool.state.select(Effect.NOISE).copy(selectionOnly = true))
        tool.onClickOnButton()
        val bitmap = requireNotNull(layers.currentLayer).bitmap
        assertEquals(Color.RED, bitmap.getPixel(0, 0))
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(63, 63))
        assertTrue((16..47).any { Color.alpha(bitmap.getPixel(it, 32)) > 0 })
    }

    @Test fun blackStrokeHasVisibleGrainAndGlitchBeyondItsEdge() {
        for (effect in listOf(Effect.NOISE, Effect.GLITCH, Effect.VIGNETTE)) {
            for (y in 0..63) image.setPixel(32, y, Color.BLACK)
            val tool = open()
            tool.update(tool.state.select(effect))
            val shown = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            layers.drawLayersOntoCanvasCorrectOrder(Canvas(shown), 0, null, tool)
            tool.onClickOnButton()
            assertTrue(shown.sameAs(layers.getBitmapOfAllLayers()))
            when (effect) {
                Effect.NOISE -> assertTrue((0..63).any { Color.red(shown.getPixel(32, it)) > 30 })
                Effect.GLITCH -> assertTrue((0..63).any { Color.alpha(shown.getPixel(29, it)) > 0 })
                else -> assertTrue(Color.alpha(shown.getPixel(0, 0)) > 100)
            }
        }
    }

    @Test fun reducedPreviewKeepsOnePixelChannelShift() {
        val source = Bitmap.createBitmap(2048, 2048, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.BLACK)
        Canvas(source).drawRect(Rect(1024, 0, 2048, 2048), Paint().apply { color = Color.WHITE })
        val settings = EffectSettings(setOf(Effect.GLITCH), glitch = Glitch(rgbShift = 1, bands = 0,
            offset = 0, scanlines = 0, interference = 0))
        val preview = EffectsPreview()
        preview.prepare(source, EffectsCommand(settings), false)
        val shown = Bitmap.createBitmap(2048, 2048, Bitmap.Config.ARGB_8888)
        preview.drawLayer(Canvas(shown), source, Paint())
        val edge = shown.getPixel(1023, 512)
        assertTrue(Color.red(edge) > Color.blue(edge))
    }
}
