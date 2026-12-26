package org.catrobat.catroid.ui.animation

import android.animation.ValueAnimator
import android.content.Context
import android.preference.PreferenceManager
import android.os.SystemClock
import android.view.View
import android.view.animation.AlphaAnimation

enum class EditorMotion(private val speedFactor: Float, val feedbackMs: Long, val splashMs: Long) {
    OFF(0f, 0, 0),
    QUICK(0.6f, 0, 350),
    EXPRESSIVE(1f, 420, 1100),
    FULL(1.3f, 850, 2200);

    fun duration(ms: Long): Long = (ms * speedFactor).toLong()

    fun revealRow(row: View) {
        if (this == OFF) return
        val fade = AlphaAnimation(0.35f, 1f)
        fade.duration = duration(240)
        row.startAnimation(fade)
    }

    fun remaining(started: Long, minimum: Long = feedbackMs, now: Long = SystemClock.uptimeMillis()): Long =
        (minimum - (now - started)).coerceAtLeast(0L)

    companion object {
        @JvmStatic
        fun from(context: Context): EditorMotion {
            if (!ValueAnimator.areAnimatorsEnabled()) return OFF
            return when (PreferenceManager.getDefaultSharedPreferences(context)
                .getString("editor_motion", null)) {
                "off" -> OFF
                "quick" -> QUICK
                "full" -> FULL
                else -> EXPRESSIVE
            }
        }
    }
}
