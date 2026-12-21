package org.catrobat.catroid.io

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PSSParameterSpec
import java.security.spec.X509EncodedKeySpec

/**
 * Подпись автора проекта RSA-PSS. Ключ автора живёт в Android Keystore и
 * наружу не выходит, в экспортированный проект кладётся только открытый
 * ключ, отпечаток и подпись хэшей всех файлов проекта.
 *
 * При импорте подпись только проверяется и показывается пользователю:
 * проект без подписи или с битой подписью импортируется как раньше, но с
 * пометкой. Доверие TOFU: первый раз отпечаток запоминается, дальше тот
 * же автор узнаётся по отпечатку.
 */
object AuthorSignature {
    private const val TAG = "AuthorSignature"
    const val SIGNATURE_FILE_NAME = "author_signature.json"
    private const val KEY_ALIAS = "neocatroid_author_signing"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val ALGORITHM = "SHA256withRSA/PSS"
    private const val TRUST_PREFS = "author_trust"
    private const val MAX_SIGNATURE_BYTES = 5 * 1024 * 1024
    private const val MAX_FILES = 10000

    enum class Status {
        UNSIGNED,
        VALID_NEW_AUTHOR,
        VALID_KNOWN_AUTHOR,
        INVALID
    }

    data class Result(val status: Status, val fingerprint: String?)

    /** Подписывает проект, возвращает байты author_signature.json или null. */
    fun signProject(context: Context, projectDir: File): ByteArray? {
        return try {
            val files = collectProjectFiles(projectDir)
            if (files.isEmpty()) return null
            val hashes = files.associate { relativePath(projectDir, it) to sha256Hex(it) }
            val keyPair = authorKeyPair()
            val signature = Signature.getInstance(ALGORITHM)
            signature.setParameter(pssSpec())
            signature.initSign(keyPair.first)
            signature.update(canonicalBytes(hashes))
            val signed = signature.sign()
            val publicKeyBytes = keyPair.second.encoded
            val json = JSONObject()
            json.put("version", 1)
            json.put("algorithm", ALGORITHM)
            json.put("publicKey", Base64.encodeToString(publicKeyBytes, Base64.NO_WRAP))
            json.put("fingerprint", sha256Hex(publicKeyBytes))
            val filesJson = JSONObject()
            for ((path, hash) in hashes.toSortedMap()) {
                filesJson.put(path, hash)
            }
            json.put("files", filesJson)
            json.put("signature", Base64.encodeToString(signed, Base64.NO_WRAP))
            // Свой отпечаток сразу доверенный, чтобы импорт своего проекта
            // не показывался как новый автор
            rememberFingerprint(context, sha256Hex(publicKeyBytes))
            json.toString().toByteArray(Charsets.UTF_8)
        } catch (t: Throwable) {
            // Подпись не должна ломать экспорт на прошивках, где Android
            // Keystore для RSA-PSS не работает
            Log.w(TAG, "Author signing unavailable, exporting unsigned", t)
            null
        }
    }

    fun verifyProject(context: Context?, projectDir: File): Result {
        val signatureFile = File(projectDir, SIGNATURE_FILE_NAME)
        if (!signatureFile.isFile) {
            return Result(Status.UNSIGNED, null)
        }
        return try {
            if (signatureFile.length() > MAX_SIGNATURE_BYTES) {
                return Result(Status.INVALID, null)
            }
            val json = JSONObject(signatureFile.readText(Charsets.UTF_8))
            if (json.optInt("version", 0) != 1 || json.optString("algorithm") != ALGORITHM) {
                return Result(Status.INVALID, null)
            }
            val publicKeyBytes = Base64.decode(json.getString("publicKey"), Base64.NO_WRAP)
            val fingerprint = sha256Hex(publicKeyBytes)
            if (!fingerprint.equals(json.optString("fingerprint"), ignoreCase = true)) {
                return Result(Status.INVALID, fingerprint)
            }
            val filesJson = json.getJSONObject("files")
            if (filesJson.length() == 0 || filesJson.length() > MAX_FILES) {
                return Result(Status.INVALID, fingerprint)
            }
            val hashes = mutableMapOf<String, String>()
            val keys = filesJson.keys()
            while (keys.hasNext()) {
                val path = keys.next()
                if (!isSafeRelativePath(path)) {
                    return Result(Status.INVALID, fingerprint)
                }
                hashes[path] = filesJson.getString(path).lowercase()
            }
            val publicKey = KeyFactory.getInstance("RSA")
                .generatePublic(X509EncodedKeySpec(publicKeyBytes))
            val verifier = Signature.getInstance(ALGORITHM)
            verifier.setParameter(pssSpec())
            verifier.initVerify(publicKey)
            verifier.update(canonicalBytes(hashes))
            val signatureBytes = Base64.decode(json.getString("signature"), Base64.NO_WRAP)
            if (!verifier.verify(signatureBytes)) {
                return Result(Status.INVALID, fingerprint)
            }
            // Подпись верна для списка хэшей, теперь сами файлы должны
            // совпадать со списком: ни изменённых, ни лишних, ни пропавших
            val actualFiles = collectProjectFiles(projectDir)
                .associate { relativePath(projectDir, it) to sha256Hex(it) }
            if (actualFiles != hashes) {
                return Result(Status.INVALID, fingerprint)
            }
            val known = context != null && isKnownFingerprint(context, fingerprint)
            if (context != null && !known) {
                rememberFingerprint(context, fingerprint)
            }
            Result(
                if (known) Status.VALID_KNOWN_AUTHOR else Status.VALID_NEW_AUTHOR,
                fingerprint
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Author signature verification failed", t)
            Result(Status.INVALID, null)
        }
    }

    fun formatFingerprint(fingerprint: String): String {
        return fingerprint.uppercase().chunked(4).joinToString(" ")
    }

    private fun pssSpec(): PSSParameterSpec {
        return PSSParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, 32, 1)
    }

