package org.catrobat.catroid.utils

import org.catrobat.catroid.common.FlavoredConstants
import org.catrobat.catroid.io.StorageOperations
import org.json.JSONObject
import java.io.File
import java.util.UUID

object ProjectFilesBackpack {

    private val itemsDir = File(
        File(FlavoredConstants.DEFAULT_ROOT_DIRECTORY, "project_files_backpack"),
        "items"
    )

    data class Item(
        val id: String,
        val name: String,
        val isDirectory: Boolean,
        val directory: File
    )

    fun items(): List<Item> {
        itemsDir.mkdirs()
        return itemsDir.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { readItem(it) }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
    }

    fun isEmpty(): Boolean = items().isEmpty()

    fun pack(source: File): Boolean {
        if (!source.exists()) return false
        itemsDir.mkdirs()
        val itemDir = File(itemsDir, UUID.randomUUID().toString())
        val target = File(itemDir, source.name)
        return try {
            itemDir.mkdirs()
            if (source.isDirectory) {
                StorageOperations.copyDir(source, target)
            } else {
                StorageOperations.copyFile(source, target)
            }
            val meta = JSONObject().apply {
                put("name", source.name)
                put("isDirectory", source.isDirectory)
            }
            metaFile(itemDir.name).writeText(meta.toString())
            true
        } catch (e: Exception) {
            itemDir.deleteRecursively()
            metaFile(itemDir.name).delete()
            false
        }
    }

    fun unpack(item: Item, destinationDir: File): Boolean {
        val source = File(item.directory, item.name)
        return ProjectFileUtils.copyInto(source, destinationDir)
    }

    fun delete(item: Item): Boolean {
        val directoryDeleted = item.directory.deleteRecursively()
        metaFile(item.id).delete()
        return directoryDeleted
    }

    private fun readItem(directory: File): Item? {
        val metaFile = metaFile(directory.name)
        if (!metaFile.exists()) return null
        return try {
            val meta = JSONObject(metaFile.readText())
            Item(
                id = directory.name,
                name = meta.getString("name"),
                isDirectory = meta.getBoolean("isDirectory"),
                directory = directory
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun metaFile(id: String): File = File(itemsDir, "$id.json")
}
