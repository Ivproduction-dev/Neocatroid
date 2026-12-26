package org.catrobat.catroid.test.paintroid

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import androidx.fragment.app.FragmentActivity
import org.catrobat.catroid.R
import org.catrobat.catroid.paintroid.tools.effects.Effect
import org.catrobat.catroid.paintroid.tools.effects.EffectsState
import org.catrobat.catroid.paintroid.tools.options.EffectsToolOptionsView
import org.catrobat.catroid.paintroid.ui.tools.DefaultEffectsToolOptionsView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "ru-w320dp-h640dp")
class EffectsPanelTest {
    @Test
    fun switchingCombiningComparingAndResettingFromThePanel() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        val root = LinearLayout(ContextThemeWrapper(activity, R.style.PocketPaintTheme))
        val panel = DefaultEffectsToolOptionsView(root, activity)
        val controls = object : EffectsToolOptionsView.Callback {
            override var state = EffectsState()
            override var comparing = false

            override fun update(next: EffectsState, rebuildControls: Boolean) {
                state = next
                panel.refresh(rebuildControls)
            }

            override fun showOriginal(show: Boolean) {
                comparing = show
                panel.refresh(false)
            }
            override fun setAdjusting(adjusting: Boolean) = Unit
        }
        panel.setCallback(controls)
        panel.setSource(Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) })
        panel.refresh(true)

        val tabs = root.findViewById<LinearLayout>(R.id.pocketpaint_fx_tabs)
        assertEquals(4, tabs.childCount)
        tabs.getChildAt(1).performClick()
        assertEquals(setOf(Effect.MONO), controls.state.settings.enabled)
        root.findViewById<View>(R.id.pocketpaint_fx_combine).performClick()
        tabs.getChildAt(2).performClick()
        tabs.getChildAt(3).performClick()
        assertEquals(setOf(Effect.MONO, Effect.NOISE, Effect.GLITCH), controls.state.settings.enabled)
        tabs.getChildAt(3).performClick()
        assertEquals(setOf(Effect.MONO, Effect.NOISE), controls.state.settings.enabled)
        root.findViewById<View>(R.id.pocketpaint_fx_area).performClick()
        assertTrue(controls.state.selectionOnly)

        val compare = root.findViewById<View>(R.id.pocketpaint_fx_compare)
        fun touch(action: Int) {
            val event = MotionEvent.obtain(1L, 1L, action, 5f, 5f, 0)
            compare.dispatchTouchEvent(event)
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN)
        assertTrue(controls.comparing)
        touch(MotionEvent.ACTION_CANCEL)
        assertFalse(controls.comparing)
        root.findViewById<View>(R.id.pocketpaint_fx_reset).performClick()
        assertTrue(controls.state.settings.enabled.isEmpty())
        assertFalse(controls.state.selectionOnly)
    }
}
