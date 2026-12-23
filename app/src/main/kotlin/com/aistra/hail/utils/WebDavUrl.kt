package com.aistra.hail.utils

import java.net.URI

object WebDavUrl {
    fun isValid(value: String): Boolean = runCatching { requireHttps(value) }.isSuccess

    fun requireHttps(value: String): String {
        val url = value.trim()
        require(url.isNotEmpty())
        require(url.none(Char::isISOControl))
        val uri = runCatching { URI(url) }.getOrElse {
            throw IllegalArgumentException("Invalid WebDAV URL", it)
        }
        require(uri.scheme.equals("https", ignoreCase = true)) { "WebDAV requires HTTPS" }
        require(!uri.host.isNullOrBlank()) { "WebDAV URL has no host" }
        require(uri.rawUserInfo == null) { "WebDAV URL must not contain credentials" }
        require(uri.fragment == null) { "WebDAV URL must not contain a fragment" }
        return url
    }
}
