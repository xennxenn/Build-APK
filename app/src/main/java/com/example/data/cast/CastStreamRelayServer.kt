package com.example.data.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.network.AdBlocker
import com.example.data.network.SafeUrlValidator
import com.example.data.network.WebSessionBridge
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * High-throughput LAN HTTP relay server for Google Cast / Chromecast receivers.
 *
 * Why this exists:
 * Chromecast's Default Media Receiver enforces strict browser CORS (Access-Control-Allow-Origin: *)
 * and cannot attach custom Referer/Origin/Cookie headers required by many movie/HLS streaming CDNs.
 * Routing protected streams through this LAN relay adds CORS headers, injects upstream headers,
 * rewrites HLS (.m3u8) playlists, and streams 64KB chunks with TCP_NODELAY + HTTP Range support.
 *
 * Security hardening:
 * - Only runs while a Chromecast session is active; stops immediately on disconnect.
 * - Accepts connections strictly from private RFC1918 LAN / loopback addresses.
 * - Requires a cryptographically random per-session token (constant-time comparison).
 * - Validates every upstream URL with SafeUrlValidator to prevent SSRF.
 */
object CastStreamRelayServer {
  private data class RelaySessionConfig(
    val headers: Map<String, String>,
    val lanHost: String,
  )

  private val running = AtomicBoolean(false)
  private val executor =
    Executors.newCachedThreadPool { runnable ->
      Thread(runnable, "DooTV-CastRelay").apply { isDaemon = true }
    }
  private val sessionConfigs = ConcurrentHashMap<String, RelaySessionConfig>()

  @Volatile private var accessToken: String = generateRandomToken()
  @Volatile private var serverSocket: ServerSocket? = null
  @Volatile private var port: Int = -1
  @Volatile private var okHttpClient: OkHttpClient? = null

