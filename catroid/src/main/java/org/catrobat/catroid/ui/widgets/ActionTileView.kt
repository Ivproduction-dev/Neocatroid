package org.catrobat.catroid.ui.widgets

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import org.catrobat.catroid.R

class ActionTileView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val highlightDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = resources.getDimension(R.dimen.project_files_actions_tile_corner)
        setColor(ContextCompat.getColor(context, R.color.surface_card_pressed))
        alpha = 0
    }
    private var highlightAnimator: ValueAnimator? = null

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = true
        background = highlightDrawable
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> animateHighlight(1f, 90L)
            MotionEvent.ACTION_UP -> {
                val inside = event.x >= 0f && event.y >= 0f && event.x <= width && event.y <= height
                animateHighlight(0f, 160L)
                if (inside) performClick()
            }
            MotionEvent.ACTION_CANCEL -> animateHighlight(0f, 160L)
        }
        return true
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER -> animateHighlight(1f, 120L)
            MotionEvent.ACTION_HOVER_EXIT -> animateHighlight(0f, 180L)
        }
        return super.onHoverEvent(event)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    private fun animateHighlight(targetAlpha: Float, duration: Long) {
        val startAlpha = highlightDrawable.alpha / 255f
        if (startAlpha == targetAlpha) return
        highlightAnimator?.cancel()
        highlightAnimator = ValueAnimator.ofFloat(startAlpha, targetAlpha).apply {
            this.duration = duration
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                highlightDrawable.alpha = ((animator.animatedValue as Float) * 255f).toInt()
            }
            start()
        }
    }
}
