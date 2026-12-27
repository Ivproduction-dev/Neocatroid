package org.catrobat.catroid.test.paintroid

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.os.Bundle
import androidx.test.espresso.idling.CountingIdlingResource
import com.esotericsoftware.kryo.io.Input
import com.esotericsoftware.kryo.io.Output
import org.catrobat.catroid.paintroid.command.implementation.DefaultCommandFactory
import org.catrobat.catroid.paintroid.command.implementation.DefaultCommandManager
import org.catrobat.catroid.paintroid.command.implementation.EffectsCommand
import org.catrobat.catroid.paintroid.command.serialization.CommandSerializer
import org.catrobat.catroid.paintroid.common.CommonFactory
import org.catrobat.catroid.paintroid.contract.MainActivityContracts
import org.catrobat.catroid.paintroid.model.Layer
import org.catrobat.catroid.paintroid.model.LayerModel
import org.catrobat.catroid.paintroid.tools.Tool
import org.catrobat.catroid.paintroid.tools.effects.Effect
import org.catrobat.catroid.paintroid.tools.effects.EffectSettings
import org.catrobat.catroid.paintroid.tools.effects.EffectsPreview
import org.catrobat.catroid.paintroid.tools.effects.EffectsState
import org.catrobat.catroid.paintroid.tools.effects.Glitch
import org.catrobat.catroid.paintroid.tools.effects.Noise
import org.catrobat.catroid.paintroid.tools.effects.Tone
import org.catrobat.catroid.paintroid.tools.effects.Vignette
import org.catrobat.catroid.paintroid.tools.implementation.DefaultContextCallback
import org.catrobat.catroid.paintroid.tools.implementation.DefaultToolPaint
import org.catrobat.catroid.paintroid.tools.implementation.DefaultWorkspace
import org.catrobat.catroid.paintroid.tools.implementation.EffectsTool
import org.catrobat.catroid.paintroid.tools.options.EffectsToolOptionsView
import org.catrobat.catroid.paintroid.tools.options.ToolOptionsViewController
import org.catrobat.catroid.paintroid.ui.Perspective
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class EffectsToolTest {
    private val context = RuntimeEnvironment.getApplication()
    private val layers = LayerModel()
    private val history = DefaultCommandManager(CommonFactory(), layers)
    private val factory = DefaultCommandFactory()

    private fun bitmap(color: Int = Color.TRANSPARENT) =
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun tool() = EffectsTool(
        mock(EffectsToolOptionsView::class.java), DefaultContextCallback(context),
        mock(ToolOptionsViewController::class.java), DefaultToolPaint(context),
        DefaultWorkspace(layers, Perspective(layers.width, layers.height)) {},
        CountingIdlingResource("effects"), history, 0L
    )

    private fun render(tool: EffectsTool) = bitmap().also {
        layers.drawLayersOntoCanvasCorrectOrder(Canvas(it), layers.currentLayer?.let(layers::getLayerIndexOf), null, tool)
    }

    @Test
    fun blankLayerEffectsProduceTranslucentPixelsAndMatchReplay() {
        for (effects in listOf(setOf(Effect.VIGNETTE), setOf(Effect.NOISE), setOf(Effect.GLITCH), Effect.values().toSet())) {
            val source = bitmap()
            val area = Rect(6, 5, 46, 56)
            val command = EffectsCommand(EffectSettings(effects), area)
            val preview = EffectsPreview()
            preview.prepare(source, command, false)
            val shown = bitmap()
            preview.drawLayer(Canvas(shown), source, Paint())
            layers.currentLayer = Layer(source)
            command.run(Canvas(source), layers)
            assertTrue(effects.toString(), shown.sameAs(source))
            assertEquals(Color.TRANSPARENT, source.getPixel(0, 0))
            assertTrue(effects.toString(), (area.left until area.right).any { x ->
                (area.top until area.bottom).any { y -> Color.alpha(source.getPixel(x, y)) in 1..254 }
            })
        }
    }

    @Test
    fun saveAppliesThePreviewOnceEvenAfterManualConfirmation() {
        history.setInitialStateCommand(factory.createInitCommand(bitmap()))
        history.reset()
        val tool = tool()
        val shown = render(tool)
        assertTrue(tool.applyPendingEffect())
        assertEquals(1, history.getUndoCommandCount())
        assertTrue(shown.sameAs(layers.getBitmapOfAllLayers()))
        tool.update(EffectsState().select(Effect.GLITCH))
        tool.onClickOnButton()
        assertTrue(tool.applyPendingEffect())
        assertEquals(2, history.getUndoCommandCount())
    }

    @Test
    fun blankLayerHasDarkVignetteEdgesAndDistinctGlitchBands() {
        fun render(effect: Effect): Bitmap {
            val source = bitmap()
            layers.currentLayer = Layer(source)
            EffectsCommand(EffectSettings(setOf(effect))).run(Canvas(source), layers)
            return source
        }
        val vignette = render(Effect.VIGNETTE)
        assertEquals(Color.TRANSPARENT, vignette.getPixel(32, 32))
        assertTrue(Color.alpha(vignette.getPixel(32, 0)) >= 165)
        assertTrue(Color.alpha(vignette.getPixel(32, 7)) >= 80)
        val glitch = render(Effect.GLITCH)
        val pixels = IntArray(64 * 64)
        glitch.getPixels(pixels, 0, 64, 0, 0, 64, 64)
        assertTrue(pixels.any { Color.alpha(it) >= 125 && Color.red(it) != Color.blue(it) })
        assertTrue(pixels.all { Color.alpha(it) < 255 })
    }

    @Test
    fun emptyCropOfDrawingStaysTransparentEvenAfterBlankPreview() {
        val source = bitmap()
        val command = EffectsCommand(EffectSettings(Effect.values().toSet()), Rect(0, 0, 32, 32))
        val preview = EffectsPreview()
        preview.prepare(source, command, false)
        source.setPixel(63, 63, Color.RED)
        preview.prepare(source, command, false)
        val shown = bitmap()
        preview.drawLayer(Canvas(shown), source, Paint())
        assertTrue(shown.sameAs(source))
        layers.currentLayer = Layer(source)
        command.run(Canvas(source), layers)
        assertTrue(shown.sameAs(source))
    }

    @Test
    fun monochromeOnBlankLayerDoesNotAddUndoStep() {
        history.setInitialStateCommand(factory.createInitCommand(bitmap()))
        history.reset()
        val tool = tool()
        tool.update(EffectsState().select(Effect.MONO))
        tool.onClickOnButton()
        assertFalse(history.isUndoAvailable)
    }

    @Test
    fun selectionClipsToLayerAndKeepsAlpha() {
        val source = bitmap(Color.RED).apply {
            setPixel(3, 4, Color.TRANSPARENT)
            setPixel(4, 4, Color.argb(125, 50, 120, 230))
        }
        layers.currentLayer = Layer(source)
        EffectsCommand(EffectSettings(setOf(Effect.MONO)), Rect(-2, 1, 20, 32)).run(Canvas(source), layers)
        assertEquals(Color.RED, source.getPixel(20, 2))
        assertEquals(Color.TRANSPARENT, source.getPixel(3, 4))
        assertEquals(125, Color.alpha(source.getPixel(4, 4)))
        val gray = source.getPixel(0, 2)
        assertEquals(Color.red(gray), Color.green(gray))
        assertEquals(Color.green(gray), Color.blue(gray))
    }

    @Test
    fun thresholdAndSepiaHaveDistinctTones() {
        val source = bitmap(Color.GRAY)
        layers.currentLayer = Layer(source)
        fun apply(mode: Tone.Mode) {
            val settings = EffectSettings(setOf(Effect.MONO), tone = Tone(mode = mode, threshold = 220))
            EffectsCommand(settings).run(Canvas(source), layers)
        }
        apply(Tone.Mode.THRESHOLD)
        assertEquals(Color.BLACK, source.getPixel(0, 0))
        source.eraseColor(Color.GRAY)
        apply(Tone.Mode.SEPIA)
        val sepia = source.getPixel(0, 0)
        assertTrue(Color.red(sepia) > Color.blue(sepia))
    }

    @Test
    fun grainAndGlitchAreRepeatableAndConfinedToTheSprite() {
        val source = bitmap(Color.GRAY).apply { setPixel(15, 12, Color.TRANSPARENT) }
        fun filtered(seed: Int) = source.copy(Bitmap.Config.ARGB_8888, true).also {
            layers.currentLayer = Layer(it)
            val settings = EffectSettings(setOf(Effect.NOISE, Effect.GLITCH), noise = Noise(seed = seed))
            EffectsCommand(settings).run(Canvas(it), layers)
        }
        val first = filtered(15)
        assertTrue(first.sameAs(filtered(15)))
        assertFalse(first.sameAs(filtered(16)))
        assertEquals(Color.TRANSPARENT, first.getPixel(15, 12))
    }

    @Test
    fun invertedVignetteFollowsTouchAndRestoresCenter() {
        history.setInitialStateCommand(factory.createInitCommand(bitmap(Color.WHITE)))
        history.reset()
        val original = tool()
        original.update(EffectsState(settings = EffectSettings(vignette = Vignette(amount = 100, inverted = true))))
        original.handleDown(PointF(8f, 8f))
        original.handleMove(PointF(48f, 8f))
        original.handleUp(PointF(48f, 8f))
        val bundle = Bundle()
        original.onSaveInstanceState(bundle)
        val restored = tool()
        restored.onRestoreInstanceState(bundle)
        restored.onClickOnButton()
        val result = layers.layers.first().bitmap
        assertEquals(Color.BLACK, result.getPixel(48, 8))
        assertEquals(Color.WHITE, result.getPixel(0, 63))
    }

    @Test
    fun previewMatchesCombinedCommandAndUndoRestoresHiddenLayers() {
        val source = bitmap(Color.RED)
        history.setInitialStateCommand(factory.createInitCommand(listOf(Layer(source), Layer(bitmap(Color.GREEN)))))
        history.reset()
        layers.layers[1].isVisible = false
        val tool = tool()
        val settings = EffectSettings(Effect.values().toSet(), vignette = Vignette(separateLayer = true))
        tool.update(EffectsState(selected = Effect.GLITCH, combine = true, settings = settings))
        val preview = render(tool)
        assertTrue(layers.layers.first().bitmap.sameAs(source))
        assertFalse(history.isUndoAvailable)
        tool.showOriginal(true)
        assertTrue(source.sameAs(render(tool)))
        tool.showOriginal(false)
        tool.onClickOnButton()
        tool.onClickOnButton()
        assertEquals(1, history.getUndoCommandCount())
        assertEquals(3, layers.layerCount)
        assertEquals(Color.TRANSPARENT, layers.layers[0].bitmap.getPixel(32, 32))
        assertNotEquals(0, Color.alpha(layers.layers[0].bitmap.getPixel(0, 0)))
        assertTrue(preview.sameAs(layers.getBitmapOfAllLayers()))
        history.undo()
        assertEquals(2, layers.layerCount)
        assertFalse(layers.layers[1].isVisible)
        assertTrue(source.sameAs(render(tool)))
        history.redo()
        assertTrue(preview.sameAs(render(tool)))
    }

    @Test
    fun pinchingCancelsAnAccidentalCenterMove() {
        history.setInitialStateCommand(factory.createInitCommand(bitmap(Color.WHITE)))
        history.reset()
        val tool = tool()
        val before = render(tool)
        tool.handleDown(PointF(12f, 10f))
        tool.handleMove(PointF(10f, 6f))
        tool.resetInternalState(Tool.StateChange.MOVE_CANCELED)
        assertTrue(before.sameAs(render(tool)))
    }

    @Test
    fun reducedPreviewLeavesSinglePixelsOutsideTheSelectionUntouched() {
        val source = Bitmap.createBitmap(1000, 800, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
            setPixel(1, 1, Color.BLUE)
        }
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val preview = EffectsPreview()
        val command = EffectsCommand(EffectSettings(setOf(Effect.MONO)), Rect(30, 30, 700, 600))
        preview.prepare(source, command, true)
        preview.drawLayer(Canvas(output), source, Paint())
        assertEquals(Color.BLUE, output.getPixel(1, 1))
        assertNotEquals(Color.RED, output.getPixel(50, 50))
    }

    @Test
    fun savingAfterUndoKeepsOnlyAppliedCommandsAndDoesNotClearRedo() {
        history.setInitialStateCommand(factory.createInitCommand(bitmap(Color.WHITE)))
        history.reset()
        val opacity = factory.createLayerOpacityCommand(0, 65)
        history.addCommand(opacity)
        history.addCommand(EffectsCommand(EffectSettings(vignette = Vignette(separateLayer = true))))
        history.undo()
        assertEquals(listOf(opacity), history.getCommandManagerModelForCatrobatImage()?.commands)
        assertTrue(history.isRedoAvailable)
        assertEquals(1, layers.layerCount)
        assertEquals(65, layers.layers.first().opacityPercentage)
    }

    @Test
    fun commandRoundTripsWithSelectionSeedsAndModes() {
        val serializer = CommandSerializer(context, history, mock(MainActivityContracts.Model::class.java))
        val settings = EffectSettings(
            Effect.values().toSet(), Vignette(color = Color.RED, centerX = .23f, separateLayer = true),
            Tone(mode = Tone.Mode.SEPIA), Noise(mode = Noise.Mode.COLOR, seed = -7), Glitch(seed = 75)
        )
        val command = EffectsCommand(settings, Rect(3, 7, 20, 38))
        val output = Output(1024)
        serializer.kryo.writeClassAndObject(output, command)
        assertEquals(command, serializer.kryo.readClassAndObject(Input(output.toBytes())))
    }
}
