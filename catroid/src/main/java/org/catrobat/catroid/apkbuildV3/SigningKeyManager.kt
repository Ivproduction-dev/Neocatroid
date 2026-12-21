package org.catrobat.catroid.apkbuildV3

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SigningKeyManager {
    private const val TAG = "SigningKeyManager"
    const val ALIAS = "neocatroidv3"
    private const val DIR_NAME = "v3_signing"
    private const val KEYSTORE_FILE_NAME = "release_key.p12"
    private const val PREFS_NAME = "v3_signing"
    private const val PASSWORD_KEY = "keystore_password"
    private const val PASSWORD_ENC_KEY = "keystore_password_enc"
    private const val PASSWORD_IV_KEY = "keystore_password_iv"
    private const val WRAP_ALIAS = "neocatroid_signing_password_wrap"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val GCM_TAG_BITS = 128

    @Synchronized
    fun keystorePassword(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encrypted = prefs.getString(PASSWORD_ENC_KEY, "").orEmpty()
        val iv = prefs.getString(PASSWORD_IV_KEY, "").orEmpty()
        if (encrypted.isNotEmpty() && iv.isNotEmpty()) {
            decryptPassword(encrypted, iv)?.let { password ->
                if (password.isNotEmpty()) {
                    if (prefs.contains(PASSWORD_KEY)) {
                        prefs.edit().remove(PASSWORD_KEY).apply()
                    }
                    return password
                }
            }
            // Зашифрованный пароль есть, но не расшифровался: ключ Android
            // Keystore потерян или прошивка его сломала. Не придумываем новый
            // пароль, иначе существующий keystore молча заменится новым и
            // подпись собранных приложений сменится.
            val legacy = prefs.getString(PASSWORD_KEY, "").orEmpty()
            if (legacy.isNotEmpty()) {
                return legacy
            }
            throw IllegalStateException(
                "Signing key password cannot be decrypted on this device. " +
                    "The existing signing key was kept, it was not replaced."
            )
        }

        var password = prefs.getString(PASSWORD_KEY, "").orEmpty()
        val isNew = password.isEmpty()
        if (isNew) {
            val random = java.security.SecureRandom()
            val alphabet = ('a'..'z') + ('A'..'Z') + ('0'..'9')
            password = (1..32).map { alphabet[random.nextInt(alphabet.size)] }.joinToString("")
        }
        // Миграция старого открытого пароля и сохранение нового: сначала
        // шифруем ключом из Android Keystore и проверяем обратную
        // расшифровку, только потом убираем открытый пароль. Если Keystore
        // на этой прошивке не работает, оставляем старый способ, чтобы не
        // сломать подпись честным пользователям, и попробуем ещё раз при
        // следующей сборке.
        if (storeEncryptedPassword(context, password)) {
            prefs.edit().remove(PASSWORD_KEY).apply()
        } else if (isNew) {
            Log.w(TAG, "Android Keystore unavailable, signing password kept in private prefs")
            prefs.edit().putString(PASSWORD_KEY, password).apply()
        } else {
            Log.w(TAG, "Android Keystore unavailable, old signing password not migrated yet")
        }
        return password
    }

    private fun storeEncryptedPassword(context: Context, password: String): Boolean {
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, wrapKey())
            val encrypted = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
            val encryptedText = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            val ivText = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            if (decryptPassword(encryptedText, ivText) != password) {
                return false
            }
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(PASSWORD_ENC_KEY, encryptedText)
                .putString(PASSWORD_IV_KEY, ivText)
                .commit()
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot wrap signing password with Android Keystore", t)
            false
        }
    }

    private fun decryptPassword(encryptedText: String, ivText: String): String? {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
            keyStore.load(null)
            val key = keyStore.getKey(WRAP_ALIAS, null) as? SecretKey ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val iv = Base64.decode(ivText, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = cipher.doFinal(Base64.decode(encryptedText, Base64.NO_WRAP))
            String(plain, Charsets.UTF_8)
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot decrypt signing password", t)
            null
        }
    }

    private fun wrapKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
        keyStore.load(null)
        (keyStore.getKey(WRAP_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            WRAP_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun ensureKeystore(context: Context, generate: (File, String, String) -> Unit): File {
        val dir = File(context.filesDir, DIR_NAME)
        dir.mkdirs()
        val file = File(dir, KEYSTORE_FILE_NAME)
        val password = keystorePassword(context)
        if (file.exists()) {
            if (loadsOk(file, password)) {
                return file
            }
            // Существующий ключ не удаляем: новый ключ сменил бы подпись и
            // обновления уже собранных приложений перестали бы ставиться.
            throw IllegalStateException(
                "Existing signing key cannot be opened. It was kept and not replaced."
            )
        }
        generate(file, ALIAS, password)
        Log.i(TAG, "Постоянный ключ подписи создан: ${file.absolutePath}")
        return file
    }

    fun certificateSha256(keystoreFile: File, password: String): ByteArray {
        val keyStore = KeyStore.getInstance("PKCS12")
        keystoreFile.inputStream().use { keyStore.load(it, password.toCharArray()) }
        val certificate = keyStore.getCertificate(ALIAS) as? X509Certificate
            ?: throw IllegalStateException("Signing certificate not found")
        return MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
    }

    fun ensureCertificateSha256(context: Context, generate: (File, String, String) -> Unit): ByteArray {
        val keystore = ensureKeystore(context, generate)
        return certificateSha256(keystore, keystorePassword(context))
    }

    private fun loadsOk(file: File, password: String): Boolean {
        return runCatching {
            val keyStore = KeyStore.getInstance("PKCS12")
            file.inputStream().use { keyStore.load(it, password.toCharArray()) }
            keyStore.containsAlias(ALIAS)
        }.getOrDefault(false)
    }
}
