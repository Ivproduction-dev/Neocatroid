package org.catrobat.catroid.test.paintroid

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import androidx.test.espresso.idling.CountingIdlingResource
import com.esotericsoftware.kryo.io.Input
import com.esotericsoftware.kryo.io.Output
import org.catrobat.catroid.paintroid.command.implementation.BlurCommand
import org.catrobat.catroid.paintroid.command.implementation.DefaultCommandFactory
import org.catrobat.catroid.paintroid.command.implementation.DefaultCommandManager
import org.catrobat.catroid.paintroid.command.serialization.CommandSerializer
import org.catrobat.catroid.paintroid.common.CommonFactory
import org.catrobat.catroid.paintroid.contract.MainActivityContracts
import org.catrobat.catroid.paintroid.model.Layer
import org.catrobat.catroid.paintroid.model.LayerModel
import org.catrobat.catroid.paintroid.tools.drawable.DrawableShape
import org.catrobat.catroid.paintroid.tools.helper.BoxBlur
import org.catrobat.catroid.paintroid.tools.implementation.BlurTool
import org.catrobat.catroid.paintroid.tools.implementation.DefaultContextCallback
import org.catrobat.catroid.paintroid.tools.implementation.DefaultToolPaint
import org.catrobat.catroid.paintroid.tools.implementation.DefaultWorkspace
import org.catrobat.catroid.paintroid.tools.options.ShapeToolOptionsView
import org.catrobat.catroid.paintroid.tools.options.ToolOptionsViewController
import org.catrobat.catroid.paintroid.ui.Perspective
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
class BlurToolTest {
    private val layers = LayerModel()
    private val history = DefaultCommandManager(CommonFactory(), layers)
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var controls: ShapeToolOptionsView.Callback
    private val options = object : ShapeToolOptionsView by mock(ShapeToolOptionsView::class.java) {
        override fun setCallback(callback: ShapeToolOptionsView.Callback) {
            controls = callback
        }
    }

