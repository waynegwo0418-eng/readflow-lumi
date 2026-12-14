package com.huangder.lumibooks.util

import java.net.URI

object OnlineFontUrlValidator {
    private val ipv4Regex = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    private val catalogAllowedExactHosts = setOf(
        "raw.githubusercontent.com",
        "cdn.jsdelivr.net",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "moon-store.ankio.net",
        "assets.ankio.net"
    )

    fun validateHttpsUrl(rawUrl: String): Result<URI> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("请输入字体链接"))
        }
        val uri = runCatching { URI(trimmed) }.getOrElse {
            return Result.failure(IllegalArgumentException("链接格式无效"))
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("仅支持 https:// 安全链接"))
        }
        val rawHost = uri.host?.trim()?.lowercase()
            ?: return Result.failure(IllegalArgumentException("链接缺少主机名"))
        val host = rawHost.removePrefix("[").removeSuffix("]")
        if (host.isEmpty() || isDisallowedHost(host)) {
            return Result.failure(IllegalArgumentException("不支持局域网或本地地址"))
        }
        return Result.success(uri)
    }

    fun isCatalogTrustedHost(host: String): Boolean {
        val normalized = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        return normalized in catalogAllowedExactHosts ||
            normalized.endsWith(".githubusercontent.com")
    }

    private fun isDisallowedHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) {
            return true
        }
        if (host == "::1" || host == "::" || host.startsWith("fe80:") ||
            host.startsWith("fc") || host.startsWith("fd")
        ) {
            return true
        }
        val ipv4Match = ipv4Regex.matchEntire(host) ?: return false
        val octets = ipv4Match.groupValues.drop(1).map { it.toIntOrNull() ?: return true }
        if (octets.any { it !in 0..255 }) return true
        val (a, b, _, _) = octets
        return when {
            a == 0 -> true
            a == 10 -> true
            a == 127 -> true
            a == 169 && b == 254 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            else -> false
        }
    }
}
