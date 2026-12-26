package org.catrobat.catroid.ui.animation

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.core.graphics.ColorUtils
import com.google.android.material.loadingindicator.LoadingIndicator
import org.catrobat.catroid.R

class NeoLoadingIndicator @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {

    private val shape: LoadingIndicator
    private val still: ImageView
    private var preferredColor = Color.WHITE

    init {
        val style = context.obtainStyledAttributes(attrs, R.styleable.NeoLoadingIndicator)
        val size = style.getDimensionPixelSize(R.styleable.NeoLoadingIndicator_indicatorSize,
            (40 * resources.displayMetrics.density).toInt())
        val color = style.getColor(R.styleable.NeoLoadingIndicator_indicatorColor, context.getColor(R.color.solid_white))
        style.recycle()
        shape = LoadingIndicator(ContextThemeWrapper(context, R.style.NeoCatroid_Dialog_ProjectFilesActions)).apply {
            indicatorSize = size
            containerWidth = size
            containerHeight = size
            visibility = INVISIBLE
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        still = ImageView(context).apply {
            setImageResource(R.drawable.ic_editor_wait)
            visibility = INVISIBLE
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        addView(shape, LayoutParams(size, size, Gravity.CENTER))
        addView(still, LayoutParams(size, size, Gravity.CENTER))
        setIndicatorColor(color)
        if (contentDescription == null && importantForAccessibility != IMPORTANT_FOR_ACCESSIBILITY_NO) {
            contentDescription = context.getString(R.string.loading)
        }
    }

    fun setIndicatorColor(color: Int) {
        preferredColor = color
        refreshContrast()
    }

    internal fun refreshContrast() {
        var layer: View? = this
        var backgroundColor: Int? = null
        while (layer != null) {
            val fill = when (val drawable = layer.background) {
                is ColorDrawable -> drawable.color
                is GradientDrawable -> drawable.color?.defaultColor
                else -> null
            }
            if (fill != null && Color.alpha(fill) >= 200) {
                backgroundColor = ColorUtils.setAlphaComponent(fill, 255)
                break
            }
            layer = layer.parent as? View
        }
        val base = backgroundColor
        val color = when {
            base == null || ColorUtils.calculateContrast(preferredColor, base) >= 3 -> preferredColor
            ColorUtils.calculateLuminance(base) > 0.18 -> Color.BLACK
            else -> Color.WHITE
        }
        val tint = ColorUtils.blendARGB(color, context.getColor(R.color.accent), 0.36f)
        val middle = if (base != null && ColorUtils.calculateContrast(tint, base) < 3) color else tint
        shape.setIndicatorColor(color, middle, color)
        still.setColorFilter(color)
    }

    override fun getAccessibilityClassName(): CharSequence = ProgressBar::class.java.name

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        stop()
        if (!isVisible) return
        refreshContrast()
        val motion = EditorMotion.from(context)
        if (motion == EditorMotion.OFF) {
            still.visibility = VISIBLE
        } else {
            shape.alpha = 0f
            shape.scaleX = 0.72f
            shape.scaleY = 0.72f
            shape.visibility = VISIBLE
            shape.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(motion.duration(180)).start()
        }
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    private fun stop() {
        shape.animate().cancel()
        shape.visibility = INVISIBLE
        still.visibility = INVISIBLE
    }
}
