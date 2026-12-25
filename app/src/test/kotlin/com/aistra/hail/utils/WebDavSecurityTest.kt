package com.aistra.hail.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class WebDavSecurityTest {
    @Test
    fun acceptsAbsoluteHttpsUrl() {
        val url = "https://dav.example.com/backup/hail.json?token=abc"
        assertEquals(url, WebDavUrl.requireHttps("  $url  "))
    }

    @Test
    fun buildsFileUrlFromServerDirectoryAndFileName() {
        assertEquals(
            "https://dav.example.com/%E5%AE%89%E5%8D%93APP/hail-backup.json",
            WebDavUrl.buildFileUrl("https://dav.example.com/", "安卓APP", "hail-backup.json")
        )
        assertEquals(
            "https://dav.example.com/hail-backup.json",
            WebDavUrl.buildFileUrl("https://dav.example.com", "", "hail-backup.json")
        )
        assertEquals(
            "https://dav.example.com/remote.php/dav/files/user/backup/hail-backup.json",
            WebDavUrl.buildFileUrl("https://dav.example.com/remote.php/dav/files/user", "/backup/", "hail-backup.json")
        )
        assertEquals(
            "https://dav.example.com/安卓APP/hail-backup.json",
            WebDavUrl.readable(WebDavUrl.buildFileUrl("https://dav.example.com", "安卓APP", "hail-backup.json"))
        )
    }

    @Test
    fun splitsLegacyUrlIntoDirectoryAndFileName() {
        assertEquals(
            Triple("https://dav.example.com", "安卓APP", "hail-backup.json"),
            WebDavUrl.splitLegacyUrl("https://dav.example.com/安卓APP/hail-backup.json")
        )
        assertEquals(
            Triple("https://dav.example.com", "安卓APP", WebDavUrl.DEFAULT_FILE_NAME),
            WebDavUrl.splitLegacyUrl("https://dav.example.com/安卓APP")
        )
    }

    @Test
    fun rejectsInvalidWebDavFileNames() {
        listOf("", ".", "..", "a/b", "a\\b", "a?b", "a#b", "a%b").forEach {
            assertFalse(it, WebDavUrl.isValidFileName(it))
        }
        assertTrue(WebDavUrl.isValidFileName("hail-backup.json"))
        assertThrows(IllegalArgumentException::class.java) {
            WebDavUrl.buildFileUrl("https://dav.example.com", "安卓APP", "../secret.json")
        }
    }

    @Test
    fun rejectsUnsafeOrMalformedUrls() {
        listOf(
            "",
            "http://dav.example.com/hail.json",
            "https:///hail.json",
            "https://dav.example.com:bad/hail.json",
            "https://user:password@dav.example.com/hail.json",
            "https://dav.example.com/hail.json#fragment",
            "file:///tmp/hail.json"
        ).forEach { assertFalse(it, WebDavUrl.isValid(it)) }
    }

    @Test
    fun credentialRoundTripPreservesTextExactly() {
        val key = testKey()
        val credentials = WebDavCredentials("用户:name", "p@ss\u0000word")
        val encrypted = WebDavCredentialCrypto.encrypt(key, credentials)
        assertEquals(credentials, WebDavCredentialCrypto.decrypt(key, encrypted))
    }

    @Test
    fun encryptionUsesFreshIvAndHidesPlaintext() {
        val key = testKey()
        val credentials = WebDavCredentials("account", "visible-password")
        val first = WebDavCredentialCrypto.encrypt(key, credentials)
        val second = WebDavCredentialCrypto.encrypt(key, credentials)
        assertFalse(first.contentEquals(second))
        assertFalse(first.toString(Charsets.UTF_8).contains("visible-password"))
        assertEquals(credentials, WebDavCredentialCrypto.decrypt(key, second))
    }

    @Test
    fun tamperedCiphertextIsRejected() {
        val key = testKey()
        val encrypted = WebDavCredentialCrypto.encrypt(key, WebDavCredentials("user", "password"))
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
        assertThrows(GeneralSecurityException::class.java) {
            WebDavCredentialCrypto.decrypt(key, encrypted)
        }
    }

    @Test
    fun malformedEnvelopeIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            WebDavCredentialCrypto.decrypt(testKey(), ByteArray(16))
        }
        val encrypted = WebDavCredentialCrypto.encrypt(
            testKey(), WebDavCredentials("user", "password")
        )
        encrypted[3] = (encrypted[3].toInt() xor 1).toByte()
        assertThrows(IllegalArgumentException::class.java) {
            WebDavCredentialCrypto.decrypt(testKey(), encrypted)
        }
    }

    private fun testKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
}
