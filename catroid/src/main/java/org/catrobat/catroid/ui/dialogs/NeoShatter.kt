package org.catrobat.catroid.ui.dialogs

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.widget.FrameLayout
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.animation.EditorMotion
import kotlin.math.roundToInt
import kotlin.random.Random

object NeoShatter {

    fun spawn(parent: FrameLayout, source: View, count: Int = 18) {
        val motion = EditorMotion.from(source.context)
        if (motion.feedbackMs == 0L) return
        val accent = source.context.getColor(R.color.accent)
        val neutral = source.context.getColor(R.color.view_holder_item_details)
        val sourceLocation = IntArray(2)
        val parentLocation = IntArray(2)
        source.getLocationOnScreen(sourceLocation)
        parent.getLocationOnScreen(parentLocation)
        val left = sourceLocation[0] - parentLocation[0]
        val top = sourceLocation[1] - parentLocation[1]
        val width = source.width
        val height = source.height
        if (width <= 0 || height <= 0) return
        val density = parent.resources.displayMetrics.density
        fun dp(value: Float): Int = (value * density).roundToInt()
        repeat(if (motion == EditorMotion.FULL) count else count / 2) {
            val size = dp(4f + Random.nextFloat() * 6f)
            val particle = View(parent.context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = size * if (Random.nextBoolean()) 0.5f else 0.22f
                    setColor(if (Random.nextBoolean()) accent else neutral)
                }
            }
            val params = FrameLayout.LayoutParams(size, size).apply {
                leftMargin = (left + Random.nextFloat() * width).toInt()
                topMargin = (top + Random.nextFloat() * height).toInt()
            }
            parent.addView(particle, params)
            val dx = (Random.nextFloat() - 0.5f) * dp(140f)
            val dy = dp(90f + Random.nextFloat() * 180f).toFloat()
            particle.animate()
                .translationX(dx)
                .translationY(dy)
                .rotation(Random.nextFloat() * 360f)
                .alpha(0f)
                .setDuration(motion.duration(340L + Random.nextInt(240)))
                .setInterpolator(AccelerateInterpolator())
                .withEndAction { parent.removeView(particle) }
                .start()
        }
    }
}
