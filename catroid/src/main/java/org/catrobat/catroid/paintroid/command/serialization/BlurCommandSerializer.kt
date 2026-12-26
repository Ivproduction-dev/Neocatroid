package org.catrobat.catroid.paintroid.command.serialization

import com.esotericsoftware.kryo.Kryo
import com.esotericsoftware.kryo.io.Input
import com.esotericsoftware.kryo.io.Output
import org.catrobat.catroid.paintroid.command.implementation.BlurCommand
import org.catrobat.catroid.paintroid.tools.drawable.DrawableShape

class BlurCommandSerializer(version: Int) : VersionSerializer<BlurCommand>(version) {
    override fun write(kryo: Kryo, output: Output, command: BlurCommand) {
        with(output) {
            writeString(command.shape.name)
            writeFloat(command.x)
            writeFloat(command.y)
            writeFloat(command.width)
            writeFloat(command.height)
            writeFloat(command.rotation)
            writeInt(command.radius)
        }
    }

    override fun read(kryo: Kryo, input: Input, type: Class<out BlurCommand>): BlurCommand =
        handleVersions(this, kryo, input, type)

    override fun readCurrentVersion(kryo: Kryo, input: Input, type: Class<out BlurCommand>): BlurCommand =
        with(input) {
            BlurCommand(
                DrawableShape.valueOf(readString()), readFloat(), readFloat(),
                readFloat(), readFloat(), readFloat(), readInt()
            )
        }
}
