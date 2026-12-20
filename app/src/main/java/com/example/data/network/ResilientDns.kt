package com.example.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import java.net.InetAddress
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Resilient DNS resolver for OkHttp & Media3 ExoPlayer:
 * 1. Tries Android system DNS first (zero overhead on healthy networks).
 * 2. On UnknownHostException (ISP DNS blocks, stale Wi-Fi DNS, or transient emulator DNS failures),
 *    automatically falls back to Cloudflare (1.1.1.1) and Google (8.8.8.8) DNS-over-HTTPS
 *    via direct IP literals so DoH itself cannot fail with UnknownHostException.
 */
class ResilientDns : Dns {

  private data class CachedEntry(
    val addresses: List<InetAddress>,
    val expiresAtMs: Long,
  )

  private val cache = LinkedHashMap<String, CachedEntry>(64, 0.75f, true)

  private val dohClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(3_500, TimeUnit.MILLISECONDS)
      .readTimeout(3_500, TimeUnit.MILLISECONDS)
      .writeTimeout(3_500, TimeUnit.MILLISECONDS)
      .retryOnConnectionFailure(false)
      .build()
  }

  override fun lookup(hostname: String): List<InetAddress> {
    val cleanHost = hostname.trim().lowercase()
    if (cleanHost.isEmpty()) {
      throw UnknownHostException("Empty hostname")
    }

    // Fast path for IP literals
    if (isIpLiteral(cleanHost)) {
      return listOf(InetAddress.getByName(cleanHost))
    }

    // 1. Check short TTL cache
    val now = System.currentTimeMillis()
    synchronized(cache) {
      val cached = cache[cleanHost]
      if (cached != null && cached.expiresAtMs > now && cached.addresses.isNotEmpty()) {
        return cached.addresses
      }
    }

    // 2. Try Android System DNS first
    val systemResult = runCatching { Dns.SYSTEM.lookup(cleanHost) }.getOrNull()
    if (!systemResult.isNullOrEmpty()) {
      putCache(cleanHost, systemResult)
      return systemResult
    }

    // 3. Fallback to DNS-over-HTTPS via direct IP endpoints (Cloudflare 1.1.1.1 -> Google 8.8.8.8)
    val dohAddresses =
      queryDohEndpoint("https://1.1.1.1/dns-query?name=${encodeHost(cleanHost)}&type=A")
        .ifEmpty {
          queryDohEndpoint("https://8.8.8.8/resolve?name=${encodeHost(cleanHost)}&type=A")
        }

    if (dohAddresses.isNotEmpty()) {
      Log.i(TAG, "Resolved $cleanHost via DoH fallback (${dohAddresses.size} address(es))")
      putCache(cleanHost, dohAddresses)
      return dohAddresses
    }

    throw UnknownHostException("Unable to resolve host \"$cleanHost\"")
  }

  private fun queryDohEndpoint(url: String): List<InetAddress> {
    return runCatching {
      val request =
        Request.Builder()
          .url(url)
          .header("Accept", "application/dns-json")
          .build()
      dohClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return@use emptyList()
        val body = response.body?.string().orEmpty()
        if (body.isBlank()) return@use emptyList()
        val json = JSONObject(body)
        val answers = json.optJSONArray("Answer") ?: return@use emptyList()
        val resolved = mutableListOf<InetAddress>()
        for (i in 0 until answers.length()) {
          val answer = answers.optJSONObject(i) ?: continue
          val type = answer.optInt("type", -1)
          if (type != 1 && type != 28) continue // A or AAAA records only
          val ip = answer.optString("data").trim()
          if (isIpLiteral(ip)) {
            runCatching { InetAddress.getByName(ip) }.getOrNull()?.let { resolved.add(it) }
          }
        }
        resolved.distinct()
      }
    }.getOrDefault(emptyList())
  }

  private fun putCache(host: String, addresses: List<InetAddress>) {
    synchronized(cache) {
      if (cache.size >= MAX_CACHE_ENTRIES) {
        val firstKey = cache.keys.firstOrNull()
        if (firstKey != null) cache.remove(firstKey)
      }
      cache[host] = CachedEntry(addresses, System.currentTimeMillis() + CACHE_TTL_MS)
    }
  }

  private fun encodeHost(host: String): String = URLEncoder.encode(host, "UTF-8")

  private fun isIpLiteral(value: String): Boolean =
    IPV4_REGEX.matches(value) || IPV6_REGEX.matches(value)

  private companion object {
    const val TAG = "ResilientDns"
    const val CACHE_TTL_MS = 5 * 60_000L
    const val MAX_CACHE_ENTRIES = 128
    val IPV4_REGEX = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
    val IPV6_REGEX = Regex("""^[0-9a-fA-F:]+$""")
  }
}

object NetworkStatusHelper {
  fun isNetworkAvailable(context: Context): Boolean {
    return runCatching {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return true
      val network = cm.activeNetwork ?: return false
      val capabilities = cm.getNetworkCapabilities(network) ?: return false
      capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)
  }
}
