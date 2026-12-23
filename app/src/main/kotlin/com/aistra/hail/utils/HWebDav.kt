package com.aistra.hail.utils

import android.util.Base64
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

object HWebDav {
    fun upload(url: String, username: String, password: String, text: String) {
        val connection = open(url, "PUT", username, password)
        try {
            val bytes = text.toByteArray(StandardCharsets.UTF_8)
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(bytes) }
            val code = connection.responseCode
            check(code in 200..299) { "HTTP $code" }
        } finally {
            connection.disconnect()
        }
    }

    fun download(url: String, username: String, password: String): String {
        val connection = open(url, "GET", username, password)
        try {
            val code = connection.responseCode
            check(code in 200..299) { "HTTP $code" }
            return connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(
        url: String, method: String, username: String, password: String
    ): HttpURLConnection {
        require(url.startsWith("http://") || url.startsWith("https://")) { "Invalid WebDAV URL" }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10000
            readTimeout = 15000
            setRequestProperty("Connection", "close")
            if (username.isNotEmpty()) {
                val token = Base64.encodeToString(
                    "$username:$password".toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP
                )
                setRequestProperty("Authorization", "Basic $token")
            }
        }
    }
}
