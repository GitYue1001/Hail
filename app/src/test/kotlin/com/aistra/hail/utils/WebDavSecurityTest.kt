package com.aistra.hail.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.security.GeneralSecurityException
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.KeyGenerator
import kotlin.concurrent.thread

class WebDavSecurityTest {
    @Test
    fun acceptsAbsoluteWebDavUrl() {
        val url = "https://dav.example.com/backup/hail.json?token=abc"
        assertEquals(url, WebDavUrl.requireHttpUrl("  $url  "))
    }

    @Test
    fun acceptsHttpAndHttpsWithAnySchemeCase() {
        listOf(
            "http://dav.example.com/hail.json",
            "HTTP://dav.example.com/hail.json",
            "https://dav.example.com/hail.json",
            "HTTPS://dav.example.com/hail.json",
            "Https://dav.example.com/hail.json"
        ).forEach { assertTrue(it, WebDavUrl.isValid(it)) }
        assertTrue(WebDavUrl.isValid("http://192.168.1.10:5005/hail-backup.json"))
    }

    @Test
    fun buildsUrlsForHttpServer() {
        assertEquals(
            "HTTP://dav.example.com:5005/%E5%AE%89%E5%8D%93APP/hail-backup.json",
            WebDavUrl.buildFileUrl("HTTP://dav.example.com:5005/", "安卓APP", "hail-backup.json")
        )
        assertEquals(
            "HTTP://dav.example.com:5005/%E5%AE%89%E5%8D%93APP",
            WebDavUrl.buildDirectoryUrl("HTTP://dav.example.com:5005/", "安卓APP")
        )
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
    fun buildsDirectoryUrlForPropfind() {
        assertEquals(
            "https://dav.example.com/%E5%AE%89%E5%8D%93APP/sub",
            WebDavUrl.buildDirectoryUrl("https://dav.example.com/", "安卓APP/sub")
        )
        assertEquals(
            "https://dav.example.com?token=abc",
            WebDavUrl.buildDirectoryUrl("https://dav.example.com?token=abc", "")
        )
        assertEquals(
            "https://dav.example.com/remote.php/dav/files/user/backup",
            WebDavUrl.buildDirectoryUrl("https://dav.example.com/remote.php/dav/files/user", "/backup/")
        )
    }

    @Test
    fun parsesHttpStatusLines() {
        assertEquals(207, HWebDav.parseStatusCode("HTTP/1.1 207 Multi-Status"))
        assertEquals(200, HWebDav.parseStatusCode("HTTP/1.0 200 OK"))
        assertThrows(IllegalStateException::class.java) {
            HWebDav.parseStatusCode("not an HTTP response")
        }
    }

    @Test
    fun buildsProgressiveDirectorySteps() {
        assertEquals(
            listOf(
                "https://dav.example.com/%E5%AE%89%E5%8D%93APP",
                "https://dav.example.com/%E5%AE%89%E5%8D%93APP/backup"
            ),
            WebDavUrl.buildDirectorySteps("https://dav.example.com/", "/安卓APP//backup/")
        )
        assertEquals(emptyList<String>(), WebDavUrl.buildDirectorySteps("https://dav.example.com", "/"))
        assertEquals(
            listOf("HTTP://dav.example.com:5005/a?token=x"),
            WebDavUrl.buildDirectorySteps("HTTP://dav.example.com:5005?token=x", "a")
        )
    }

    @Test
    fun createsMissingDirectoriesWithMkcol() {
        val seen = CopyOnWriteArrayList<String>()
        withFakeServer(
            responses = mapOf(
                "MKCOL /a HTTP/1.1" to "201 Created",
                "MKCOL /a/b HTTP/1.1" to "201 Created"
            ),
            seen = seen
        ) { port ->
            HWebDav.ensureDirectory("http://127.0.0.1:$port", "a/b", "", "")
        }
        assertEquals(listOf("MKCOL /a HTTP/1.1", "MKCOL /a/b HTTP/1.1"), seen.toList())
    }

    @Test
    fun existingDirectoryPassesAfter405AndPropfind() {
        val seen = CopyOnWriteArrayList<String>()
        withFakeServer(
            responses = mapOf(
                "MKCOL /a HTTP/1.1" to "405 Method Not Allowed",
                "PROPFIND /a HTTP/1.1" to "207 Multi-Status",
                "MKCOL /a/b HTTP/1.1" to "201 Created"
            ),
            seen = seen
        ) { port ->
            HWebDav.ensureDirectory("http://127.0.0.1:$port", "a/b", "", "")
        }
        assertEquals(
            listOf("MKCOL /a HTTP/1.1", "PROPFIND /a HTTP/1.1", "MKCOL /a/b HTTP/1.1"),
            seen.toList()
        )
    }

    @Test
    fun unsupportedMkcolReportsDirectoryException() {
        val seen = CopyOnWriteArrayList<String>()
        withFakeServer(
            responses = mapOf(
                "MKCOL /a HTTP/1.1" to "405 Method Not Allowed",
                "PROPFIND /a HTTP/1.1" to "404 Not Found"
            ),
            seen = seen
        ) { port ->
            val error = assertThrows(HWebDav.DirectoryException::class.java) {
                HWebDav.ensureDirectory("http://127.0.0.1:$port", "a", "", "")
            }
            assertEquals(405, error.statusCode)
        }
    }

    @Test
    fun forbiddenMkcolReportsDirectoryException() {
        val seen = CopyOnWriteArrayList<String>()
        withFakeServer(
            responses = mapOf("MKCOL /a HTTP/1.1" to "403 Forbidden"),
            seen = seen
        ) { port ->
            val error = assertThrows(HWebDav.DirectoryException::class.java) {
                HWebDav.ensureDirectory("http://127.0.0.1:$port", "a", "", "")
            }
            assertEquals(403, error.statusCode)
        }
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
            "ftp://dav.example.com/hail.json",
            "https:///hail.json",
            "http:///hail.json",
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

    private fun withFakeServer(
        responses: Map<String, String>,
        seen: MutableList<String>,
        block: (Int) -> Unit
    ) {
        val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val worker = thread(start = true, name = "fake-webdav") {
            try {
                while (!server.isClosed) {
                    server.accept().use { socket ->
                        val reader = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val requestLine = reader.readLine() ?: return@use
                        seen.add(requestLine)
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val status = responses[requestLine] ?: "500 Internal Server Error"
                        val response = "HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().apply {
                            write(response.toByteArray(Charsets.ISO_8859_1))
                            flush()
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        try {
            block(server.localPort)
        } finally {
            server.close()
            worker.join(2000)
        }
    }

    private fun testKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
}
