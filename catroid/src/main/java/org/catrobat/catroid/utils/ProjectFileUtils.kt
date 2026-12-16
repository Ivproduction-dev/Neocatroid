package org.catrobat.catroid.utils

import org.catrobat.catroid.io.StorageOperations
import java.io.File
import java.io.IOException

object ProjectFileUtils {

    fun duplicate(source: File): Boolean {
        val parent = source.parentFile ?: return false
        return copyInto(source, parent)
    }

    fun copyInto(source: File, destinationDir: File): Boolean {
        val target = File(destinationDir, uniqueName(source.name, destinationDir))
        return try {
            if (source.isDirectory) {
                StorageOperations.copyDir(source, target)
            } else {
                StorageOperations.copyFile(source, target)
            }
            true
        } catch (e: IOException) {
            false
        }
    }

    private fun uniqueName(name: String, dir: File): String {
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (true) {
            val candidate = "$base ($index)$extension"
            if (!File(dir, candidate).exists()) return candidate
            index++
        }
    }
}
