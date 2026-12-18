package com.example.data.network

import java.net.InetAddress
import java.net.URI

object SafeUrlValidator {
  const val DEFAULT_BASE_URL = "https://www.037-hddmovies.com/"

  fun normalizeBaseUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return DEFAULT_BASE_URL
    val withScheme =
      if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        trimmed.replaceFirst("http://", "https://", ignoreCase = true)
      } else {
        "https://$trimmed"
      }
    val candidate = if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    return if (isSafeExternalUrl(candidate)) candidate else DEFAULT_BASE_URL
  }

  fun resolveUrl(baseUrl: String, rawHref: String?): String? {
    if (rawHref.isNullOrBlank()) return null
    val cleaned = rawHref.trim()
    if (
      cleaned.startsWith("#") ||
        cleaned.startsWith("javascript:", ignoreCase = true) ||
        cleaned.startsWith("data:", ignoreCase = true) ||
        cleaned.startsWith("mailto:", ignoreCase = true) ||
        cleaned.startsWith("tel:", ignoreCase = true) ||
        cleaned.startsWith("file:", ignoreCase = true) ||
        cleaned.startsWith("intent:", ignoreCase = true)
    ) {
      return null
    }
    return try {
      val resolved =
        when {
          cleaned.startsWith("//") -> "https:$cleaned"
          cleaned.startsWith("http://", ignoreCase = true) ||
            cleaned.startsWith("https://", ignoreCase = true) -> cleaned
          else -> URI(baseUrl).resolve(cleaned).toString()
        }
      if (isSafeExternalUrl(resolved)) resolved else null
    } catch (_: Exception) {
      null
    }
  }

  fun isSafeExternalUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    return try {
      val uri = URI(url.trim())
      val scheme = uri.scheme?.lowercase() ?: return false
      if (scheme != "https" && scheme != "http") return false
      val host = uri.host?.lowercase()?.trim() ?: return false
      if (host.isEmpty()) return false
      if (
        host == "localhost" ||
          host.endsWith(".local") ||
          host.endsWith(".internal") ||
          host == "0.0.0.0" ||
          host == "::1" ||
          host.startsWith("127.") ||
          host.startsWith("10.") ||
          host.startsWith("192.168.") ||
          host.startsWith("169.254.")
      ) {
        return false
      }
      if (isPrivate172(host)) return false
      // Reject raw IPv4 loopback/link-local/private if literal IP is passed
      if (host.all { it.isDigit() || it == '.' }) {
        val address = InetAddress.getByName(host)
        if (
          address.isLoopbackAddress ||
            address.isSiteLocalAddress ||
            address.isLinkLocalAddress ||
            address.isAnyLocalAddress
        ) {
          return false
        }
      }
      true
    } catch (_: Exception) {
      false
    }
  }

  private fun isPrivate172(host: String): Boolean {
    if (!host.startsWith("172.")) return false
    val parts = host.split(".")
    val second = parts.getOrNull(1)?.toIntOrNull() ?: return false
    return second in 16..31
  }

  fun extractHost(url: String?): String {
    if (url.isNullOrBlank()) return ""
    return try {
      URI(url).host?.lowercase()?.removePrefix("www.") ?: ""
    } catch (_: Exception) {
      ""
    }
  }
}
