package org.catrobat.catroid.ui.animation

import android.content.Context
import android.util.AttributeSet
import com.google.android.material.progressindicator.LinearProgressIndicator
import org.catrobat.catroid.R
import kotlin.math.roundToInt

class WaveProgressIndicator @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearProgressIndicator(context, attrs) {

    init {
        val motion = EditorMotion.from(context)
        // Keep the original 16dp progress slot (10dp in the APK builder) even with motion off.
        val height = if (id == R.id.v3_build_progress_bar) dp(10) else dp(16)
        val amplitude = if (motion == EditorMotion.OFF) 0 else minOf(dp(3), (height - dp(4)) / 2)
        val inset = height - dp(4) - 2 * amplitude
        setPadding(0, inset / 2, 0, inset - inset / 2)
        setTrackThickness(dp(4))
        setTrackCornerRadius(dp(2))
        setWaveAmplitude(amplitude)
        setWavelength(dp(32))
        setWaveSpeed(0)
        setIndicatorColor(context.getColor(R.color.accent))
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        val animate = isVisible && waveAmplitude > 0 && EditorMotion.from(context) != EditorMotion.OFF
        setWaveSpeed(if (animate) dp(42) else 0)
    }

    override fun onDetachedFromWindow() {
        setWaveSpeed(0)
        super.onDetachedFromWindow()
    }

    private fun dp(size: Int) = (size * resources.displayMetrics.density).roundToInt()
}