    private fun bitmap(size: Int = 64) = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)

    private fun newTool() = BlurTool(
        options, DefaultContextCallback(context),
        mock(ToolOptionsViewController::class.java), DefaultToolPaint(context),
        DefaultWorkspace(layers, Perspective(layers.width, layers.height)) {},
        CountingIdlingResource("blur"), history, 0L
    )

    @Test
    fun previewDoesNotChangeLayerAndMatchesOneUndoableCommand() {
        val original = bitmap().apply { setPixel(32, 32, Color.RED) }
        val background = bitmap().apply { eraseColor(Color.BLUE) }
        val foreground = Layer(original).apply { opacityPercentage = 50 }
        history.setInitialStateCommand(DefaultCommandFactory().createInitCommand(listOf(foreground, Layer(background))))
        history.reset()
        val tool = newTool().apply {
            boxWidth = 40f
            boxHeight = 40f
            toolPosition.set(32f, 32f)
        }
        controls.setOutlineWidth(1)
        fun render() = bitmap().also { layers.drawLayersOntoCanvasCorrectOrder(Canvas(it), 0, null, tool) }
        val before = layers.getBitmapOfAllLayers()!!.getPixel(32, 32)
        val preview = render().getPixel(32, 32)
        assertTrue(Color.red(preview) in 1 until Color.red(before))
        assertTrue(layers.layers[0].bitmap.sameAs(original))
        assertFalse(history.isUndoAvailable)

        tool.onClickOnButton()
        assertFalse(tool.hasPendingBlur())
        assertEquals(1, history.getUndoCommandCount())
        assertEquals(preview, layers.getBitmapOfAllLayers()!!.getPixel(32, 32))
        assertEquals(preview, render().getPixel(32, 32))
        assertTrue(layers.layers[1].bitmap.sameAs(background))
        history.undo()
        assertTrue(layers.layers[0].bitmap.sameAs(original))
        assertEquals(before, render().getPixel(32, 32))
        history.redo()
        assertEquals(preview, render().getPixel(32, 32))
        history.undo()
        tool.onClickOnButton()
        assertEquals(preview, render().getPixel(32, 32))
        assertFalse(history.isRedoAvailable)
    }

    @Test
    fun blurOnBlankLayerDoesNotAddUndoStep() {
        history.setInitialStateCommand(DefaultCommandFactory().createInitCommand(bitmap()))
        history.reset()
        newTool().onClickOnButton()
        assertFalse(history.isUndoAvailable)
    }

    @Test
    fun restoredSelectionKeepsRadiusAndDoesNotReapplyWhenSwitchingTools() {
        val drawing = bitmap().apply { setPixel(10, 20, Color.BLUE) }
        history.setInitialStateCommand(DefaultCommandFactory().createInitCommand(drawing))
        history.reset()
        val tool = newTool().apply {
            toolPosition.set(10f, 20f)
            boxWidth = 20f
            boxHeight = 30f
            boxRotation = 45f
        }
        controls.setOutlineWidth(9)
        val state = Bundle()
        tool.onSaveInstanceState(state)
        val restored = newTool()
        restored.onRestoreInstanceState(state)
        restored.onClickOnButton()
        assertEquals(BlurCommand(DrawableShape.RECTANGLE, 10f, 20f, 20f, 30f, 45f, 9), history.lastExecutedCommand)
        restored.onSaveInstanceState(state)
        val applied = newTool()
        applied.onRestoreInstanceState(state)
        assertFalse(applied.hasPendingBlur())
        assertEquals(1, history.getUndoCommandCount())
        controls.setToolType(DrawableShape.HEART)
        assertTrue(applied.hasPendingBlur())
        applied.onClickOnButton()
        assertEquals(2, history.getUndoCommandCount())
    }

    @Test
    fun rotatedOvalKeepsCornersAndPixelsOutsideTheSelection() {
        val source = bitmap().apply {
            eraseColor(Color.BLACK)
            setPixel(32, 42, Color.WHITE)
            setPixel(37, 46, Color.WHITE)
            setPixel(42, 32, Color.WHITE)
        }
        layers.currentLayer = Layer(source)
        val command = BlurCommand(DrawableShape.OVAL, 32f, 32f, 32f, 12f, 90f, 1)
        command.run(Canvas(source), layers)
        assertEquals(Color.rgb(28, 28, 28), source.getPixel(32, 42))
        assertEquals(Color.WHITE, source.getPixel(37, 46))
        assertEquals(Color.WHITE, source.getPixel(42, 32))
        assertNull(command.copy(x = -20f).bounds(source))
    }

    @Test
    fun transparentEdgesUseAlphaWeightedColorsAndClipToImage() {
        val source = bitmap(5).apply { setPixel(0, 0, Color.RED) }
        val bounds = Rect(0, 0, 1, 1)
        assertEquals(Color.argb(64, 255, 0, 0), BoxBlur(source, bounds, 1).render().getPixel(0, 0))
        assertEquals(Color.argb(10, 255, 0, 0), BoxBlur(source, bounds, 100).render().getPixel(0, 0))
        assertEquals(Color.TRANSPARENT, BoxBlur(source, Rect(4, 4, 5, 5), 1).render().getPixel(0, 0))
        val white = bitmap(201).apply { eraseColor(Color.WHITE) }
        val center = Rect(100, 100, 101, 101)
        assertEquals(Color.WHITE, BoxBlur(white, center, 100).render().getPixel(0, 0))
    }

    @Test
    fun commandRoundTripsWithShapeAndRadius() {
        val serializer = CommandSerializer(context, history, mock(MainActivityContracts.Model::class.java))
        val command = BlurCommand(DrawableShape.STAR, 16.5f, 12f, 28f, 30f, 35f, 7)
        val output = Output(128)
        serializer.kryo.writeClassAndObject(output, command)
        assertEquals(command, serializer.kryo.readClassAndObject(Input(output.toBytes())))
    }
}
