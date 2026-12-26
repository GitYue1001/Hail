package com.aistra.hail.utils

import java.net.URI

object WebDavUrl {
    const val DEFAULT_FILE_NAME = "hail-backup.json"

    fun isValid(value: String): Boolean = runCatching { requireHttpUrl(value) }.isSuccess

    fun readable(value: String): String = runCatching {
        val uri = URI(requireHttpUrl(value))
        buildString {
            append(URI(uri.scheme, uri.authority, null, null, null))
            append(uri.path.orEmpty())
            uri.rawQuery?.let { append('?').append(it) }
        }
    }.getOrDefault(value)

    fun requireHttpUrl(value: String): String {
        val raw = value.trim()
        require(raw.isNotEmpty())
        require(raw.none(Char::isISOControl))
        val url = encodeUnsafe(raw)
        val uri = runCatching { URI(url) }.getOrElse {
            throw IllegalArgumentException("Invalid WebDAV URL", it)
        }
        val scheme = uri.scheme
        require(
            "http".equals(scheme, ignoreCase = true) || "https".equals(scheme, ignoreCase = true)
        ) { "WebDAV requires HTTP or HTTPS" }
        require(!uri.host.isNullOrBlank()) { "WebDAV URL has no host" }
        require(uri.rawUserInfo == null) { "WebDAV URL must not contain credentials" }
        require(uri.fragment == null) { "WebDAV URL must not contain a fragment" }
        return url
    }

    fun isValidFileName(value: String): Boolean {
        val name = value.trim()
        return name.isNotEmpty() && name.none {
            it.isISOControl() || it == '/' || it == '\\' || it == '?' || it == '#' || it == '%'
        } && name != "." && name != ".."
    }

    fun splitLegacyUrl(value: String): Triple<String, String, String> {
        val url = requireHttpUrl(value)
        val uri = URI(url)
        val path = uri.path.orEmpty().trimEnd('/')
        val base = URI(uri.scheme, uri.authority, null, null, null).toString() +
            (uri.rawQuery?.let { "?$it" } ?: "")
        if (path.isEmpty()) return Triple(base, "", DEFAULT_FILE_NAME)
        val lastSlash = path.lastIndexOf('/')
        val directory = if (lastSlash >= 0) path.substring(0, lastSlash) else ""
        val fileName = if (lastSlash >= 0) path.substring(lastSlash + 1) else path
        val looksLikeDirectory = uri.rawPath.orEmpty().endsWith('/') || !fileName.contains('.')
        return if (!looksLikeDirectory && isValidFileName(fileName)) {
            Triple(base, directory.trim('/'), fileName)
        } else {
            Triple(base, path.trim('/'), DEFAULT_FILE_NAME)
        }
    }

    fun buildFileUrl(server: String, directory: String, fileName: String): String {
        require(isValidFileName(fileName)) { "Invalid WebDAV file name" }
        val normalized = requireHttpUrl(server)
        val queryIndex = normalized.indexOf('?')
        val query = if (queryIndex >= 0) normalized.substring(queryIndex) else ""
        val base = (if (queryIndex >= 0) normalized.substring(0, queryIndex) else normalized).trimEnd('/')
        val encodedDir = directorySegments(directory).joinToString("/") { encodeUnsafe(it) }
        val encodedFile = encodeUnsafe(fileName.trim())
        return listOf(base, encodedDir, encodedFile).filter { it.isNotEmpty() }.joinToString("/") + query
    }

    fun buildDirectoryUrl(server: String, directory: String): String {
        val normalized = requireHttpUrl(server)
        val queryIndex = normalized.indexOf('?')
        val query = if (queryIndex >= 0) normalized.substring(queryIndex) else ""
        val base = (if (queryIndex >= 0) normalized.substring(0, queryIndex) else normalized).trimEnd('/')
        val encodedDirs = directorySegments(directory).map(::encodeUnsafe)
        return (listOf(base) + encodedDirs).joinToString("/") + query
    }

    fun buildDirectorySteps(server: String, directory: String): List<String> {
        requireHttpUrl(server)
        val segments = directorySegments(directory)
        return segments.indices.map { index ->
            buildDirectoryUrl(server, segments.subList(0, index + 1).joinToString("/"))
        }
    }

    private fun directorySegments(directory: String): List<String> {
        val dir = directory.trim().trim('/')
        require(dir.none { it.isISOControl() || it == '?' || it == '#' }) { "Invalid WebDAV directory" }
        return dir.split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
    }

    private fun encodeUnsafe(value: String): String {
        val out = StringBuilder()
        var index = 0
        while (index < value.length) {
            val codePoint = value.codePointAt(index)
            val safe = codePoint in 0x21..0x7E &&
                (codePoint < 128 && value[index] !in "\"<>\\^`{|}")
            if (safe) {
                out.appendCodePoint(codePoint)
            } else {
                String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8).forEach { byte ->
                    val unsigned = byte.toInt() and 0xFF
                    out.append('%').append(HEX[unsigned shr 4]).append(HEX[unsigned and 0x0F])
                }
            }
            index += Character.charCount(codePoint)
        }
        return out.toString()
    }

    private const val HEX = "0123456789ABCDEF"
}