  private fun generateRandomToken(): String {
    val bytes = ByteArray(16)
    SecureRandom().nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it) }
  }

  /**
   * Checks whether a stream can be loaded directly by the Chromecast TV without the phone relay
   * (no custom Referer/Cookie headers AND upstream server responds with permissive CORS).
   */
  suspend fun canCastDirectly(
    client: OkHttpClient,
    upstreamUrl: String,
    headers: Map<String, String>,
  ): Boolean =
    withContext(Dispatchers.IO) {
      if (!SafeUrlValidator.isSafeExternalUrl(upstreamUrl)) return@withContext false
      val hasAuthOrRefererHeaders =
        headers.entries.any { (k, v) ->
          v.isNotBlank() &&
            (k.equals("Referer", ignoreCase = true) ||
              k.equals("Cookie", ignoreCase = true) ||
              k.equals("Authorization", ignoreCase = true) ||
              k.equals("Origin", ignoreCase = true))
        }
      if (hasAuthOrRefererHeaders) return@withContext false

      runCatching {
        val probeReq =
          Request.Builder()
            .url(upstreamUrl)
            .header("Origin", "https://www.gstatic.com")
            .header("Range", "bytes=0-1023")
            .get()
            .build()
        client.newCall(probeReq).execute().use { resp ->
          if (!resp.isSuccessful && resp.code != 206) return@use false
          val cors = resp.header("Access-Control-Allow-Origin")?.trim().orEmpty()
          // MP4 can often play without CORS on Cast, whereas HLS (.m3u8) strictly requires CORS '*'
          val isHls =
            AdBlocker.isHlsUrl(upstreamUrl) ||
              resp.header("Content-Type").orEmpty().contains("mpegurl", ignoreCase = true)
          if (isHls) {
            cors == "*" || cors.equals("https://www.gstatic.com", ignoreCase = true)
          } else {
            true
          }
        }
      }.getOrDefault(false)
    }

  enum class LanEndpointKind(val label: String) {
    WIFI("Wi-Fi / LAN"),
    HOTSPOT("Hotspot แชร์เน็ต"),
    TAILSCALE_VPN("Tailscale / VPN"),
    OTHER("เครือข่ายภายใน"),
  }

  data class LanEndpoint(
    val ip: String,
    val label: String,
    val kind: LanEndpointKind,
  )

  data class RelaySessionResult(
    val streamUrl: String,
    val ipadWebUrl: String,
    val vlcCallbackUrl: String,
    val lanIp: String,
    val port: Int,
  )

  fun buildVlcCallbackUrl(streamUrl: String): String {
    val encoded = URLEncoder.encode(streamUrl, "UTF-8")
    return "vlc-x-callback://x-callback-url/stream?url=$encoded"
  }

  /**
   * Probes whether iPad VLC (which does NOT enforce browser CORS) can play the stream directly
   * over ANY network (4G/5G to 4G/5G or 5G to Wi-Fi) without custom Referer/Cookie headers.
   */
  suspend fun canPlayDirectlyInVlc(
    client: OkHttpClient,
    upstreamUrl: String,
    isHls: Boolean,
  ): Boolean =
    withContext(Dispatchers.IO) {
      if (!SafeUrlValidator.isSafeExternalUrl(upstreamUrl)) return@withContext false
      runCatching {
        val reqBuilder =
          Request.Builder()
            .url(upstreamUrl)
            .header("User-Agent", "VLC/3.0.18 LibVLC/3.0.18")
            .get()
        // Never send Range on HLS .m3u8 manifests because many CDNs reject partial playlist fetches
        if (!isHls && !AdBlocker.isHlsUrl(upstreamUrl)) {
          reqBuilder.header("Range", "bytes=0-1023")
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
          if (!resp.isSuccessful && resp.code != 206) return@use false
          val contentType = resp.header("Content-Type").orEmpty().lowercase()
          if (contentType.contains("text/html")) return@use false
          if (isHls || AdBlocker.isHlsUrl(upstreamUrl) || contentType.contains("mpegurl")) {
            val snippet =
              runCatching {
                resp.body?.source()?.let { src ->
                  src.request(512)
                  src.buffer.clone().readUtf8(minOf(512L, src.buffer.size))
                }.orEmpty()
              }.getOrDefault("")
            snippet.contains("#EXTM3U", ignoreCase = true) || contentType.contains("mpegurl")
          } else {
            true
          }
        }
      }.getOrDefault(false)
    }

  /**
   * Returns all reachable private LAN, Hotspot, and Tailscale/VPN IPv4 addresses on this device,
   * ordered by reliability for iPad / Chromecast connections.
   */
  fun getReachableLanEndpoints(context: Context): List<LanEndpoint> {
    val found = linkedMapOf<String, Pair<Int, LanEndpoint>>()

    fun addCandidate(priority: Int, ip: String, kind: LanEndpointKind) {
      val existing = found[ip]
      if (existing == null || priority < existing.first) {
        found[ip] = priority to LanEndpoint(ip = ip, label = kind.label, kind = kind)
      }
    }

    // 1. Active Wi-Fi or Ethernet via ConnectivityManager
    runCatching {
      val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
      val activeNet = cm?.activeNetwork
      val caps = cm?.getNetworkCapabilities(activeNet)
      val isLanTransport =
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
          caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
      if (activeNet != null && isLanTransport) {
        val linkProps = cm.getLinkProperties(activeNet)
        linkProps?.linkAddresses
          ?.mapNotNull { it.address as? Inet4Address }
          ?.forEach { addr ->
            val host = addr.hostAddress ?: return@forEach
            if (!addr.isLoopbackAddress && (addr.isSiteLocalAddress || isTailscaleCgnatIpv4(addr))) {
              addCandidate(0, host, LanEndpointKind.WIFI)
            }
          }
      }
    }

    // 2. Scan all UP NetworkInterfaces (captures Wi-Fi, Android Mobile Hotspot ap0/swlan0, and Tailscale tun0!)
    runCatching {
      val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
      while (interfaces.hasMoreElements()) {
        val iface = interfaces.nextElement()
        if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
        val name = iface.name.lowercase()
        val addrs = iface.inetAddresses
        while (addrs.hasMoreElements()) {
          val addr = addrs.nextElement()
          if (addr !is Inet4Address || addr.isLoopbackAddress) continue
          val host = addr.hostAddress ?: continue
          val isTailscale = isTailscaleCgnatIpv4(addr)
          if (!addr.isSiteLocalAddress && !isTailscale) continue

          val (priority, kind) =
            when {
              name.startsWith("wlan") || name.startsWith("wifi") -> 1 to LanEndpointKind.WIFI
              name.startsWith("eth") || name.startsWith("en") -> 2 to LanEndpointKind.WIFI
              name.startsWith("ap") ||
                name.startsWith("swlan") ||
                name.startsWith("softap") ||
                name.startsWith("rndis") -> 3 to LanEndpointKind.HOTSPOT
              isTailscale ||
                name.startsWith("tun") ||
                name.startsWith("wg") ||
                name.startsWith("tailscale") ||
                name.startsWith("zt") -> 4 to LanEndpointKind.TAILSCALE_VPN
              else -> 5 to LanEndpointKind.OTHER
            }
          addCandidate(priority, host, kind)
        }
      }
    }

    return found.values.sortedBy { it.first }.map { it.second }
  }

  /**
   * Detects the phone's best active Wi-Fi / Hotspot / Tailscale IPv4 address.
   */
  fun getDeviceLanIpv4(context: Context): String? {
    return getReachableLanEndpoints(context).firstOrNull()?.ip
  }

  @Synchronized
  private fun ensureStarted(client: OkHttpClient): Int {
    okHttpClient = client
    if (running.get() && port > 0 && serverSocket?.isClosed == false) {
      return port
    }
    accessToken = generateRandomToken()
    val socket =
      ServerSocket(0, 64, InetAddress.getByName("0.0.0.0")).apply {
        reuseAddress = true
      }
    serverSocket = socket
    port = socket.localPort
    running.set(true)

    executor.execute {
      while (running.get() && !socket.isClosed) {
        val clientSocket = runCatching { socket.accept() }.getOrNull() ?: break
        executor.execute { handleClient(clientSocket) }
      }
    }
    return port
  }

  /**
   * Registers an upstream video/HLS stream and returns a LAN URL reachable by Chromecast on the same Wi-Fi.
   */
  fun createRelayUrl(
    context: Context,
    client: OkHttpClient,
    upstreamUrl: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): String? {
    return createRelaySession(
      context = context,
      client = client,
      upstreamUrl = upstreamUrl,
      headers = headers,
      isHls = isHls,
    )?.streamUrl
  }

  /**
   * Registers an upstream video/HLS stream and returns all endpoints needed for iPad VLC & Safari
   * (direct LAN stream URL, 1-tap vlc-x-callback URL, and an iPad Safari launcher page).
   */
  fun createRelaySession(
    context: Context,
    client: OkHttpClient,
    upstreamUrl: String,
    headers: Map<String, String>,
    isHls: Boolean,
    preferredLanIp: String? = null,
    title: String = "DooTV",
  ): RelaySessionResult? {
    if (!SafeUrlValidator.isSafeExternalUrl(upstreamUrl)) return null
    val lanIp = preferredLanIp?.takeIf { it.isNotBlank() } ?: getDeviceLanIpv4(context) ?: return null
    val activePort = runCatching { ensureStarted(client) }.getOrNull() ?: return null
    val sessionId = generateRandomToken().take(12)
    sessionConfigs[sessionId] = RelaySessionConfig(headers = headers, lanHost = lanIp)
    if (sessionConfigs.size > 24) {
      sessionConfigs.keys.take(12).forEach { sessionConfigs.remove(it) }
    }
    val encodedUrl = URLEncoder.encode(upstreamUrl, "UTF-8")
    val encodedTitle = URLEncoder.encode(title.take(80), "UTF-8")
    val ext = if (isHls) "playlist.m3u8" else "video.mp4"
    val streamUrl = "http://$lanIp:$activePort/$ext?t=$accessToken&s=$sessionId&u=$encodedUrl"
    val ipadWebUrl =
      "http://$lanIp:$activePort/ipad?t=$accessToken&s=$sessionId&u=$encodedUrl&m=${if (isHls) "1" else "0"}&title=$encodedTitle"
    return RelaySessionResult(
      streamUrl = streamUrl,
      ipadWebUrl = ipadWebUrl,
      vlcCallbackUrl = buildVlcCallbackUrl(streamUrl),
      lanIp = lanIp,
      port = activePort,
    )
  }

  @Synchronized
  fun stop() {
    running.set(false)
    runCatching { serverSocket?.close() }
    serverSocket = null
    port = -1
    sessionConfigs.clear()
  }

  private fun isTailscaleCgnatIpv4(address: InetAddress?): Boolean {
    if (address !is Inet4Address) return false
    val bytes = address.address
    if (bytes.size != 4) return false
    val b0 = bytes[0].toInt() and 0xFF
    val b1 = bytes[1].toInt() and 0xFF
    return b0 == 100 && b1 in 64..127
  }

  private fun isPrivateLanAddress(address: InetAddress?): Boolean {
    if (address == null) return false
    return address.isLoopbackAddress ||
      address.isSiteLocalAddress ||
      address.isLinkLocalAddress ||
      isTailscaleCgnatIpv4(address)
  }

  private fun handleClient(socket: Socket) {
    socket.use { sock ->
      if (!isPrivateLanAddress(sock.inetAddress)) {
        return
      }
      sock.tcpNoDelay = true
      sock.soTimeout = 30_000
      val input = BufferedInputStream(sock.getInputStream())
      val output = sock.getOutputStream()
      val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))

      val requestLine = reader.readLine() ?: return
      val parts = requestLine.split(" ")
      if (parts.size < 2) {
        writeError(output, 400, "Bad Request")
        return
      }
      val method = parts[0].uppercase()

      var rangeHeader: String? = null
      while (true) {
        val headerLine = reader.readLine() ?: break
        if (headerLine.isBlank()) break
        if (headerLine.startsWith("Range:", ignoreCase = true)) {
          rangeHeader = headerLine.substringAfter(":").trim()
        }
      }

      // Chromecast receiver sends CORS preflight OPTIONS requests before range/segment fetches
      if (method == "OPTIONS") {
        val corsPreflight =
          buildString {
            append("HTTP/1.1 204 No Content\r\n")
            append(corsHeadersBlock())
            append("Content-Length: 0\r\n")
            append("Connection: close\r\n\r\n")
          }
        output.write(corsPreflight.toByteArray(Charsets.UTF_8))
        output.flush()
        return
      }

      if (method != "GET" && method != "HEAD") {
        writeError(output, 405, "Method Not Allowed")
        return
      }

      val path = parts[1].substringBefore("?")
      val query = parts[1].substringAfter("?", "")
      val params = parseQueryParams(query)
      val providedToken = params["t"].orEmpty()
      val sessionId = params["s"].orEmpty()
      val targetUrl = params["u"]?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }.orEmpty()

      if (!constantTimeEquals(providedToken, accessToken)) {
        writeError(output, 403, "Forbidden")
        return
      }
      if (!SafeUrlValidator.isSafeExternalUrl(targetUrl)) {
        writeError(output, 400, "Invalid Target")
        return
      }

      val config = sessionConfigs[sessionId]
      val lanHost = config?.lanHost ?: sock.localAddress?.hostAddress ?: "127.0.0.1"

      // Dedicated iPad Safari / VLC 1-Tap Launcher Page
      if (path == "/ipad") {
        val isHlsFlag = params["m"] != "0"
        val rawTitle = params["title"]?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }.orEmpty().ifBlank { "DooTV" }
        val encodedU = URLEncoder.encode(targetUrl, "UTF-8")
        val ext = if (isHlsFlag) "playlist.m3u8" else "video.mp4"
        val streamUrl = "http://$lanHost:$port/$ext?t=$accessToken&s=$sessionId&u=$encodedU"
        val vlcHref = buildVlcCallbackUrl(streamUrl)
        writeIpadLauncherHtml(
          output = output,
          headOnly = method == "HEAD",
          title = rawTitle,
          streamUrl = streamUrl,
          vlcHref = vlcHref,
        )
        return
      }

      val client = okHttpClient ?: run {
        writeError(output, 503, "Relay Unavailable")
        return
      }

      val reqBuilder = Request.Builder().url(targetUrl)
      config?.headers?.forEach { (k, v) ->
        if (v.isNotBlank()) reqBuilder.header(k, v)
      }
      if (config?.headers?.keys?.none { it.equals("User-Agent", ignoreCase = true) } != false) {
        reqBuilder.header("User-Agent", WebSessionBridge.getEffectiveUserAgent())
      }
      if (!rangeHeader.isNullOrBlank()) {
        reqBuilder.header("Range", rangeHeader)
      }

      runCatching {
        client.newCall(reqBuilder.build()).execute().use { upstream ->
          val statusCode = upstream.code
          val contentType = upstream.header("Content-Type") ?: inferContentType(targetUrl)
          val isPlaylist =
            contentType.contains("mpegurl", ignoreCase = true) ||
              AdBlocker.isHlsUrl(targetUrl)

          if (isPlaylist && upstream.isSuccessful) {
            val rawPlaylist = upstream.body?.string().orEmpty()
            val rewritten =
              rewriteHlsPlaylist(
                playlist = rawPlaylist,
                baseUrl = upstream.request.url.toString(),
                sessionId = sessionId,
                lanHost = lanHost,
              )
            val bytes = rewritten.toByteArray(Charsets.UTF_8)
            val headerStr =
              buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: application/vnd.apple.mpegurl\r\n")
                append("Content-Length: ${bytes.size}\r\n")
                append("Cache-Control: no-cache\r\n")
                append(corsHeadersBlock())
                append("Connection: close\r\n\r\n")
              }
            output.write(headerStr.toByteArray(Charsets.UTF_8))
            if (method != "HEAD") {
              output.write(bytes)
            }
            output.flush()
          } else {
            val contentLength = upstream.header("Content-Length")
            val contentRange = upstream.header("Content-Range")
            val acceptRanges = upstream.header("Accept-Ranges") ?: "bytes"
            val statusText =
              when {
                statusCode == 206 -> "Partial Content"
                statusCode in 200..299 -> "OK"
                else -> "Error"
              }
            val headerStr =
              buildString {
                append("HTTP/1.1 $statusCode $statusText\r\n")
                append("Content-Type: $contentType\r\n")
                if (!contentLength.isNullOrBlank()) append("Content-Length: $contentLength\r\n")
                if (!contentRange.isNullOrBlank()) append("Content-Range: $contentRange\r\n")
                append("Accept-Ranges: $acceptRanges\r\n")
                append(corsHeadersBlock())
                append("Connection: close\r\n\r\n")
              }
            output.write(headerStr.toByteArray(Charsets.UTF_8))
            if (method != "HEAD") {
              upstream.body?.byteStream()?.use { stream ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                  val read = stream.read(buf)
                  if (read == -1) break
                  output.write(buf, 0, read)
                }
              }
            }
            output.flush()
          }
        }
      }.onFailure {
        runCatching { writeError(output, 502, "Bad Gateway") }
      }
    }
  }

  private fun rewriteHlsPlaylist(
    playlist: String,
    baseUrl: String,
    sessionId: String,
    lanHost: String,
  ): String {
    val activePort = port
    val uriAttrRegex = Regex("""URI="([^"]+)"""")
    return playlist.lines().joinToString("\n") { line ->
      val trimmed = line.trim()
      when {
        trimmed.isEmpty() -> line
        trimmed.startsWith("#") -> {
          uriAttrRegex.replace(line) { match ->
            val rawUri = match.groupValues[1]
            val resolved = SafeUrlValidator.resolveUrl(baseUrl, rawUri)
            if (resolved != null && SafeUrlValidator.isSafeExternalUrl(resolved)) {
              val encoded = URLEncoder.encode(resolved, "UTF-8")
              val ext = if (resolved.contains(".m3u8", ignoreCase = true)) "sub.m3u8" else "seg.key"
              """URI="http://$lanHost:$activePort/$ext?t=$accessToken&s=$sessionId&u=$encoded""""
            } else {
              match.value
            }
          }
        }

        else -> {
          val resolved = SafeUrlValidator.resolveUrl(baseUrl, trimmed)
          if (resolved != null && SafeUrlValidator.isSafeExternalUrl(resolved)) {
            val encoded = URLEncoder.encode(resolved, "UTF-8")
            val ext =
              when {
                resolved.contains(".m3u8", ignoreCase = true) -> "variant.m3u8"
                resolved.contains(".m4s", ignoreCase = true) -> "seg.m4s"
                resolved.contains(".mp4", ignoreCase = true) -> "seg.mp4"
                else -> "seg.ts"
              }
            "http://$lanHost:$activePort/$ext?t=$accessToken&s=$sessionId&u=$encoded"
          } else {
            line
          }
        }
      }
    }
  }

  private fun inferContentType(url: String): String {
    val lower = url.lowercase()
    return when {
      lower.contains(".m3u8") -> "application/vnd.apple.mpegurl"
      lower.contains(".mp4") || lower.contains(".m4s") -> "video/mp4"
      lower.contains(".ts") -> "video/mp2t"
      lower.contains(".webm") -> "video/webm"
      else -> "application/octet-stream"
    }
  }

  private fun corsHeadersBlock(): String =
    "Access-Control-Allow-Origin: *\r\n" +
      "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n" +
      "Access-Control-Allow-Headers: Range, Origin, Accept, Content-Type, X-Requested-With\r\n" +
      "Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\n"

  private fun parseQueryParams(query: String): Map<String, String> {
    if (query.isBlank()) return emptyMap()
    val map = mutableMapOf<String, String>()
    query.split("&").forEach { pair ->
      val idx = pair.indexOf('=')
      if (idx > 0) {
        map[pair.substring(0, idx)] = pair.substring(idx + 1)
      }
    }
    return map
  }

  private fun constantTimeEquals(a: String, b: String): Boolean {
    return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
  }

  private fun escapeHtml(raw: String): String =
    raw
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")
      .replace("'", "&#39;")

  private fun writeIpadLauncherHtml(
    output: OutputStream,
    headOnly: Boolean,
    title: String,
    streamUrl: String,
    vlcHref: String,
  ) {
    val safeTitle = escapeHtml(title)
    val safeStream = escapeHtml(streamUrl)
    val safeVlc = escapeHtml(vlcHref)
    val html =
      """
      <!DOCTYPE html>
      <html lang="th">
      <head>
        <meta charset="utf-8" />
        <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover" />
        <title>$safeTitle • DooTV iPad Cast</title>
        <style>
          body{margin:0;background:#0b0d12;color:#f5f7fb;font-family:-apple-system,BlinkMacSystemFont,sans-serif;display:flex;min-height:100vh;align-items:center;justify-content:center;padding:20px;box-sizing:border-box}
          .card{width:100%;max-width:720px;background:#141823;border:1px solid #262d3f;border-radius:20px;padding:20px;box-shadow:0 20px 50px rgba(0,0,0,.5)}
          h1{font-size:20px;margin:0 0 8px;line-height:1.35}
          p{font-size:14px;color:#9aa4b8;margin:0 0 16px}
          video{width:100%;border-radius:14px;background:#000;max-height:56vh;margin-bottom:16px}
          .actions{display:flex;flex-wrap:wrap;gap:10px}
          .btn{display:inline-flex;align-items:center;justify-content:center;padding:13px 18px;border-radius:12px;font-weight:700;font-size:15px;text-decoration:none;border:0;cursor:pointer;flex:1;min-width:190px}
          .btn-vlc{background:#ff8800;color:#111}
          .btn-copy{background:#232a3b;color:#f5f7fb}
          .url{margin-top:14px;padding:10px 12px;background:#0c0f16;border-radius:10px;font-size:12px;color:#7f8aa3;word-break:break-all}
        </style>
      </head>
      <body>
        <div class="card">
          <h1>$safeTitle</h1>
          <p>พร้อมสตรีมจาก Android ไปยัง iPad • กดปุ่มด้านล่างเพื่อเปิดด้วย VLC หรือเล่นผ่าน Safari / AirPlay ได้ทันที</p>
          <video controls autoplay playsinline src="$safeStream"></video>
          <div class="actions">
            <a class="btn btn-vlc" href="$safeVlc">เปิดเล่นด้วย VLC บน iPad</a>
            <button class="btn btn-copy" onclick="navigator.clipboard&&navigator.clipboard.writeText('$safeStream');this.textContent='คัดลอกลิงก์แล้ว ✓';">คัดลอกลิงก์เข้า VLC</button>
          </div>
          <div class="url">$safeStream</div>
        </div>
      </body>
      </html>
      """.trimIndent()
    val bytes = html.toByteArray(Charsets.UTF_8)
    val resp =
      buildString {
        append("HTTP/1.1 200 OK\r\n")
        append("Content-Type: text/html; charset=utf-8\r\n")
        append("Content-Length: ${bytes.size}\r\n")
        append("Cache-Control: no-cache\r\n")
        append(corsHeadersBlock())
        append("Connection: close\r\n\r\n")
      }
    output.write(resp.toByteArray(Charsets.UTF_8))
    if (!headOnly) {
      output.write(bytes)
    }
    output.flush()
  }

  private fun writeError(output: OutputStream, code: Int, message: String) {
    val body = message.toByteArray(Charsets.UTF_8)
    val resp =
      buildString {
        append("HTTP/1.1 $code $message\r\n")
        append("Content-Type: text/plain\r\n")
        append("Content-Length: ${body.size}\r\n")
        append(corsHeadersBlock())
        append("Connection: close\r\n\r\n")
      }
    output.write(resp.toByteArray(Charsets.UTF_8))
    output.write(body)
    output.flush()
  }
}
