package org.catrobat.catroid.test.paintroid

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.view.ContextThemeWrapper
import android.widget.CheckBox
import android.widget.LinearLayout
import androidx.fragment.app.FragmentActivity
import androidx.test.espresso.idling.CountingIdlingResource
import com.esotericsoftware.kryo.io.Input
import com.esotericsoftware.kryo.io.Output
import org.catrobat.catroid.R
import org.catrobat.catroid.paintroid.UserPreferences
import org.catrobat.catroid.paintroid.command.implementation.DefaultCommandFactory
import org.catrobat.catroid.paintroid.command.implementation.DefaultCommandManager
import org.catrobat.catroid.paintroid.command.implementation.EffectsCommand
import org.catrobat.catroid.paintroid.command.serialization.CommandSerializer
import org.catrobat.catroid.paintroid.common.CommonFactory
import org.catrobat.catroid.paintroid.common.PERMISSION_EXTERNAL_STORAGE_SAVE_CONFIRMED_FINISH
import org.catrobat.catroid.paintroid.common.SAVE_IMAGE_DEFAULT
import org.catrobat.catroid.paintroid.contract.MainActivityContracts
import org.catrobat.catroid.paintroid.controller.ToolController
import org.catrobat.catroid.paintroid.model.LayerModel
import org.catrobat.catroid.paintroid.model.MainActivityModel
import org.catrobat.catroid.paintroid.presenter.MainActivityPresenter
import org.catrobat.catroid.paintroid.tools.ToolType
import org.catrobat.catroid.paintroid.tools.effects.EffectCoverage
import org.catrobat.catroid.paintroid.tools.implementation.DefaultContextCallback
import org.catrobat.catroid.paintroid.tools.implementation.DefaultToolPaint
import org.catrobat.catroid.paintroid.tools.implementation.DefaultWorkspace
import org.catrobat.catroid.paintroid.tools.implementation.EffectsTool
import org.catrobat.catroid.paintroid.tools.options.ToolOptionsViewController
import org.catrobat.catroid.paintroid.ui.Perspective
import org.catrobat.catroid.paintroid.ui.tools.DefaultEffectsToolOptionsView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "ru-w320dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EffectsWorkflowTest {
    private val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
    private val root = LinearLayout(ContextThemeWrapper(activity, R.style.PocketPaintTheme))
    private val layers = LayerModel()
    private val history = DefaultCommandManager(CommonFactory(), layers)
    private val factory = DefaultCommandFactory()
    private val model = MainActivityModel()
    private val serializer = CommandSerializer(activity, history, model)
    private val navigator = mock(MainActivityContracts.Navigator::class.java)
    private val interactor = mock(MainActivityContracts.Interactor::class.java)
    private val controller = mock(ToolController::class.java)
    private val frameReady = CountDownLatch(1)
    private lateinit var presenter: MainActivityPresenter
    private lateinit var tool: EffectsTool

    @Before fun openRedDrawing() {
        val source = Bitmap.createBitmap(320, 640, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.RED)
        history.setInitialStateCommand(factory.createInitCommand(source))
        history.reset()
        val workspace = DefaultWorkspace(layers, Perspective(320, 640)) {
            if (Thread.currentThread() !== android.os.Looper.getMainLooper().thread) frameReady.countDown()
        }
        val idle = CountingIdlingResource("effects")
        tool = EffectsTool(DefaultEffectsToolOptionsView(root, activity), DefaultContextCallback(activity),
            mock(ToolOptionsViewController::class.java), DefaultToolPaint(activity), workspace, idle, history, 0L)
        `when`(controller.currentTool).thenReturn(tool)
        `when`(controller.toolType).thenReturn(ToolType.EFFECTS)
        `when`(controller.toolList).thenReturn(hashSetOf(ToolType.BLUR))
        presenter = MainActivityPresenter(activity, mock(MainActivityContracts.MainView::class.java), model,
            workspace, navigator, interactor, mock(MainActivityContracts.TopBarViewHolder::class.java),
            mock(MainActivityContracts.BottomBarViewHolder::class.java), mock(MainActivityContracts.DrawerLayoutViewHolder::class.java),
            mock(MainActivityContracts.BottomNavigationViewHolder::class.java), factory, history, controller,
            UserPreferences(activity.getPreferences(Context.MODE_PRIVATE)), idle, activity, activity.filesDir, serializer)
    }

    private fun tab(index: Int) {
        root.findViewById<LinearLayout>(R.id.pocketpaint_fx_tabs).getChildAt(index).performClick()
    }

    private fun pixel() = requireNotNull(layers.currentLayer).bitmap.getPixel(100, 200)

    private fun finishToolSwitch() {
        // Robolectric leaves even a zero-duration CountDownTimer running until invokeFinish().
        val timer = ReflectionHelpers.getField<CountDownTimer>(presenter, "downTimer")
        val countdown = shadowOf(timer)
        assertTrue(countdown.hasStarted())
        assertEquals(0L, countdown.millisInFuture)
        countdown.invokeFinish()
        verify(controller).switchTool(ToolType.BRUSH)
    }

    @Test fun switchingToolsKeepsChosenEffectExactlyOnce() {
        tab(1)
        presenter.toolClicked(ToolType.BRUSH)
        finishToolSwitch()
        assertEquals(Color.rgb(76, 76, 76), pixel())
        assertEquals(1, history.getUndoCommandCount())
        history.undo()
        assertEquals(Color.RED, pixel())
    }

    @Test fun openingAndLeavingPanelDoesNotBakeInDefaultVignette() {
        val state = Bundle()
        tool.onSaveInstanceState(state)
        tool.onRestoreInstanceState(state)
        presenter.toolClicked(ToolType.BRUSH)
        finishToolSwitch()
        assertFalse(history.isUndoAvailable)
    }

    @Test fun backCancelsWhileReturnToCatroidOffersToSaveEditedImage() {
        tab(1)
        model.isSaved = true
        model.isOpenedFromCatroid = true
        presenter.backToPocketCodeClicked()
        verify(navigator, never()).finishActivity()
        verify(navigator).showSaveImageInformationDialogWhenStandalone(
            PERMISSION_EXTERNAL_STORAGE_SAVE_CONFIRMED_FINISH, presenter.imageNumber, false)
        presenter.onBackPressed()
        finishToolSwitch()
        assertFalse(history.isUndoAvailable)
    }

    @Test fun asyncPreviewMatchesConfirmedSaveAndPng() {
        tab(1)
        val shown = Bitmap.createBitmap(320, 640, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(shown)
        layers.drawLayersOntoCanvasCorrectOrder(canvas, 0, null, tool)
        assertTrue(frameReady.await(10, TimeUnit.SECONDS))
        layers.drawLayersOntoCanvasCorrectOrder(canvas, 0, null, tool)
        assertEquals(Color.rgb(76, 76, 76), shown.getPixel(100, 200))
        assertEquals(Color.RED, pixel())
        presenter.saveImageConfirmClicked(SAVE_IMAGE_DEFAULT, null)
        verify(interactor).saveImage(presenter, SAVE_IMAGE_DEFAULT, layers, serializer, null, activity)
        val bytes = ByteArrayOutputStream().use {
            assertTrue(requireNotNull(layers.getBitmapOfAllLayers()).compress(Bitmap.CompressFormat.PNG, 100, it))
            it.toByteArray()
        }
        assertTrue(shown.sameAs(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)))
        assertEquals(1, history.getUndoCommandCount())
    }

    @Test fun sharingUsesCommittedPixels() {
        tab(1)
        presenter.shareImageClicked()
        val shared = ArgumentCaptor.forClass(Bitmap::class.java)
        verify(navigator).startShareImageActivity(shared.capture())
        assertEquals(Color.rgb(76, 76, 76), shared.value.getPixel(100, 200))
    }

    @Test fun copyPreservesCoverageAndReopensWithTheSameEffect() {
        tab(2)
        val controls = root.findViewById<LinearLayout>(R.id.pocketpaint_fx_controls)
        val coverage = controls.getChildAt(0) as CheckBox
        assertTrue(coverage.isChecked)
        coverage.performClick()
        presenter.saveCopyConfirmClicked(SAVE_IMAGE_DEFAULT, null)
        verify(interactor).saveCopy(presenter, SAVE_IMAGE_DEFAULT, layers, serializer, null, activity)
        val command = history.lastExecutedCommand as EffectsCommand
        assertEquals(EffectCoverage.DRAWING, command.settings.coverage)
        val output = Output(1024)
        serializer.kryo.writeClassAndObject(output, command)
        val restored = serializer.kryo.readClassAndObject(Input(output.toBytes())) as EffectsCommand
        val result = requireNotNull(layers.getBitmapOfAllLayers())
        history.undo()
        history.addCommand(restored)
        assertTrue(result.sameAs(layers.getBitmapOfAllLayers()))
    }
}
