package com.aistra.hail.utils

import android.util.Base64
import java.net.URL
import java.nio.charset.StandardCharsets
import javax.net.ssl.HttpsURLConnection

object HWebDav {
    const val ZOTERO8_USER_AGENT = "Zotero/8.0"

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
    ): HttpsURLConnection {
        val target = WebDavUrl.requireHttps(url)
        return (URL(target).openConnection() as HttpsURLConnection).apply {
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
            if (code in 300..399) "WebDAV redirects are not allowed; use the final HTTPS URL (HTTP $code)"
            else "HTTP $code"
        }
    }
}
