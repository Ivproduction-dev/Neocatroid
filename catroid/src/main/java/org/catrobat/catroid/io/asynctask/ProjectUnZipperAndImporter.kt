/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.io.asynctask

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.catrobat.catroid.common.Constants
import org.catrobat.catroid.common.Constants.CACHE_DIRECTORY
import org.catrobat.catroid.common.FlavoredConstants
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.backwardcompatibility.ProjectMetaDataParser
import org.catrobat.catroid.io.StorageOperations
import org.catrobat.catroid.io.XstreamSerializer
import org.catrobat.catroid.io.AuthorSignature
import org.catrobat.catroid.io.ZipArchiver
import org.catrobat.catroid.io.ProjectCrypto
import org.catrobat.catroid.apkbuild.ProtectedProjectPayload
import org.catrobat.catroid.ui.recyclerview.util.UniqueNameProvider
import org.catrobat.catroid.utils.FileMetaDataExtractor
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.atomic.AtomicReference

private val TAG = ProjectUnZipperAndImporter::class.java.simpleName

private const val IMPORT_SPACE_MARGIN = 1.25
private const val IMPORT_SPACE_OVERHEAD = 1024L * 1024L

sealed class ImportResult {
    object Success : ImportResult()
    object Failure : ImportResult()
    object WrongPassword : ImportResult()
    object LockedProject : ImportResult()
    data class BakedProject(val projectDir: File) : ImportResult()
    data class UnsupportedVersion(val version: Double, val projectDir: File?) : ImportResult()
}

// Only the temporary copy can be discarded. Installing it in the project list is irreversible.
internal class ImportCancellation {
    private enum class State { PREPARING, CANCELLED, INSTALLING }
    private val state = AtomicReference(State.PREPARING)

    val cancelled get() = state.get() == State.CANCELLED
    fun checkCancelled() {
        if (cancelled) throw InterruptedIOException("Import cancelled")
    }

    fun request() = state.compareAndSet(State.PREPARING, State.CANCELLED)
    fun beginInstall() = state.compareAndSet(State.PREPARING, State.INSTALLING) || state.get() == State.INSTALLING
}

class ProjectUnZipperAndImporter @JvmOverloads constructor(
    val onImportFinished: (ImportResult) -> Unit = {},
    val scope: CoroutineScope = CoroutineScope(
        Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Uncaught exception in import coroutine", throwable)
        }
    ),
    var password: String? = null,
    val onProgress: ((percent: Int, detail: String) -> Unit)? = null,
    val contentResolver: ContentResolver? = null,
    val importContext: Context? = null
) {



    internal val cancellation = ImportCancellation()

    fun reportProgress(percent: Int, detail: String) {
        onProgress?.invoke(percent, detail)
    }
    fun continueImport(projectDir: File) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val dest = importStandardProject(projectDir)
                // importStandardProject мог переименовать папку, а не скопировать
                if (projectDir.exists()) StorageOperations.deleteDir(projectDir)
                if (dest != null) ImportResult.Success else ImportResult.Failure
            }
            withContext(Dispatchers.Main) {
                onImportFinished(result)
            }
        }
    }

    fun cancelImport(projectDir: File) {
        scope.launch {
            withContext(Dispatchers.IO) {
                if (projectDir.exists()) StorageOperations.deleteDir(projectDir)
            }
        }
    }

    fun unZipAndImportAsync(files: Array<File>) {
        scope.launch {

            val file = files.firstOrNull()
            val result = if (file != null) {
                unzipAndImportProject(file)
            } else {
                ImportResult.Failure
            }

            withContext(Dispatchers.Main) {
                onImportFinished(result)
            }
        }
    }

    fun unZipAndImportFromUris(uris: List<Uri>) {
        scope.launch(Dispatchers.IO) {
            val result = try {
                importFirstArchive(uris)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!cancellation.cancelled) Log.e(TAG, "Cannot import project", e)
                ImportResult.Failure
            }
            withContext(Dispatchers.Main) { onImportFinished(result) }
        }
    }

    private fun importFirstArchive(uris: List<Uri>): ImportResult {
        val resolver = contentResolver ?: return ImportResult.Failure
        for (uri in uris) {
            cancellation.checkCancelled()
            val fileName = StorageOperations.resolveFileName(resolver, uri)
            if (!isValidImportExtension(fileName)) continue
            reportProgress(0, "import_step_prepare")
            val archive = File.createTempFile("import-", ".${File(fileName).extension}", CACHE_DIRECTORY)
            try {
                val input = resolver.openInputStream(uri) ?: throw IOException("Cannot read project archive")
                input.use { source ->
                    archive.outputStream().use { dest ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            cancellation.checkCancelled()
                            val count = source.read(buffer)
                            if (count < 0) break
                            dest.write(buffer, 0, count)
                        }
                    }
                }
                cancellation.checkCancelled()
                reportProgress(14, "import_step_prepare")
                return unzipAndImportProject(archive)
            } finally {
                archive.delete()
            }
        }
        return ImportResult.Failure
    }

    companion object {
        private fun isValidImportExtension(fileName: String): Boolean {
            return fileName.endsWith(Constants.CATROBAT_EXTENSION, ignoreCase = true) ||
                fileName.endsWith(Constants.NEW_CATROBAT_EXTENSION, ignoreCase = true) ||
                fileName.endsWith(Constants.OLD_CATROBAT_EXTENSION, ignoreCase = true) ||
                fileName.endsWith(Constants.ZIP_EXTENSION, ignoreCase = true) ||
                fileName.endsWith(Constants.NPC_EXTENSION, ignoreCase = true) ||
                fileName.endsWith(".ncp", ignoreCase = true) ||
                fileName.endsWith(".enc", ignoreCase = true)
        }
    }
}

