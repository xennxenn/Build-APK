package com.example.data.network

import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Loopback-only (127.0.0.1) HTTP stream proxy that injects required Referer, User-Agent,
 * Origin, and Cookie headers and rewrites HLS (.m3u8) segment URIs so external players
 * like VLC and MX Player can play protected streams without 403 Forbidden errors.
 *
 * Security hardening:
 * - Binds strictly to 127.0.0.1 (unreachable from external network).
 * - Requires a cryptographically random per-process token on every request (constant-time check).
 * - Validates every upstream target URL via SafeUrlValidator to prevent SSRF.
 */
object LocalStreamProxy {
  private data class StreamSessionConfig(
    val headers: Map<String, String>,
  )

  private val running = AtomicBoolean(false)
  private val executor = Executors.newCachedThreadPool()
  private val sessionConfigs = ConcurrentHashMap<String, StreamSessionConfig>()
  private val accessToken: String = generateRandomToken()

  @Volatile private var serverSocket: ServerSocket? = null
  @Volatile private var port: Int = -1
  @Volatile private var okHttpClient: OkHttpClient? = null

  private fun generateRandomToken(): String {
    val bytes = ByteArray(16)
    SecureRandom().nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it) }
  }

  @Synchronized
  fun ensureStarted(client: OkHttpClient): Int {
    okHttpClient = client
    if (running.get() && port > 0 && serverSocket?.isClosed == false) {
      return port
    }
    val socket = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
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
   * Registers an upstream direct stream URL + headers and returns a localhost proxy URL
   * suitable for VLC, MX Player, or any external Android media player.
   */
  fun createProxyUrl(
    client: OkHttpClient,
    upstreamUrl: String,
    headers: Map<String, String>,
    isHls: Boolean,
  ): String? {
    if (!SafeUrlValidator.isSafeExternalUrl(upstreamUrl)) return null
    val activePort = runCatching { ensureStarted(client) }.getOrNull() ?: return null
    val sessionId = generateRandomToken().take(12)
    sessionConfigs[sessionId] = StreamSessionConfig(headers = headers)
    // Cap stored sessions to prevent unbounded memory growth
    if (sessionConfigs.size > 32) {
      sessionConfigs.keys.take(16).forEach { sessionConfigs.remove(it) }
    }
    val encodedUrl = URLEncoder.encode(upstreamUrl, "UTF-8")
    val ext = if (isHls) "playlist.m3u8" else "video.mp4"
    return "http://127.0.0.1:$activePort/$ext?t=$accessToken&s=$sessionId&u=$encodedUrl"
  }

  private fun handleClient(socket: Socket) {
    socket.use { sock ->
      sock.soTimeout = 20_000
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
      if (method != "GET" && method != "HEAD") {
        writeError(output, 405, "Method Not Allowed")
        return
      }

      var rangeHeader: String? = null
      while (true) {
        val headerLine = reader.readLine() ?: break
        if (headerLine.isBlank()) break
        if (headerLine.startsWith("Range:", ignoreCase = true)) {
          rangeHeader = headerLine.substringAfter(":").trim()
        }
      }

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

      val client = okHttpClient ?: run {
        writeError(output, 503, "Proxy Unavailable")
        return
      }
      val config = sessionConfigs[sessionId]
      val reqBuilder = Request.Builder().url(targetUrl)
      config?.headers?.forEach { (k, v) ->
        if (v.isNotBlank()) reqBuilder.header(k, v)
      }
      if (config?.headers?.containsKey("User-Agent") != true) {
        reqBuilder.header("User-Agent", SiteScraperService.DESKTOP_USER_AGENT)
      }
      if (!rangeHeader.isNullOrBlank()) {
        reqBuilder.header("Range", rangeHeader)
      }

      runCatching {
        client.newCall(reqBuilder.build()).execute().use { upstream ->
          val statusCode = upstream.code
          val contentType = upstream.header("Content-Type") ?: "application/octet-stream"
          val isPlaylist =
            contentType.contains("mpegurl", ignoreCase = true) ||
              targetUrl.substringBefore("?").endsWith(".m3u8", ignoreCase = true)

          if (isPlaylist && upstream.isSuccessful) {
            val rawPlaylist = upstream.body?.string().orEmpty()
            val rewritten = rewriteHlsPlaylist(rawPlaylist, upstream.request.url.toString(), sessionId)
            val bytes = rewritten.toByteArray(Charsets.UTF_8)
            val headerStr =
              buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: application/vnd.apple.mpegurl\r\n")
                append("Content-Length: ${bytes.size}\r\n")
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
            val statusText = if (statusCode == 206) "Partial Content" else if (statusCode in 200..299) "OK" else "Error"
            val headerStr =
              buildString {
                append("HTTP/1.1 $statusCode $statusText\r\n")
                append("Content-Type: $contentType\r\n")
                if (!contentLength.isNullOrBlank()) append("Content-Length: $contentLength\r\n")
                if (!contentRange.isNullOrBlank()) append("Content-Range: $contentRange\r\n")
                append("Accept-Ranges: $acceptRanges\r\n")
                append("Connection: close\r\n\r\n")
              }
            output.write(headerStr.toByteArray(Charsets.UTF_8))
            if (method != "HEAD") {
              upstream.body?.byteStream()?.use { stream ->
                val buf = ByteArray(16 * 1024)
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

  private fun rewriteHlsPlaylist(playlist: String, baseUrl: String, sessionId: String): String {
    val activePort = port
    val uriAttrRegex = Regex("""URI="([^"]+)"""")
    return playlist.lines().joinToString("\n") { line ->
      val trimmed = line.trim()
      when {
        trimmed.isEmpty() -> line
        trimmed.startsWith("#") -> {
          // Rewrite URI="..." inside #EXT-X-KEY, #EXT-X-MAP, #EXT-X-MEDIA tags
          uriAttrRegex.replace(line) { match ->
            val rawUri = match.groupValues[1]
            val resolved = SafeUrlValidator.resolveUrl(baseUrl, rawUri)
            if (resolved != null && SafeUrlValidator.isSafeExternalUrl(resolved)) {
              val encoded = URLEncoder.encode(resolved, "UTF-8")
              val ext = if (resolved.contains(".m3u8", ignoreCase = true)) "sub.m3u8" else "seg.key"
              """URI="http://127.0.0.1:$activePort/$ext?t=$accessToken&s=$sessionId&u=$encoded""""
            } else {
              match.value
            }
          }
        }

        else -> {
          val resolved = SafeUrlValidator.resolveUrl(baseUrl, trimmed)
          if (resolved != null && SafeUrlValidator.isSafeExternalUrl(resolved)) {
            val encoded = URLEncoder.encode(resolved, "UTF-8")
            val ext = if (resolved.contains(".m3u8", ignoreCase = true)) "variant.m3u8" else "seg.ts"
            "http://127.0.0.1:$activePort/$ext?t=$accessToken&s=$sessionId&u=$encoded"
          } else {
            line
          }
        }
      }
    }
  }

  private fun parseQueryParams(query: String): Map<String, String> {
    if (query.isBlank()) return emptyMap()
    val map = mutableMapOf<String, String>()
    query.split("&").forEach { pair ->
      val idx = pair.indexOf('=')
      if (idx > 0) {
        val k = pair.substring(0, idx)
        val v = pair.substring(idx + 1)
        map[k] = v
      }
    }
    return map
  }

  private fun constantTimeEquals(a: String, b: String): Boolean {
    return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
  }

  private fun writeError(output: OutputStream, code: Int, message: String) {
    val body = message.toByteArray(Charsets.UTF_8)
    val resp =
      "HTTP/1.1 $code $message\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
    output.write(resp.toByteArray(Charsets.UTF_8))
    output.write(body)
    output.flush()
  }
}
