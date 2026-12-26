package org.catrobat.catroid.test.ui

import android.app.Application
import android.graphics.Rect
import android.preference.PreferenceManager
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.fragment.app.FragmentActivity
import com.google.android.material.loadingindicator.LoadingIndicator
import org.catrobat.catroid.R
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scene
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.ui.animation.NeoLoadingIndicator
import org.catrobat.catroid.ui.animation.WaveProgressIndicator
import org.catrobat.catroid.ui.dialogs.CreateSceneDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "ru-w320dp-h640dp")
class EditorMotionViewTest {
    private val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
    private val context = ContextThemeWrapper(activity, R.style.Catroid)
    private val inflater = LayoutInflater.from(context)

    @Test
    fun brickPreviewLeavesPlaybackAndSelectionUntouchedEvenOnFailure() {
        val manager = ProjectManager(context)
        val selected = Scene()
        val playing = Scene()
        val selectedSprite = Sprite.createCloneSprite("selected")
        manager.currentlyEditedScene = selected
        manager.currentlyPlayingScene = playing
        manager.currentSprite = selectedSprite
        val preview = Scene()
        val sprite = Sprite.createCloneSprite("preview")
        try {
            manager.withBrickPreview(Project(), preview, sprite) {
                assertSame(preview, manager.currentlyEditedScene)
                assertSame(sprite, manager.currentSprite)
                assertSame(playing, manager.currentlyPlayingScene)
                throw IllegalStateException("Brick cannot be inflated")
            }
        } catch (_: IllegalStateException) {
            assertSame(playing, manager.currentlyPlayingScene)
            assertSame(selected, manager.currentlyEditedScene)
            assertSame(selectedSprite, manager.currentSprite)
        }
    }

    @Test
    fun disabledIndicatorHasAStaticAlternativeAndPreservesTheProgressRole() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString("editor_motion", "off").commit()
        val indicator = inflater.inflate(R.layout.view_morph_indicator, null) as NeoLoadingIndicator
        activity.setContentView(indicator)
        indicator.onVisibilityAggregated(true)
        assertEquals(ProgressBar::class.java.name, indicator.accessibilityClassName)
        assertFalse(indicator.isClickable)
        assertTrue(indicator.getChildAt(0) is LoadingIndicator)
        assertEquals(View.INVISIBLE, indicator.getChildAt(0).visibility)
        assertTrue(indicator.getChildAt(1) is ImageView)
        assertEquals(View.VISIBLE, indicator.getChildAt(1).visibility)
        indicator.onVisibilityAggregated(false)
        assertEquals(View.INVISIBLE, indicator.getChildAt(1).visibility)
    }

    @Test
    fun importAndBuildUseRealProgressValues() {
        for ((layout, id) in listOf(
            R.layout.dialog_import_progress to R.id.dialog_import_progress_bar,
            R.layout.activity_apk_builder_v3_progress to R.id.v3_build_progress_bar
        )) {
            val bar = inflater.inflate(layout, null).findViewById<WaveProgressIndicator>(id)
            assertFalse(bar.isIndeterminate)
            assertEquals(0, bar.waveSpeed)
            bar.onVisibilityAggregated(true)
            bar.progress = 61
            assertEquals(61, bar.progress)
            bar.onVisibilityAggregated(false)
            assertEquals(0, bar.waveSpeed)
        }
    }

    @Test
    fun pressingActionButtonsKeepsTheirBoundsAndTransform() {
        val root = inflater.inflate(R.layout.list_action_buttons, null)
        activity.setContentView(root)
        root.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 320, 640)
        for (id in listOf(R.id.button_add, R.id.button_play)) {
            val button = root.findViewById<View>(id)
            val bounds = Rect().also { button.getHitRect(it) }
            assertFalse(bounds.isEmpty)
            button.isPressed = true
            assertEquals(bounds, Rect().also { button.getHitRect(it) })
            assertEquals(1f, button.scaleX, 0f)
            assertEquals(1f, button.scaleY, 0f)
            button.isPressed = false
        }
    }

    @Test
    fun sceneActionRunsOnceBeforeTheTransitionEnds() {
        var created = 0
        val dialog = CreateSceneDialog(context, false, { created++ }, { error("Wrong action") })
        dialog.show()
        val regular = requireNotNull(dialog.findViewById<View>(R.id.create_scene_regular))
        regular.performClick()
        regular.performClick()
        assertEquals(1, created)
        dialog.dismiss()
    }
}
