package com.aistra.hail.utils

import android.os.Build
import android.util.Base64
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URI
import java.nio.charset.StandardCharsets
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

object HWebDav {
    const val ZOTERO8_USER_AGENT = "Zotero/8.0"
    private val HTTP_STATUS = Regex("^HTTP/\\d(?:\\.\\d)?\\s+(\\d{3})(?:\\s.*)?$")

    class DirectoryException(val statusCode: Int) :
        IllegalStateException("WebDAV directory unavailable (HTTP $statusCode)")

    fun check(url: String, username: String, password: String, userAgent: String = "") {
        checkSuccess(request(url, "PROPFIND", username, password, userAgent, depth = "0"))
    }

    fun ensureDirectory(
        server: String, directory: String, username: String, password: String, userAgent: String = ""
    ) {
        for (url in WebDavUrl.buildDirectorySteps(server, directory)) {
            when (val code = request(url, "MKCOL", username, password, userAgent)) {
                in 200..299 -> Unit
                405 -> if (
                    request(url, "PROPFIND", username, password, userAgent, depth = "0") !in 200..299
                ) {
                    throw DirectoryException(code)
                }
                else -> throw DirectoryException(code)
            }
        }
    }

    private fun request(
        url: String,
        method: String,
        username: String,
        password: String,
        userAgent: String,
        depth: String? = null
    ): Int {
        val target = WebDavUrl.requireHttpUrl(url)
        val uri = URI(target)
        val host = uri.host ?: throw IllegalArgumentException("WebDAV URL has no host")
        val socketHost = host.removePrefix("[").removeSuffix("]")
        val isHttps = "https".equals(uri.scheme, ignoreCase = true)
        val port = if (uri.port == -1) {
            if (isHttps) 443 else 80
        } else uri.port
        require(userAgent.none { it == '\r' || it == '\n' || it.isISOControl() }) {
            "Invalid User-Agent"
        }
        val requestTarget = (uri.rawPath.takeUnless { it.isNullOrEmpty() } ?: "/") +
            (uri.rawQuery?.let { "?$it" } ?: "")
        val socket: Socket = if (isHttps) {
            SSLContext.getInstance("TLS").apply { init(null, null, null) }
                .socketFactory.createSocket() as SSLSocket
        } else {
            Socket()
        }
        try {
            socket.connect(InetSocketAddress(socketHost, port), 10000)
            socket.soTimeout = 15000
            if (socket is SSLSocket) {
                socket.sslParameters = socket.sslParameters.apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        runCatching { SNIHostName(socketHost) }.getOrNull()?.let {
                            serverNames = listOf(it)
                        }
                    }
                }
                socket.startHandshake()
            }
            val hostHeader = if ((isHttps && port == 443) || (!isHttps && port == 80)) {
                host
            } else {
                "$host:$port"
            }
            val request = buildString {
                append(method).append(' ').append(requestTarget).append(" HTTP/1.1\r\n")
                append("Host: ").append(hostHeader).append("\r\n")
                if (depth != null) append("Depth: ").append(depth).append("\r\n")
                append("Content-Length: 0\r\n")
                append("Connection: close\r\n")
                if (userAgent.isNotBlank()) append("User-Agent: ").append(userAgent).append("\r\n")
                if (username.isNotEmpty()) {
                    val token = Base64.encodeToString(
                        "$username:$password".toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP
                    )
                    append("Authorization: Basic ").append(token).append("\r\n")
                }
                append("\r\n")
            }
            val output = socket.outputStream
            output.write(request.toByteArray(StandardCharsets.ISO_8859_1))
            output.flush()
            val statusLine = readStatusLine(socket.inputStream)
            return parseStatusCode(statusLine)
        } finally {
            runCatching { socket.close() }
        }
    }

    internal fun parseStatusCode(statusLine: String): Int =
        HTTP_STATUS.matchEntire(statusLine.trim())?.groupValues?.get(1)?.toInt()
            ?: throw IllegalStateException("Invalid HTTP response")

    private fun readStatusLine(input: InputStream): String {
        val line = StringBuilder()
        while (true) {
            val byte = input.read()
            if (byte == -1 || byte == '\n'.code) break
            if (byte != '\r'.code) {
                check(line.length < 512) { "HTTP status line too long" }
                line.append(byte.toChar())
            }
        }
        return line.toString()
    }

    fun upload(url: String, username: String, password: String, text: String, userAgent: String = "") {
        val connection = open(url, "PUT", username, password, userAgent)
        try {
            val bytes = text.toByteArray(StandardCharsets.UTF_8)
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(bytes) }
            val code = connection.responseCode
            checkSuccess(code)
        } finally {
            connection.disconnect()
        }
    }

    fun download(url: String, username: String, password: String, userAgent: String = ""): String {
        val connection = open(url, "GET", username, password, userAgent)
        try {
            val code = connection.responseCode
            checkSuccess(code)
            return connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(
        url: String, method: String, username: String, password: String, userAgent: String
    ): HttpURLConnection {
        val target = WebDavUrl.requireHttpUrl(url)
        return (URL(target).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10000
            readTimeout = 15000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("Connection", "close")
            if (userAgent.isNotBlank()) setRequestProperty("User-Agent", userAgent)
            if (username.isNotEmpty()) {
                val token = Base64.encodeToString(
                    "$username:$password".toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP
                )
                setRequestProperty("Authorization", "Basic $token")
            }
        }
    }

    private fun checkSuccess(code: Int) {
        check(code in 200..299) {
            if (code in 300..399) "WebDAV redirects are not allowed; use the final URL (HTTP $code)"
            else "HTTP $code"
        }
    }
}