private fun ProjectUnZipperAndImporter.unzipAndImportProject(projectZipFile: File): ImportResult {
    val tempDirName = StorageOperations.getSanitizedFileName(projectZipFile.name) + "_temp_import"
    val cachedProjectDir = File(CACHE_DIRECTORY, tempDirName)
    var keepDirectory = false
    var decrypted: File? = null
    return try {
        if (cachedProjectDir.isDirectory) { StorageOperations.deleteDir(cachedProjectDir) }
        val requiredCacheSpace = estimateRequiredCacheSpace(projectZipFile)
        val requiredDestSpace = estimateRequiredDestSpace(projectZipFile)
        val cacheUsable = CACHE_DIRECTORY.usableSpace
        val destUsable = FlavoredConstants.DEFAULT_ROOT_DIRECTORY.usableSpace
        if (cacheUsable > 0 && requiredCacheSpace > cacheUsable) {
            Log.e(TAG, "Not enough disk space in cache: need ${requiredCacheSpace / 1024 / 1024}MB, have ${cacheUsable / 1024 / 1024}MB")
            return@unzipAndImportProject ImportResult.Failure
        }
        if (destUsable > 0 && requiredDestSpace > destUsable) {
            Log.e(TAG, "Not enough disk space in projects directory: need ${requiredDestSpace / 1024 / 1024}MB, have ${destUsable / 1024 / 1024}MB")
            return@unzipAndImportProject ImportResult.Failure
        }
        cachedProjectDir.mkdirs()

        var fileToUnzip = projectZipFile
        if (ProjectCrypto.isLocked(projectZipFile)) {
            Log.e(TAG, "Refusing to import a locked (baked) payload")
            return@unzipAndImportProject ImportResult.LockedProject
        }
        if (ProjectCrypto.isPasswordContainer(projectZipFile)) {
            reportProgress(5, "import_step_decrypt")
            val decryptedFile = File(CACHE_DIRECTORY, tempDirName + "_protected_decrypted.zip")
            decrypted = decryptedFile
            if (!ProjectCrypto.decryptPasswordContainer(projectZipFile, decryptedFile)) {
                Log.e(TAG, "Failed to decrypt protected project container")
                return@unzipAndImportProject ImportResult.Failure
            }
            fileToUnzip = decryptedFile
        } else if (ProjectCrypto.isEncrypted(projectZipFile)) {
            reportProgress(5, "import_step_decrypt")
            val key = password
            if (key.isNullOrEmpty()) {
                Log.e(TAG, "Encrypted project requires password")
                return@unzipAndImportProject ImportResult.WrongPassword
            }
            val decryptedFile = File(CACHE_DIRECTORY, tempDirName + "_decrypted.zip")
            decrypted = decryptedFile
            if (!ProjectCrypto.decrypt(projectZipFile, decryptedFile, key)) {
                Log.e(TAG, "Failed to decrypt project (wrong password?)")
                return@unzipAndImportProject ImportResult.WrongPassword
            }
            fileToUnzip = decryptedFile
        }

        cancellation.checkCancelled()
        ZipArchiver().unzip(fileToUnzip, cachedProjectDir, object : ZipArchiver.UnzipProgressListener {
            override fun checkCancelled() = cancellation.checkCancelled()

            override fun onProgress(percent: Int, filesDone: Int, totalFiles: Int, currentFile: String) {
                reportProgress(15 + percent / 10, "import_step_unzip|$filesDone|$totalFiles|$currentFile")
            }
        })
        cancellation.checkCancelled()
        org.catrobat.catroid.io.DedupManifestApplier.apply(cachedProjectDir)
        cancellation.checkCancelled()
        try {
            org.catrobat.catroid.utils.MatryoshkaManager.unpackIfMatryoshka(cachedProjectDir)
        } catch (e: Exception) {
            Log.e(TAG, "Matryoshka check failed, continuing with raw project", e)
        }
        // Подпись автора только помечается, импорт не блокируется ни для
        // старых проектов без подписи, ни для битой подписи
        cancellation.checkCancelled()
        showAuthorSignatureMark(cachedProjectDir)
        val codeXml = File(cachedProjectDir, Constants.CODE_XML_FILE_NAME)
        val initLunoTxt = File(cachedProjectDir, "init.luno.txt")
        val initLunoBin = File(cachedProjectDir, "init.bin")

        if (codeXml.exists()) {
            val appVersion = if (projectZipFile.name.endsWith(Constants.OLD_CATROBAT_EXTENSION, true)) {
                codeXml.inputStream().use { readApplicationVersion(it, cancellation) }
            } else null
            if (appVersion != null &&
                isUnsupportedVersion(appVersion)
            ) {
                Log.e(TAG, "Unsupported .newtrobat application version: $appVersion")
                if (!cancellation.beginInstall()) throw IOException("Import cancelled")
                keepDirectory = true
                return@unzipAndImportProject ImportResult.UnsupportedVersion(appVersion.toDoubleOrNull() ?: 0.0, cachedProjectDir)
            }
            reportProgress(25, "import_step_scanning")
            val entries = codeXml.inputStream().use { scanProjectEntries(it, cancellation) }
            val totalEntries = entries.size.coerceAtLeast(1)
            var current = 0
            for ((sceneName, spriteName) in entries) {
                cancellation.checkCancelled()
                current++
                val pct = 25 + (current * 45 / totalEntries)
                val detail = if (spriteName != null) {
                    "scene|$sceneName\nsprite|$spriteName"
                } else {
                    "scene|$sceneName"
                }
                reportProgress(pct, detail)
            }

            if (!cancellation.beginInstall()) throw IOException("Import cancelled")
            reportProgress(75, "import_step_copy")
            if (importStandardProject(cachedProjectDir) != null) {
                reportProgress(100, "import_step_finish")
                ImportResult.Success
            } else { ImportResult.Failure }
        } else if (initLunoTxt.exists() || initLunoBin.exists()) {
            if (!cancellation.beginInstall()) throw IOException("Import cancelled")
            Log.d(TAG, "Detected baked project in: ${cachedProjectDir.absolutePath}")
            reportProgress(100, "import_step_finish")
            keepDirectory = true
            ImportResult.BakedProject(cachedProjectDir)
        } else {
            reportProgress(100, "import_step_finish")
            Log.e(TAG, "Invalid project structure")
            ImportResult.Failure
        }
    } catch (e: Throwable) {
        if (!cancellation.cancelled) Log.e(TAG, "Cannot unzip project ${projectZipFile.name}: ${e.javaClass.simpleName}: ${e.message}", e)
        ImportResult.Failure
    } finally {
        decrypted?.delete()
        if (!keepDirectory && cachedProjectDir.exists()) cachedProjectDir.deleteRecursively()
    }
}

