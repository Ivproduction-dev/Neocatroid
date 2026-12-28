package org.catrobat.catroid.paintroid.ui.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.doOnLayout
import androidx.fragment.app.FragmentActivity
import org.catrobat.catroid.R
import org.catrobat.catroid.paintroid.tools.effects.Effect
import org.catrobat.catroid.paintroid.tools.effects.EffectRenderer
import org.catrobat.catroid.paintroid.tools.effects.EffectSettings
import org.catrobat.catroid.paintroid.tools.effects.EffectsState
import org.catrobat.catroid.paintroid.tools.options.EffectsToolOptionsView
import kotlin.math.roundToInt

class DefaultEffectsToolOptionsView(root: ViewGroup, private val activity: FragmentActivity) : EffectsToolOptionsView {
    private val panel = LayoutInflater.from(root.context).inflate(R.layout.dialog_pocketpaint_effects, root, false)
    private val tabs = panel.findViewById<LinearLayout>(R.id.pocketpaint_fx_tabs)
    private val area = panel.findViewById<CheckBox>(R.id.pocketpaint_fx_area)
    private val combine = panel.findViewById<CheckBox>(R.id.pocketpaint_fx_combine)
    private val scroll = panel.findViewById<ScrollView>(R.id.pocketpaint_fx_scroll)
    private val compare = panel.findViewById<ImageButton>(R.id.pocketpaint_fx_compare)
    private val labels = mapOf(
        Effect.VIGNETTE to R.string.pocketpaint_fx_vignette,
        Effect.MONO to R.string.pocketpaint_fx_mono,
        Effect.NOISE to R.string.pocketpaint_fx_noise,
        Effect.GLITCH to R.string.pocketpaint_fx_glitch
    )
    private val buttons = labels.keys.associateWith { createTab(it) }
    private lateinit var callback: EffectsToolOptionsView.Callback
    private lateinit var controls: EffectControls
    private var lastState: EffectsState? = null
    private var generation = 0

    init {
        val config = panel.resources.configuration
        val height = dp((config.screenHeightDp * 0.46f).roundToInt().coerceIn(184, 336))
        panel.layoutParams.height = height
        root.addView(panel)
        (root.parent as? View)?.doOnLayout { container ->
            panel.layoutParams = panel.layoutParams.apply {
                this.height = if (config.smallestScreenWidthDp >= 600) container.height else minOf(container.height, height)
            }
        }
        area.setOnClickListener { callback.update(callback.state.copy(selectionOnly = area.isChecked), false) }
        combine.setOnClickListener {
            val next = callback.state.copy(combine = combine.isChecked)
            callback.update(if (next.combine) next else next.select(next.selected), false)
        }
        panel.findViewById<View>(R.id.pocketpaint_fx_reset).setOnClickListener {
            val reset = EffectsState(selected = callback.state.selected)
            callback.update(reset.copy(settings = reset.settings.copy(enabled = emptySet())))
            scroll.scrollTo(0, 0)
        }
        setupComparison()
    }

    private fun dp(value: Int) = (panel.resources.displayMetrics.density * value).roundToInt()

    private fun createTab(effect: Effect): TextView {
        val button = TextView(panel.context).apply {
            gravity = Gravity.CENTER
            textSize = 12f
            minWidth = dp(76)
            minHeight = dp(64)
            setPadding(dp(4), dp(6), dp(4), 0)
            compoundDrawablePadding = dp(3)
            setTextColor(context.getColor(R.color.pocketpaint_text_primary))
            isFocusable = true
            val attrs = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
            background = attrs.getDrawable(0)
            attrs.recycle()
            setOnClickListener {
                callback.update(callback.state.select(effect))
                scroll.scrollTo(0, 0)
                requestRectangleOnScreen(Rect(0, 0, width, height))
            }
        }
        tabs.addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return button
    }

    private fun setupComparison() {
        // Accessibility clicks toggle the original; a finger only shows it while pressed.
        compare.setOnClickListener { callback.showOriginal(!callback.comparing) }
        compare.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    callback.showOriginal(true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    callback.showOriginal(false)
                }
            }
            true
        }
    }

    override fun setCallback(callback: EffectsToolOptionsView.Callback) {
        this.callback = callback
        controls = EffectControls(panel.findViewById(R.id.pocketpaint_fx_controls), activity, callback)
    }

    override fun setSource(bitmap: Bitmap) {
        if (generation == bitmap.generationId) return
        generation = bitmap.generationId
        val bounds = Rect(0, 0, 96, 54)
        val thumb = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
        val scale = minOf(bounds.width().toFloat() / bitmap.width, bounds.height().toFloat() / bitmap.height)
        Canvas(thumb).apply {
            drawColor(panel.context.getColor(R.color.pocketpaint_chip_selected_background_color))
            translate((width - bitmap.width * scale) / 2, (height - bitmap.height * scale) / 2)
            scale(scale, scale)
            drawBitmap(bitmap, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        for ((effect, button) in buttons) {
            val filtered = thumb.copy(Bitmap.Config.ARGB_8888, true)
            EffectRenderer(EffectSettings(setOf(effect)), bounds).filter(filtered)
            val image = BitmapDrawable(panel.resources, filtered).apply { setBounds(0, 0, dp(56), dp(32)) }
            button.setCompoundDrawables(null, image, null, button.compoundDrawables[3])
        }
        thumb.recycle()
    }

    override fun refresh(rebuildControls: Boolean) {
        val state = callback.state
        compare.isActivated = callback.comparing
        compare.contentDescription = panel.context.getString(
            if (callback.comparing) R.string.pocketpaint_fx_resume else R.string.pocketpaint_fx_compare
        )
        if (lastState?.selected != state.selected || lastState?.settings?.enabled != state.settings.enabled) {
            for ((effect, button) in buttons) {
                val name = panel.context.getString(labels.getValue(effect))
                val enabled = effect in state.settings.enabled
                button.isSelected = state.selected == effect
                button.text = if (enabled) "✓ $name" else name
                button.contentDescription = if (enabled) panel.context.getString(R.string.pocketpaint_fx_enabled, name) else name
                button.setTypeface(null, if (button.isSelected) Typeface.BOLD else Typeface.NORMAL)
                val color = if (button.isSelected) R.color.pocketpaint_colorAccent else R.color.pocketpaint_main_separator_color
                val underline = ColorDrawable(panel.context.getColor(color)).apply { setBounds(0, 0, dp(56), dp(2)) }
                button.setCompoundDrawables(null, button.compoundDrawables[1], null, underline)
            }
        }
        area.isChecked = state.selectionOnly
        combine.isChecked = state.combine
        lastState = state
        if (rebuildControls) controls.show(state.selected)
    }
}
