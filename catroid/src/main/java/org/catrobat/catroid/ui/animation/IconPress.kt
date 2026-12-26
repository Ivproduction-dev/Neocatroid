package org.catrobat.catroid.ui.animation

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.appcompat.widget.AppCompatImageButton
import androidx.appcompat.widget.AppCompatImageView
import com.google.android.material.floatingactionbutton.FloatingActionButton

// Only transform the drawing. The view's hit rectangle and gesture handling stay unchanged.
private class IconPress(private val view: View) {
    private var pressed = false
    private var scale = 1f
    private var animator: ValueAnimator? = null

    fun update() {
        val down = view.isEnabled && view.isPressed
        if (pressed == down) return
        pressed = down
        animator?.cancel()
        val motion = EditorMotion.from(view.context)
        if (motion == EditorMotion.OFF) {
            scale = 1f
            view.invalidate()
            return
        }
        val target = if (!down) 1f else if (motion == EditorMotion.FULL) 0.8f else 0.88f
        animator = ValueAnimator.ofFloat(scale, target).apply {
            duration = motion.duration(if (down) 90L else 210L)
            interpolator = if (down) DecelerateInterpolator() else OvershootInterpolator(1.6f)
            addUpdateListener {
                scale = it.animatedValue as Float
                view.invalidate()
            }
            start()
        }
    }

    fun reset() {
        animator?.cancel()
        animator = null
        scale = 1f
        pressed = false
    }

    inline fun draw(canvas: Canvas, drawIcon: () -> Unit) {
        if (scale == 1f) return drawIcon()
        val save = canvas.save()
        canvas.scale(scale, scale, view.width / 2f, view.height / 2f)
        drawIcon()
        canvas.restoreToCount(save)
    }
}

class PressImage(context: Context, attrs: AttributeSet) : AppCompatImageView(context, attrs) {
    private val press = IconPress(this)

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (isAttachedToWindow) press.update()
    }

    override fun onDraw(canvas: Canvas) = press.draw(canvas) { super.onDraw(canvas) }

    override fun onDetachedFromWindow() {
        press.reset()
        super.onDetachedFromWindow()
    }
}

class PressMenuButton(context: Context, attrs: AttributeSet) : AppCompatImageButton(context, attrs) {
    private val press = IconPress(this)

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (isAttachedToWindow) press.update()
    }

    // Several rows use the menu icon as the button background.
    override fun draw(canvas: Canvas) = press.draw(canvas) { super.draw(canvas) }

    override fun onDetachedFromWindow() {
        press.reset()
        super.onDetachedFromWindow()
    }
}

class PressFab(context: Context, attrs: AttributeSet) : FloatingActionButton(context, attrs) {
    private val press = IconPress(this)

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (isAttachedToWindow) press.update()
    }

    override fun onDraw(canvas: Canvas) = press.draw(canvas) { super.onDraw(canvas) }

    override fun onDetachedFromWindow() {
        press.reset()
        super.onDetachedFromWindow()
    }
}