private fun estimateRequiredCacheSpace(zipFile: File): Long {
    val zipLen = zipFile.length()
    val encrypted = ProjectCrypto.isEncrypted(zipFile) || ProjectCrypto.isPasswordContainer(zipFile)
    val uncompressed = if (!encrypted) sumUncompressedZipSizes(zipFile) else 0L
    val unzip = if (uncompressed > 0L) uncompressed else zipLen
    val decryptedCopy = if (encrypted) zipLen else 0L
    return ((zipLen + unzip + decryptedCopy) * IMPORT_SPACE_MARGIN + IMPORT_SPACE_OVERHEAD).toLong()
}

private fun estimateRequiredDestSpace(zipFile: File): Long {
    val encrypted = ProjectCrypto.isEncrypted(zipFile)
    val uncompressed = if (!encrypted) sumUncompressedZipSizes(zipFile) else 0L
    val unzip = if (uncompressed > 0L) uncompressed else zipFile.length()
    return (unzip * IMPORT_SPACE_MARGIN + IMPORT_SPACE_OVERHEAD).toLong()
}

private fun sumUncompressedZipSizes(zipFile: File): Long {
    return try {
        var total = 0L
        java.util.zip.ZipFile(zipFile).use { zf ->
            val entries = zf.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.isDirectory) total += entry.size
            }
        }
        total
    } catch (_: Exception) {
        0L
    }
}

