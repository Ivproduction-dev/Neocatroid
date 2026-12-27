package org.catrobat.catroid.test.paintroid

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import org.catrobat.catroid.paintroid.command.implementation.BlurCommand
import org.catrobat.catroid.paintroid.command.implementation.DefaultCommandFactory
import org.catrobat.catroid.paintroid.command.implementation.DefaultCommandManager
import org.catrobat.catroid.paintroid.command.implementation.EffectsCommand
import org.catrobat.catroid.paintroid.common.CommonFactory
import org.catrobat.catroid.paintroid.model.Layer
import org.catrobat.catroid.paintroid.model.LayerModel
import org.catrobat.catroid.paintroid.tools.drawable.DrawableShape
import org.catrobat.catroid.paintroid.tools.effects.BlurPreview
import org.catrobat.catroid.paintroid.tools.effects.Effect
import org.catrobat.catroid.paintroid.tools.effects.EffectSettings
import org.catrobat.catroid.paintroid.tools.effects.EffectsPreview
import org.catrobat.catroid.paintroid.tools.effects.Glitch
import org.catrobat.catroid.paintroid.tools.effects.Noise
import org.catrobat.catroid.paintroid.tools.effects.PreviewKey
import org.catrobat.catroid.paintroid.tools.effects.PreviewQueue
import org.catrobat.catroid.paintroid.tools.effects.Vignette
import org.catrobat.catroid.paintroid.tools.helper.BoxBlur
import org.catrobat.catroid.paintroid.tools.helper.JavaFillAlgorithm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaintroidPipelineTest {
    private fun bitmap(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

    @Test fun rapidSliderUpdatesPublishDuringTheDragAndSkipIntermediateRequests() {
        val image = bitmap(300, 300)
        val region = Rect(0, 0, 300, 300)
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val lastStarted = CountDownLatch(1)
        val releaseLast = CountDownLatch(1)
        val published = CountDownLatch(2)
        val renders = mutableListOf<Int>()
        val queue = PreviewQueue<Int>(published::countDown) { key, frame, cancelled ->
            renders.add(key.command)
            if (key.command == 1) {
                firstStarted.countDown()
                releaseFirst.await(5, TimeUnit.SECONDS)
            } else {
                lastStarted.countDown()
                releaseLast.await(5, TimeUnit.SECONDS)
            }
            frame.layer = bitmap(300, 300).apply { eraseColor(Color.rgb(key.command, 0, 0)) }
            !cancelled()
        }
        try {
            queue.request(PreviewKey(image, region, 1))
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS))
            for (value in 2..25) queue.request(PreviewKey(image, region, value))
            releaseFirst.countDown()
            assertTrue(lastStarted.await(5, TimeUnit.SECONDS))
            assertTrue(queue.draw { assertEquals(1, Color.red(it.layer!!.getPixel(0, 0))) })
            assertNull(queue.take(image, 25, region))
            releaseLast.countDown()
            assertTrue(published.await(5, TimeUnit.SECONDS))
            assertEquals(listOf(1, 25), renders)
            assertTrue(queue.draw { assertEquals(25, Color.red(it.layer!!.getPixel(0, 0))) })
        } finally {
            releaseFirst.countDown()
            releaseLast.countDown()
            queue.clear()
        }
    }

    @Test fun previewForApplyRequiresExactSourceAndResolution() {
        val source = bitmap(720, 1600)
        val preview = EffectsPreview()
        val command = EffectsCommand(EffectSettings(setOf(Effect.MONO)))
        preview.prepare(source, command, false)
        assertNull(preview.take(source, command))
        val crop = command.copy(selection = Rect(3, 4, 70, 60))
        preview.prepare(source, crop, true)
        source.eraseColor(Color.GREEN)
        assertNull(preview.take(source, crop))
        preview.prepare(source, crop, false)
        val frame = requireNotNull(preview.take(source, crop))
        assertFalse(frame.layer!!.isRecycled)
        assertNull(preview.take(source, crop))
        frame.release()
    }

    @Test fun previewStaysBoundedAfterRelease() {
        val image = bitmap(1024, 1024).apply { eraseColor(Color.RED) }
        val command = EffectsCommand(EffectSettings(Effect.values().toSet()))
        val preview = EffectsPreview()
        preview.prepare(image, command, false)
        assertTrue(preview.pixelCount in 1..262144)
        assertEquals(Color.RED, image.getPixel(45, 75))
    }

    @Test fun movingAndRotatingTheMaskCanUseTheSameBlurredPixels() {
        val image = bitmap(450, 430).apply {
            eraseColor(Color.BLUE)
            setPixel(230, 202, Color.TRANSPARENT)
        }
        val expected = image.copy(Bitmap.Config.ARGB_8888, true)
        val preview = BlurPreview(image)
        val start = BlurCommand(DrawableShape.RECTANGLE, 210f, 210f, 60f, 54f, 0f, 3)
        preview.prepare(image, start, requireNotNull(start.bounds(image)))
        val moved = start.copy(x = 230f, shape = DrawableShape.OVAL, rotation = 27f)
        val area = requireNotNull(moved.bounds(image))
        assertNull(preview.take(image, moved.copy(radius = 7), area))
        moved.prepared = requireNotNull(preview.take(image, moved, area))
        val model = LayerModel()
        model.currentLayer = Layer(image)
        moved.run(Canvas(image), model)
        model.currentLayer = Layer(expected)
        moved.run(Canvas(expected), model)
        assertTrue(image.sameAs(expected))
        assertNull(moved.prepared)
    }

    @Test fun changingTheLayerBeforeCommitDiscardsPreparedPixels() {
        val image = bitmap(91, 103).apply { eraseColor(Color.RED) }
        val model = LayerModel().apply { currentLayer = Layer(image) }
        val command = EffectsCommand(EffectSettings(setOf(Effect.MONO)))
        command.prepare(model)
        val stale = requireNotNull(command.prepared?.layer)
        image.eraseColor(Color.GREEN)
        command.run(Canvas(image), model)
        assertEquals(Color.rgb(149, 149, 149), image.getPixel(40, 40))
        assertTrue(stale.isRecycled)
        assertNull(command.prepared)
    }

    @Test fun preparedSelectionAndOverlayMatchReplayAtNonZeroOrigin() {
        fun model() = LayerModel().apply {
            val layer = Layer(bitmap(131, 97).apply { eraseColor(Color.argb(143, 45, 87, 214)) })
            addLayerAt(0, layer)
            currentLayer = layer
        }
        val first = model()
        val replay = model()
        val command = EffectsCommand(EffectSettings(Effect.values().toSet(), Vignette(separateLayer = true)),
            Rect(37, 10, 112, 81))
        command.prepare(first)
        command.run(Canvas(first.currentLayer!!.bitmap), first)
        command.run(Canvas(replay.currentLayer!!.bitmap), replay)
        assertEquals(2, first.layerCount)
        assertEquals(Color.TRANSPARENT, first.layers[0].bitmap.getPixel(36, 10))
        assertTrue(first.layers[0].bitmap.sameAs(replay.layers[0].bitmap))
        assertTrue(first.layers[1].bitmap.sameAs(replay.layers[1].bitmap))
    }

    @Test fun cachedStagesMatchDirectProcessingAfterASeedChange() {
        val image = bitmap(81, 137).apply { eraseColor(Color.argb(131, 24, 73, 215)) }
        val settings = EffectSettings(Effect.values().toSet(), noise = Noise(seed = -75), glitch = Glitch(seed = 73))
        val preview = EffectsPreview()
        preview.prepare(image, EffectsCommand(settings), true)
        val command = EffectsCommand(settings.copy(glitch = Glitch(seed = -1337)))
        preview.prepare(image, command, false)
        val rendered = bitmap(81, 137)
        preview.drawLayer(Canvas(rendered), image, Paint())
        val model = LayerModel()
        val manager = DefaultCommandManager(CommonFactory(), model)
        manager.setInitialStateCommand(DefaultCommandFactory().createInitCommand(image))
        manager.reset()
        manager.addCommand(command)
        assertTrue(rendered.sameAs(model.getBitmapOfAllLayers()))
    }

    @Test fun transparentBlurCrossesRowGroupsAtBothImageEdges() {
        val image = bitmap(27, 129)
        for (y in 0 until image.height) image.setPixel(0, y, Color.RED)
        val result = BoxBlur(image, Rect(0, 0, 21, 129), 2).render()
        for (y in 0 until image.height) {
            assertEquals(Color.argb(85, 255, 0, 0), result.getPixel(0, y))
            assertEquals(Color.argb(51, 255, 0, 0), result.getPixel(2, y))
            assertEquals(0, result.getPixel(3, y))
        }
    }

    @Test fun fillRespectsDisconnectedRegionsAndToleranceIncludingAlpha() {
        val image = bitmap(513, 321).apply { eraseColor(Color.BLACK) }
        for (y in 0 until image.height) image.setPixel(17, y, Color.TRANSPARENT)
        image.setPixel(15, 10, Color.argb(250, 0, 0, 0))
        JavaFillAlgorithm().apply {
            setParameters(image, Point(0, 0), Color.BLUE, Color.BLACK, 5f)
            performFilling()
        }
        assertEquals(Color.BLUE, image.getPixel(15, 10))
        assertEquals(Color.BLUE, image.getPixel(16, 320))
        assertEquals(Color.TRANSPARENT, image.getPixel(17, 20))
        assertEquals(Color.BLACK, image.getPixel(18, 20))
    }
}
