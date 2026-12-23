package com.aistra.hail.utils

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class WebDavCredentials(val username: String, val password: String)

internal object WebDavCredentialCrypto {
    private const val MAGIC = 0x48445631
    private const val VERSION = 1
    private const val IV_SIZE = 12
    private const val MAX_FIELD_SIZE = 32 * 1024
    const val MAX_FILE_SIZE = 128 * 1024

    fun encrypt(key: SecretKey, credentials: WebDavCredentials): ByteArray {
        val plain = encode(credentials)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, key)
        }
        val ciphertext = cipher.doFinal(plain)
        val iv = cipher.iv
        require(iv.size == IV_SIZE)
        return ByteBuffer.allocate(16 + iv.size + ciphertext.size)
            .putInt(MAGIC)
            .putInt(VERSION)
            .putInt(iv.size)
            .put(iv)
            .putInt(ciphertext.size)
            .put(ciphertext)
            .array()
    }

    fun decrypt(key: SecretKey, data: ByteArray): WebDavCredentials {
        require(data.size in 17..MAX_FILE_SIZE)
        val buffer = ByteBuffer.wrap(data)
        require(buffer.int == MAGIC)
        require(buffer.int == VERSION)
        val ivSize = buffer.int
        require(ivSize == IV_SIZE && buffer.remaining() >= ivSize + Int.SIZE_BYTES)
        val iv = ByteArray(ivSize).also(buffer::get)
        val ciphertextSize = buffer.int
        require(ciphertextSize > 0 && ciphertextSize == buffer.remaining())
        val ciphertext = ByteArray(ciphertextSize).also(buffer::get)
        val plain = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            doFinal(ciphertext)
        }
        return decode(plain)
    }

    private fun encode(credentials: WebDavCredentials): ByteArray {
        val username = credentials.username.toByteArray(StandardCharsets.UTF_8)
        val password = credentials.password.toByteArray(StandardCharsets.UTF_8)
        require(username.size <= MAX_FIELD_SIZE && password.size <= MAX_FIELD_SIZE)
        return ByteBuffer.allocate(8 + username.size + password.size)
            .putInt(username.size)
            .put(username)
            .putInt(password.size)
            .put(password)
            .array()
    }

    private fun decode(data: ByteArray): WebDavCredentials {
        require(data.size in 8..(8 + MAX_FIELD_SIZE * 2))
        val buffer = ByteBuffer.wrap(data)
        val usernameSize = buffer.int
        require(usernameSize in 0..MAX_FIELD_SIZE && usernameSize <= buffer.remaining() - 4)
        val username = ByteArray(usernameSize).also(buffer::get)
        val passwordSize = buffer.int
        require(passwordSize in 0..MAX_FIELD_SIZE && passwordSize == buffer.remaining())
        val password = ByteArray(passwordSize).also(buffer::get)
        return WebDavCredentials(
            String(username, StandardCharsets.UTF_8),
            String(password, StandardCharsets.UTF_8)
        )
    }
}