private fun scanProjectEntries(input: FileInputStream, cancellation: ImportCancellation): List<Pair<String, String?>> {
    val entries = mutableListOf<Pair<String, String?>>()
    try {
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(input, "UTF-8")

        var currentSceneName: String? = null
        var depth = 0
        var inScene = false
        var inSpriteList = false

        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            cancellation.checkCancelled()
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    val tagName = parser.name
                    if (!inScene && (tagName.endsWith(".Scene") || (tagName == "scene"))) {
                        inScene = true
                        currentSceneName = null
                    } else if (inScene && !inSpriteList && tagName == "name") {
                        currentSceneName = parser.nextText()
                        if (currentSceneName != null) {
                            entries.add(currentSceneName to null)
                        }
                    } else if (inScene && (tagName.endsWith(".Sprite") || tagName == "sprite" || tagName == "Sprite")) {
                        inSpriteList = true
                    } else if (inSpriteList && tagName == "name") {
                        val spriteName = parser.nextText()
                        if (currentSceneName != null && spriteName != null) {
                            entries.add(currentSceneName to spriteName)
                        }
                    }
                    depth++
                }
                XmlPullParser.END_TAG -> {
                    val tagName = parser.name
                    if (inScene && (tagName.endsWith(".Scene") || tagName == "scene")) {
                        inScene = false
                        currentSceneName = null
                    }
                    if (inSpriteList && (tagName.endsWith(".Sprite") || tagName == "sprite" || tagName == "Sprite")) {
                        inSpriteList = false
                    }
                    depth--
                }
            }
            parser.next()
        }
    } catch (e: InterruptedIOException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Failed to scan project XML", e)
    }
    return entries
}

private fun ProjectUnZipperAndImporter.importStandardProject(cachedProjectDir: File): File? {
    val projectName = getProjectName(cachedProjectDir)
    if (projectName == null) {
        Log.e(TAG, "Failed to get project name from ${cachedProjectDir.absolutePath}")
        return null
    }
    val uniqueName = UniqueNameProvider().getUniqueName(projectName, FileMetaDataExtractor
        .getProjectNames(FlavoredConstants.DEFAULT_ROOT_DIRECTORY))

    val destinationDirectory = File(
        FlavoredConstants.DEFAULT_ROOT_DIRECTORY,
        FileMetaDataExtractor.encodeSpecialCharsForFileSystem(uniqueName))

    return try {
        Log.d(TAG, "Copying project to: ${destinationDirectory.absolutePath}")
        copyProject(cachedProjectDir, destinationDirectory, uniqueName)
        normalizeProject(destinationDirectory)
        destinationDirectory
    } catch (e: IOException) {
        Log.e(TAG, "Copy failed at phase '${destinationDirectory.absolutePath}': ${e.message}", e)
        errorWhileImporting(cachedProjectDir, destinationDirectory)
        null
    }
}

private fun ProjectUnZipperAndImporter.showAuthorSignatureMark(projectDir: File) {
    val ctx = importContext ?: return
    try {
        val result = AuthorSignature.verifyProject(ctx, projectDir)
        val fingerprint = result.fingerprint?.let { AuthorSignature.formatFingerprint(it) }
        val message = when (result.status) {
            AuthorSignature.Status.UNSIGNED -> "Проект без подписи автора"
            AuthorSignature.Status.VALID_NEW_AUTHOR ->
                "Новый автор, отпечаток запомнен:\n$fingerprint"
            AuthorSignature.Status.VALID_KNOWN_AUTHOR ->
                "Автор подтверждён по отпечатку:\n$fingerprint"
            AuthorSignature.Status.INVALID ->
                if (fingerprint != null) {
                    "Подпись автора не совпала, проект импортируется без доверия:\n$fingerprint"
                } else {
                    "Подпись автора не совпала, проект импортируется без доверия"
                }
        }
        Log.i(TAG, "Author signature: ${result.status} $fingerprint")
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(ctx.applicationContext, message, Toast.LENGTH_LONG).show()
        }
    } catch (e: Exception) {
        Log.w(TAG, "Author signature check failed, importing anyway", e)
    }
}

