package org.catrobat.catroid.paintroid.tools.effects

import android.graphics.Color
import java.io.Serializable

enum class Effect { VIGNETTE, MONO, NOISE, GLITCH }

// Older commands generated pixels only when the entire layer was empty.
enum class EffectCoverage { LEGACY, DRAWING, CANVAS }

data class Vignette(
    val amount: Int = 70,
    val radius: Int = 55,
    val softness: Int = 65,
    val color: Int = Color.BLACK,
    val shape: Shape = Shape.OVAL,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val inverted: Boolean = false,
    val separateLayer: Boolean = false
) : Serializable {
    enum class Shape { OVAL, CIRCLE, RECTANGLE }
}

data class Tone(
    val mode: Mode = Mode.GRAYSCALE,
    val amount: Int = 100,
    val brightness: Int = 0,
    val contrast: Int = 0,
    val threshold: Int = 128
) : Serializable {
    enum class Mode { GRAYSCALE, THRESHOLD, SEPIA }
}

data class Noise(
    val mode: Mode = Mode.FILM,
    val amount: Int = 35,
    val size: Int = 2,
    val density: Int = 85,
    val seed: Int = 1
) : Serializable {
    enum class Mode { FILM, MONO, COLOR }
}

data class Glitch(
    val rgbShift: Int = 3,
    val bands: Int = 12,
    val thickness: Int = 5,
    val offset: Int = 15,
    val interference: Int = 12,
    val scanlines: Int = 20,
    val seed: Int = 2
) : Serializable {
    companion object {
        val presets = listOf(
            Glitch(),
            Glitch(rgbShift = 1, bands = 35, thickness = 3, offset = 26, interference = 55, scanlines = 45),
            Glitch(rgbShift = 5, bands = 8, thickness = 18, offset = 60, interference = 0, scanlines = 0),
            Glitch(rgbShift = 16, bands = 16, thickness = 6, offset = 18, interference = 6, scanlines = 12)
        )
    }
}

data class EffectSettings(
    val enabled: Set<Effect> = setOf(Effect.VIGNETTE),
    val vignette: Vignette = Vignette(),
    val tone: Tone = Tone(),
    val noise: Noise = Noise(),
    val glitch: Glitch = Glitch(),
    val coverage: EffectCoverage = EffectCoverage.LEGACY
) : Serializable {
    val addsLayer: Boolean
        get() = Effect.VIGNETTE in enabled && vignette.separateLayer && vignette.amount > 0 && Color.alpha(vignette.color) > 0

    val editsLayer: Boolean
        get() = enabled.any {
            when (it) {
                Effect.VIGNETTE -> !vignette.separateLayer && vignette.amount > 0 && Color.alpha(vignette.color) > 0
                Effect.MONO -> tone.amount > 0
                Effect.NOISE -> noise.amount > 0 && noise.density > 0
                Effect.GLITCH -> glitch.rgbShift > 0 || glitch.bands * glitch.offset > 0 ||
                    glitch.interference > 0 || glitch.scanlines > 0
            }
        }
}

data class EffectsState(
    val selected: Effect = Effect.VIGNETTE,
    val combine: Boolean = false,
    val selectionOnly: Boolean = false,
    val settings: EffectSettings = EffectSettings(coverage = EffectCoverage.CANVAS)
) : Serializable {
    fun select(effect: Effect): EffectsState {
        val enabled = when {
            !combine -> setOf(effect)
            effect == selected && effect in settings.enabled -> settings.enabled - effect
            else -> settings.enabled + effect
        }
        return copy(selected = effect, settings = settings.copy(enabled = enabled))
    }

    fun adjust(next: EffectSettings) = copy(settings = next.copy(enabled = next.enabled + selected))
}