    private fun canonicalBytes(hashes: Map<String, String>): ByteArray {
        val builder = StringBuilder("neocatroid-author-signature-v1\n")
        for ((path, hash) in hashes.toSortedMap()) {
            builder.append(path).append('\n').append(hash.lowercase()).append('\n')
        }
        return builder.toString().toByteArray(Charsets.UTF_8)
    }

    private fun authorKeyPair(): Pair<PrivateKey, PublicKey> {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
        keyStore.load(null)
        val existingPrivate = keyStore.getKey(KEY_ALIAS, null) as? PrivateKey
        val existingPublic = keyStore.getCertificate(KEY_ALIAS)?.publicKey
        if (existingPrivate != null && existingPublic != null) {
            return existingPrivate to existingPublic
        }
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
        )
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PSS)
            .setKeySize(2048)
            .build()
        generator.initialize(spec)
        val pair = generator.generateKeyPair()
        return pair.private to pair.public
    }

    private fun isKnownFingerprint(context: Context, fingerprint: String): Boolean {
        val prefs = context.getSharedPreferences(TRUST_PREFS, Context.MODE_PRIVATE)
        return prefs.contains(fingerprint.lowercase())
    }

    private fun rememberFingerprint(context: Context, fingerprint: String) {
        val prefs = context.getSharedPreferences(TRUST_PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(fingerprint.lowercase())) {
            prefs.edit().putLong(fingerprint.lowercase(), System.currentTimeMillis()).apply()
        }
    }

    private fun isSafeRelativePath(path: String): Boolean {
        if (path.isBlank() || path.startsWith("/") || path.contains('\\')) return false
        return path.split('/').none { it.isEmpty() || it == "." || it == ".." }
    }

    private fun relativePath(root: File, file: File): String {
        return file.relativeTo(root).path.replace('\\', '/')
    }

    // Тот же мусор, что ZipArchiver не кладёт в архив: подпись считается по
    // тому, что реально уедет в экспортированный проект и вернётся при
    // импорте после восстановления dedup файлов
    private fun collectProjectFiles(projectDir: File): List<File> {
        val rootJunk = setOf(
            "undo_code.xml", "code_undo.xml", "automatic_screenshot.png",
            "devicevariables.json", "devicelists.json", SIGNATURE_FILE_NAME,
            "dedup_manifest.json"
        )
        val anywhereJunk = setOf(".ds_store", "thumbs.db", "desktop.ini")
        return projectDir.walkTopDown()
            .filter { it.isFile }
            .filter { file ->
                val relative = relativePath(projectDir, file)
                val name = file.name.lowercase()
                val isRoot = !relative.contains('/')
                when {
                    name.endsWith(".tmp") -> false
                    name in anywhereJunk -> false
                    isRoot && name in rootJunk -> false
                    isRoot && name == "_recovery_autosave.rscene" -> false
                    isRoot && name.contains("_autosave") && name.endsWith(".rscene") -> false
                    else -> true
                }
            }
            .toList()
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }
}
