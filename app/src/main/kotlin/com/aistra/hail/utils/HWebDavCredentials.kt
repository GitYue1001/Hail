package com.aistra.hail.utils

import androidx.core.util.AtomicFile
import androidx.preference.PreferenceManager
import com.aistra.hail.HailApp.Companion.app
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

object HWebDavCredentials {
    private const val FILE_NAME = "webdav_credentials.bin"
    private const val KEY_ALIAS = "hail_webdav_credentials_v1"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val LEGACY_USER = "webdav_user"
    private const val LEGACY_PASSWORD = "webdav_password"

    private val file get() = File(app.noBackupFilesDir, FILE_NAME)
    private val prefs get() = PreferenceManager.getDefaultSharedPreferences(app)

    fun load(): Result<WebDavCredentials?> = runCatching {
        if (file.exists()) {
            val key = existingKey() ?: throw GeneralSecurityException("WebDAV credential key is missing")
            val credentials = decryptStored(key)
            require(clearLegacy()) { "Unable to remove legacy WebDAV credentials" }
            credentials
        } else {
            migrateLegacy()
        }
    }

    fun save(credentials: WebDavCredentials): Result<Unit> = runCatching {
        if (credentials.username.isEmpty() && credentials.password.isEmpty()) {
            AtomicFile(file).delete()
            require(!file.exists()) { "Unable to remove WebDAV credentials" }
            require(clearLegacy()) { "Unable to remove legacy WebDAV credentials" }
            return@runCatching
        }
        val encrypted = encryptWithUsableKey(credentials)
        write(encrypted)
        val key = existingKey() ?: throw GeneralSecurityException("WebDAV credential key is missing")
        require(WebDavCredentialCrypto.decrypt(key, read()) == credentials) {
            "WebDAV credential verification failed"
        }
        require(clearLegacy()) { "Unable to remove legacy WebDAV credentials" }
    }

    private fun migrateLegacy(): WebDavCredentials? {
        val username = prefs.getString(LEGACY_USER, null)
        val password = prefs.getString(LEGACY_PASSWORD, null)
        if (username == null && password == null) return null
        val credentials = WebDavCredentials(username.orEmpty(), password.orEmpty())
        if (credentials.username.isNotEmpty() || credentials.password.isNotEmpty()) {
            write(encryptWithUsableKey(credentials))
            val key = existingKey() ?: throw GeneralSecurityException("WebDAV credential key is missing")
            require(WebDavCredentialCrypto.decrypt(key, read()) == credentials) {
                "WebDAV credential migration verification failed"
            }
        }
        require(clearLegacy()) { "Unable to remove legacy WebDAV credentials" }
        return credentials.takeIf { it.username.isNotEmpty() || it.password.isNotEmpty() }
    }

    private fun encryptWithUsableKey(credentials: WebDavCredentials): ByteArray {
        val existing = existingKey()
        if (existing != null) {
            try {
                return WebDavCredentialCrypto.encrypt(existing, credentials)
            } catch (_: GeneralSecurityException) {
                deleteKey()
            }
        }
        return WebDavCredentialCrypto.encrypt(createKey(), credentials)
    }

    private fun write(data: ByteArray) {
        val atomic = AtomicFile(file)
        val output = atomic.startWrite()
        try {
            output.write(data)
            atomic.finishWrite(output)
        } catch (error: Throwable) {
            atomic.failWrite(output)
            throw error
        }
    }

    private fun read(): ByteArray {
        if (file.length() > WebDavCredentialCrypto.MAX_FILE_SIZE) {
            throw IOException("WebDAV credential file is too large")
        }
        return AtomicFile(file).openRead().use { it.readBytes() }
    }

    private fun decryptStored(key: SecretKey): WebDavCredentials =
        WebDavCredentialCrypto.decrypt(key, read())

    private fun clearLegacy(): Boolean = prefs.edit()
        .remove(LEGACY_USER)
        .remove(LEGACY_PASSWORD)
        .commit()

    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun createKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun deleteKey() {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }
}
