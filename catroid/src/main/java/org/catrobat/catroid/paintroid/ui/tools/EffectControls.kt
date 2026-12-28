package org.catrobat.catroid.paintroid.ui.tools

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.fragment.app.FragmentActivity
import org.catrobat.catroid.R
import org.catrobat.catroid.paintroid.MainActivity
import org.catrobat.catroid.paintroid.colorpicker.ColorHistory
import org.catrobat.catroid.paintroid.colorpicker.ColorPickerDialog
import org.catrobat.catroid.paintroid.colorpicker.OnColorPickedListener
import org.catrobat.catroid.paintroid.tools.effects.Effect
import org.catrobat.catroid.paintroid.tools.effects.EffectCoverage
import org.catrobat.catroid.paintroid.tools.effects.EffectSettings
import org.catrobat.catroid.paintroid.tools.effects.Glitch
import org.catrobat.catroid.paintroid.tools.effects.Noise
import org.catrobat.catroid.paintroid.tools.effects.Tone
import org.catrobat.catroid.paintroid.tools.effects.Vignette
import org.catrobat.catroid.paintroid.tools.options.EffectsToolOptionsView
import kotlin.math.roundToInt
import kotlin.random.Random

internal class EffectControls(
    private val root: LinearLayout,
    private val activity: FragmentActivity,
    private val callback: EffectsToolOptionsView.Callback
) {
    private val settings get() = callback.state.settings
    private val context = root.context
    private val percent = R.string.pocketpaint_fx_percent
    private val pixels = R.string.pocketpaint_fx_pixels
    private val primary = context.getColor(R.color.pocketpaint_text_primary)
    private val secondary = context.getColor(R.color.pocketpaint_text_secondary)

    fun show(effect: Effect) {
        root.removeAllViews()
        if (effect != Effect.MONO) {
            check(R.string.pocketpaint_fx_include_background, settings.coverage == EffectCoverage.CANVAS) { enabled ->
                change(settings.copy(coverage = if (enabled) EffectCoverage.CANVAS else EffectCoverage.DRAWING))
            }
        }
        when (effect) {
            Effect.VIGNETTE -> vignette()
            Effect.MONO -> tone()
            Effect.NOISE -> noise()
            Effect.GLITCH -> glitch()
        }
    }

    private fun change(settings: EffectSettings, rebuild: Boolean = false) {
        callback.update(callback.state.adjust(settings), rebuild)
    }

    private fun vignette() {
        val tint = settings.vignette
        slider(R.string.pocketpaint_fx_amount, tint.amount) { copy(vignette = vignette.copy(amount = it)) }
        slider(R.string.pocketpaint_fx_radius, tint.radius) { copy(vignette = vignette.copy(radius = it)) }
        slider(R.string.pocketpaint_fx_softness, tint.softness) { copy(vignette = vignette.copy(softness = it)) }
        choices(R.array.pocketpaint_fx_shapes, tint.shape.ordinal) {
            change(settings.copy(vignette = settings.vignette.copy(shape = Vignette.Shape.values()[it])))
        }
        val swatch = GradientDrawable().apply {
            setColor(tint.color)
            setStroke(dp(1), secondary)
            setBounds(0, 0, dp(28), dp(24))
        }
        action(R.string.pocketpaint_fx_color) {
            val editor = activity as? MainActivity
            val picker = ColorPickerDialog.newInstance(
                settings.vignette.color, catroidFlag = false, colorHistory = editor?.model?.colorHistory ?: ColorHistory()
            )
            editor?.presenter?.bitmap?.let(picker::setBitmap)
            picker.addOnColorPickedListener(object : OnColorPickedListener {
                override fun colorChanged(color: Int) {
                    swatch.setColor(color)
                    change(settings.copy(vignette = settings.vignette.copy(color = color)))
                }
            })
            picker.show(activity.supportFragmentManager, "vignetteColor")
        }.setCompoundDrawablesRelative(swatch, null, null, null)
        check(R.string.pocketpaint_fx_invert, tint.inverted) {
            change(settings.copy(vignette = settings.vignette.copy(inverted = it)))
        }
        check(R.string.pocketpaint_fx_layer, tint.separateLayer) {
            change(settings.copy(vignette = settings.vignette.copy(separateLayer = it)))
        }
        action(R.string.pocketpaint_fx_center) {
            change(settings.copy(vignette = settings.vignette.copy(centerX = 0.5f, centerY = 0.5f)))
        }
    }

    private fun tone() {
        val current = settings.tone
        choices(R.array.pocketpaint_fx_tones, current.mode.ordinal) {
            change(settings.copy(tone = settings.tone.copy(mode = Tone.Mode.values()[it])), true)
        }
        slider(R.string.pocketpaint_fx_amount, current.amount) { copy(tone = tone.copy(amount = it)) }
        if (current.mode == Tone.Mode.THRESHOLD) {
            slider(R.string.pocketpaint_fx_threshold, current.threshold, 0..255, null) { copy(tone = tone.copy(threshold = it)) }
        }
        slider(R.string.pocketpaint_fx_brightness, current.brightness, -100..100) { copy(tone = tone.copy(brightness = it)) }
        slider(R.string.pocketpaint_fx_contrast, current.contrast, -100..100) { copy(tone = tone.copy(contrast = it)) }
    }

    private fun noise() {
        val current = settings.noise
        choices(R.array.pocketpaint_fx_noises, current.mode.ordinal) {
            change(settings.copy(noise = settings.noise.copy(mode = Noise.Mode.values()[it])))
        }
        slider(R.string.pocketpaint_fx_amount, current.amount) { copy(noise = noise.copy(amount = it)) }
        slider(R.string.pocketpaint_fx_grain_size, current.size, 1..32, pixels) { copy(noise = noise.copy(size = it)) }
        slider(R.string.pocketpaint_fx_density, current.density) { copy(noise = noise.copy(density = it)) }
        action(R.string.pocketpaint_fx_randomize) {
            change(settings.copy(noise = settings.noise.copy(seed = Random.nextInt())))
        }
    }

    private fun glitch() {
        val current = settings.glitch
        val preset = Glitch.presets.indexOfFirst { it.copy(seed = current.seed) == current }
        val presets = choices(R.array.pocketpaint_fx_presets, preset) {
            change(settings.copy(glitch = Glitch.presets[it].copy(seed = settings.glitch.seed)), true)
        }
        fun edit(label: Int, value: Int, range: IntRange, format: Int?, adjust: Glitch.(Int) -> Glitch) {
            slider(label, value, range, format) {
                presets.clearCheck()
                copy(glitch = glitch.adjust(it))
            }
        }
        edit(R.string.pocketpaint_fx_rgb, current.rgbShift, 0..100, pixels) { copy(rgbShift = it) }
        edit(R.string.pocketpaint_fx_bands, current.bands, 0..100, null) { copy(bands = it) }
        edit(R.string.pocketpaint_fx_thickness, current.thickness, 1..100, pixels) { copy(thickness = it) }
        edit(R.string.pocketpaint_fx_offset, current.offset, 0..100, pixels) { copy(offset = it) }
        edit(R.string.pocketpaint_fx_static, current.interference, 0..100, percent) { copy(interference = it) }
        edit(R.string.pocketpaint_fx_scanlines, current.scanlines, 0..100, percent) { copy(scanlines = it) }
        action(R.string.pocketpaint_fx_randomize) {
            change(settings.copy(glitch = settings.glitch.copy(seed = Random.nextInt())))
        }
    }

    private fun dp(value: Int) = (context.resources.displayMetrics.density * value).roundToInt()

    private fun choices(labels: Int, selected: Int, choose: (Int) -> Unit): RadioGroup {
        val strip = HorizontalScrollView(context)
        val group = RadioGroup(context).apply { orientation = RadioGroup.HORIZONTAL }
        context.resources.getStringArray(labels).forEachIndexed { index, label ->
            val choice = RadioButton(context).apply {
                id = View.generateViewId()
                text = label
                setTextColor(primary)
                minHeight = dp(48)
                setPadding(0, 0, dp(12), 0)
                setOnClickListener { choose(index) }
            }
            group.addView(choice)
            if (index == selected) {
                group.check(choice.id)
                strip.post { strip.scrollTo((choice.left + choice.right - strip.width) / 2, 0) }
            }
        }
        strip.addView(group)
        root.addView(strip)
        return group
    }

    private fun slider(
        label: Int,
        value: Int,
        range: IntRange = 0..100,
        format: Int? = percent,
        adjust: EffectSettings.(Int) -> EffectSettings
    ) {
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val caption = TextView(context).apply {
            setText(label)
            textSize = 14f
            setTextColor(primary)
        }
        val amount = TextView(context).apply {
            textSize = 14f
            minWidth = dp(44)
            gravity = Gravity.END
            setTextColor(secondary)
        }
        val seek = SeekBar(context).apply {
            id = View.generateViewId()
            max = range.last - range.first
            progress = value - range.first
            minimumHeight = dp(48)
        }
        caption.labelFor = seek.id
        fun display(number: Int) {
            amount.text = if (format == null) number.toString() else context.getString(format, number)
            ViewCompat.setStateDescription(seek, amount.text)
        }
        display(value)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val number = progress + range.first
                display(number)
                change(settings.adjust(number))
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = callback.setAdjusting(true)
            override fun onStopTrackingTouch(seekBar: SeekBar) = callback.setAdjusting(false)
        })
        row.addView(caption, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f))
        row.addView(seek, LinearLayout.LayoutParams(0, dp(48), 1.2f))
        row.addView(amount)
        root.addView(row)
    }

    private fun check(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
        root.addView(CheckBox(context).apply {
            setText(label)
            setTextColor(primary)
            minHeight = dp(48)
            isChecked = checked
            setOnClickListener { onChange(isChecked) }
        })
    }

    private fun action(label: Int, onClick: () -> Unit) = Button(context).apply {
        setText(label)
        isAllCaps = false
        minHeight = dp(48)
        setTextColor(primary)
        setOnClickListener { onClick() }
        root.addView(this)
    }
}
