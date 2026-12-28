package org.catrobat.catroid.paintroid.command.serialization

import android.graphics.Rect
import com.esotericsoftware.kryo.Kryo
import com.esotericsoftware.kryo.io.Input
import com.esotericsoftware.kryo.io.Output
import org.catrobat.catroid.paintroid.command.implementation.EffectsCommand
import org.catrobat.catroid.paintroid.tools.effects.Effect
import org.catrobat.catroid.paintroid.tools.effects.EffectCoverage
import org.catrobat.catroid.paintroid.tools.effects.EffectSettings
import org.catrobat.catroid.paintroid.tools.effects.Glitch
import org.catrobat.catroid.paintroid.tools.effects.Noise
import org.catrobat.catroid.paintroid.tools.effects.Tone
import org.catrobat.catroid.paintroid.tools.effects.Vignette

class EffectsCommandSerializer(version: Int) : VersionSerializer<EffectsCommand>(version) {
    private companion object {
        // A legacy command starts this field with a nonnegative effect count.
        const val WITH_COVERAGE = -1
    }

    override fun write(kryo: Kryo, output: Output, command: EffectsCommand) {
        val settings = command.settings
        with(output) {
            writeBoolean(command.selection != null)
            command.selection?.let {
                writeInt(it.left)
                writeInt(it.top)
                writeInt(it.right)
                writeInt(it.bottom)
            }
            if (settings.coverage != EffectCoverage.LEGACY) {
                writeInt(WITH_COVERAGE)
                writeString(settings.coverage.name)
            }
            writeInt(settings.enabled.size)
            settings.enabled.forEach { writeString(it.name) }
            with(settings.vignette) {
                writeInt(amount)
                writeInt(radius)
                writeInt(softness)
                writeInt(color)
                writeString(shape.name)
                writeFloat(centerX)
                writeFloat(centerY)
                writeBoolean(inverted)
                writeBoolean(separateLayer)
            }
            with(settings.tone) {
                writeString(mode.name)
                writeInt(amount)
                writeInt(brightness)
                writeInt(contrast)
                writeInt(threshold)
            }
            with(settings.noise) {
                writeString(mode.name)
                writeInt(amount)
                writeInt(size)
                writeInt(density)
                writeInt(seed)
            }
            with(settings.glitch) {
                writeInt(rgbShift)
                writeInt(bands)
                writeInt(thickness)
                writeInt(offset)
                writeInt(interference)
                writeInt(scanlines)
                writeInt(seed)
            }
        }
    }

    override fun read(kryo: Kryo, input: Input, type: Class<out EffectsCommand>): EffectsCommand =
        handleVersions(this, kryo, input, type)

    override fun readCurrentVersion(kryo: Kryo, input: Input, type: Class<out EffectsCommand>): EffectsCommand =
        with(input) {
            val selection = if (readBoolean()) Rect(readInt(), readInt(), readInt(), readInt()) else null
            val header = readInt()
            val coverage = if (header == WITH_COVERAGE) EffectCoverage.valueOf(readString()) else EffectCoverage.LEGACY
            val count = if (header == WITH_COVERAGE) readInt() else header
            require(count in 0..Effect.values().size)
            val enabled = List(count) { Effect.valueOf(readString()) }.toSet()
            val vignette = Vignette(
                percent(), percent(), percent(), readInt(), Vignette.Shape.valueOf(readString()),
                readFloat().coerceIn(0f, 1f), readFloat().coerceIn(0f, 1f), readBoolean(), readBoolean()
            )
            val tone = Tone(
                Tone.Mode.valueOf(readString()), percent(), readInt().coerceIn(-100, 100),
                readInt().coerceIn(-100, 100), readInt().coerceIn(0, 255)
            )
            val noise = Noise(Noise.Mode.valueOf(readString()), percent(), readInt().coerceIn(1, 32), percent(), readInt())
            val glitch = Glitch(percent(), percent(), readInt().coerceIn(1, 100), percent(), percent(), percent(), readInt())
            EffectsCommand(EffectSettings(enabled, vignette, tone, noise, glitch, coverage), selection)
        }

    private fun Input.percent() = readInt().coerceIn(0, 100)
}