private fun ProjectUnZipperAndImporter.normalizeProject(projectDir: File) {
    val ctx = importContext ?: return
    try {
        val project = XstreamSerializer.getInstance().loadProject(projectDir, ctx)
        if (project.xmlHeader?.isProtectedProject == true) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(ctx.applicationContext, R.string.protected_project_imported, Toast.LENGTH_LONG).show()
            }
        }
        warmUpBricks(project, ctx)
        XstreamSerializer.getInstance().saveProject(project)
    } catch (e: Exception) {
        Log.w(TAG, "Project normalization (load/save) failed; keeping imported copy as-is", e)
    }
}

private fun warmUpBricks(project: Project, context: Context) {
    val projectManager = ProjectManager.getInstance()
    val themedContext = android.view.ContextThemeWrapper(context, R.style.Catroid)
    var brickCount = 0
    for (scene in project.sceneList) {
        for (sprite in scene.spriteList) {
            projectManager.withBrickPreview(project, scene, sprite) {
                for (script in sprite.scriptList) {
                    for (brick in script.brickList) {
                        if (brick == null) {
                            continue
                        }
                        try {
                            brick.getView(themedContext)
                            brickCount++
                        } catch (t: Throwable) {
                            Log.w(TAG, "Brick warm-up failed for ${brick.javaClass.simpleName}: ${t.message}")
                        }
                    }
                }
            }
        }
    }
    Log.d(TAG, "Warm-up completed for $brickCount bricks")
}

private fun getProjectName(projectDir: File): String? {
    val xmlFile = File(projectDir, Constants.CODE_XML_FILE_NAME)
    if (!xmlFile.exists()) {
        Log.e(TAG, "No xml file found for project " + projectDir.name)
        return null
    }
    return try {
        ProjectMetaDataParser(xmlFile).projectMetaData.name
    } catch (e: IOException) {
        Log.d(TAG, "Cannot extract projectName from xml", e)
        null
    }
}

private fun readApplicationVersion(input: FileInputStream, cancellation: ImportCancellation): String? {
    return try {
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(input, "UTF-8")
        var inHeader = false
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            cancellation.checkCancelled()
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "header") inHeader = true
                    else if (inHeader && parser.name == "applicationVersion") {
                        return parser.nextText()
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "header") inHeader = false
                }
            }
            parser.next()
        }
        null
    } catch (e: InterruptedIOException) {
        throw e
    } catch (_: Exception) { null }
}

private const val MAX_SUPPORTED_VERSION = "2.1.2"

@Suppress("UNUSED_PARAMETER")
private fun isUnsupportedVersion(versionStr: String): Boolean {
    return false
}

private fun importProject(projectDir: File): Boolean {
    var projectName = getProjectName(projectDir) ?: return false
    projectName = UniqueNameProvider().getUniqueName(projectName, FileMetaDataExtractor
        .getProjectNames(FlavoredConstants.DEFAULT_ROOT_DIRECTORY))
    val destinationDirectory = File(
        FlavoredConstants.DEFAULT_ROOT_DIRECTORY,
        FileMetaDataExtractor.encodeSpecialCharsForFileSystem(projectName))
    return try {
        copyProject(projectDir, destinationDirectory, projectName)
        true
    } catch (e: IOException) {
        Log.e(TAG, "Something went wrong while importing project ${projectDir.name}", e)
        errorWhileImporting(projectDir, destinationDirectory)
        false
    }
}

private fun copyProject(projectDir: File, destinationDirectory: File, projectName: String) {
    // Сначала переименование внутри code.xml, потом попытка переименовать
    // саму папку: на одной файловой системе это мгновенно и без второй копии
    // проекта на диске. Не вышло (другая файловая система) - обычное копирование.
    XstreamSerializer.renameProject(File(projectDir, Constants.CODE_XML_FILE_NAME), projectName)
    destinationDirectory.parentFile?.mkdirs()
    if (!destinationDirectory.exists() && projectDir.renameTo(destinationDirectory)) {
        return
    }
    StorageOperations.copyDir(projectDir, destinationDirectory)
    XstreamSerializer.renameProject(File(destinationDirectory, Constants.CODE_XML_FILE_NAME), projectName)
}

private fun errorWhileImporting(projectDir: File, destinationDirectory: File) {
    if (destinationDirectory.isDirectory) {
        Log.e(TAG, "Folder exists, trying to delete folder.")
        try {
            StorageOperations.deleteDir(destinationDirectory)
        } catch (deleteException: IOException) {
            Log.e(TAG, "Cannot delete folder $destinationDirectory", deleteException)
        }
    }
}
