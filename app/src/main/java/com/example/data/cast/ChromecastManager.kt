package com.example.data.cast

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManager
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.images.WebImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

data class CastDeviceItem(
  val routeId: String,
  val name: String,
  val description: String,
  val isSelected: Boolean,
)

enum class CastTransportMode(val label: String) {
  DIRECT("ส่งตรงเข้าทีวี (Direct)"),
  LAN_RELAY("รีเลย์ผ่าน Wi-Fi (CORS/Header)"),
}

data class CastUiState(
  val isCastSupported: Boolean = false,
  val isScanning: Boolean = false,
  val scanTimedOut: Boolean = false,
  val devices: List<CastDeviceItem> = emptyList(),
  val mdnsHintNames: List<String> = emptyList(),
  val isConnecting: Boolean = false,
  val isConnected: Boolean = false,
  val connectedDeviceName: String = "",
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val isLiveStream: Boolean = false,
  val currentPositionMs: Long = 0L,
  val durationMs: Long = 0L,
  val volume: Float = 1f,
  val isMuted: Boolean = false,
  val activeTitle: String = "",
  val transportMode: CastTransportMode = CastTransportMode.LAN_RELAY,
  val errorMessage: String? = null,
)

/**
 * Unified Google Cast / Chromecast controller built on CastContext + MediaRouter + RemoteMediaClient.
 *
 * Discovery fixes:
 * - Uses async CastContext.getSharedInstance(context, executor) & castContext.mergedSelector.
 * - Keeps passive CALLBACK_FLAG_REQUEST_DISCOVERY active so TVs are pre-discovered before dialog open.
 * - Acquires WifiManager.MulticastLock + runs NsdManager `_googlecast._tcp.` mDNS wake-up during active scan
 *   so Android ROMs (Samsung/Xiaomi/Oppo/Pixel) do not drop Chromecast mDNS discovery packets.
 * - Applies a clean 14-second scan window instead of spinning indefinitely.
 */
class ChromecastManager private constructor(private val appContext: Context) {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _state = MutableStateFlow(CastUiState())
  val state: StateFlow<CastUiState> = _state.asStateFlow()

  private var castContext: CastContext? = null
  private var sessionManager: SessionManager? = null
  private var mediaRouter: MediaRouter? = null
  private var routeSelector: MediaRouteSelector? = null
  private var positionPollJob: Job? = null
  private var scanPollJob: Job? = null
  private var lastLoadedUrl: String? = null
  private var activeRemoteClient: RemoteMediaClient? = null
  private var multicastLock: WifiManager.MulticastLock? = null
  private var nsdManager: NsdManager? = null
  private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
  private var isActiveScanning = false

  private val remoteClientCallback =
    object : RemoteMediaClient.Callback() {
      override fun onStatusUpdated() {
        syncRemotePlaybackState()
      }

      override fun onMetadataUpdated() {
        syncRemotePlaybackState()
      }

      override fun onSendingRemoteMediaRequest() {
        _state.update { it.copy(isBuffering = true, errorMessage = null) }
      }
    }

  private val routerCallback =
    object : MediaRouter.Callback() {
      override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
        refreshDiscoveredDevices()
      }

      override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
        refreshDiscoveredDevices()
      }

      override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
        refreshDiscoveredDevices()
      }

      override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
        refreshDiscoveredDevices()
      }

      override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
        refreshDiscoveredDevices()
      }
    }

  private val sessionListener =
    object : SessionManagerListener<CastSession> {
      override fun onSessionStarting(session: CastSession) {
        _state.update {
          it.copy(
            isConnecting = true,
            connectedDeviceName = session.castDevice?.friendlyName.orEmpty(),
            errorMessage = null,
          )
        }
      }

      override fun onSessionStarted(session: CastSession, sessionId: String) {
        attachSession(session)
      }

      override fun onSessionStartFailed(session: CastSession, error: Int) {
        Log.w(TAG, "Cast session start failed: code=$error")
        detachSession("เชื่อมต่อทีวีไม่สำเร็จ (รหัส $error) กรุณาตรวจสอบว่าโทรศัพท์และทีวีอยู่ Wi-Fi เดียวกัน")
      }

      override fun onSessionEnding(session: CastSession) {
        _state.update { it.copy(isConnecting = false) }
      }

      override fun onSessionEnded(session: CastSession, error: Int) {
        detachSession(null)
      }

      override fun onSessionResuming(session: CastSession, sessionId: String) {
        _state.update {
          it.copy(
            isConnecting = true,
            connectedDeviceName = session.castDevice?.friendlyName.orEmpty(),
          )
        }
      }

      override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
        attachSession(session)
      }

      override fun onSessionResumeFailed(session: CastSession, error: Int) {
        detachSession(null)
      }

      override fun onSessionSuspended(session: CastSession, reason: Int) {
        _state.update { it.copy(isConnecting = true) }
      }
    }

  init {
    initializeCastFramework()
  }

  private fun initializeCastFramework() {
    val mainExecutor = ContextCompat.getMainExecutor(appContext)
    runCatching {
      CastContext.getSharedInstance(appContext, mainExecutor)
        .addOnSuccessListener(mainExecutor) { ctx ->
          onCastContextReady(ctx)
        }
        .addOnFailureListener(mainExecutor) { err ->
          Log.w(TAG, "Async CastContext init failed, attempting fallback: ${err.message}")
          @Suppress("DEPRECATION")
          val fallbackCtx = runCatching { CastContext.getSharedInstance(appContext) }.getOrNull()
          if (fallbackCtx != null) {
            onCastContextReady(fallbackCtx)
          } else {
            _state.update { it.copy(isCastSupported = false) }
          }
        }
    }.onFailure { err ->
      Log.w(TAG, "Google Cast SDK unavailable on this device: ${err.message}")
      _state.update { it.copy(isCastSupported = false) }
    }
  }

  private fun onCastContextReady(ctx: CastContext) {
    runCatching {
      val mgr = ctx.sessionManager
      val router = MediaRouter.getInstance(appContext)
      val selectorBuilder =
        MediaRouteSelector.Builder()
          .addControlCategory(
            CastMediaControlIntent.categoryForCast(
              CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID
            )
          )
      ctx.mergedSelector?.let { merged ->
        selectorBuilder.addSelector(merged)
      }
      val selector = selectorBuilder.build()

      castContext = ctx
      sessionManager = mgr
      mediaRouter = router
      routeSelector = selector

      mgr.addSessionManagerListener(sessionListener, CastSession::class.java)
      // Keep passive discovery active so MediaRouter pre-populates Cast devices immediately
      router.removeCallback(routerCallback)
      router.addCallback(selector, routerCallback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)

      _state.update { it.copy(isCastSupported = true) }

      mgr.currentCastSession?.takeIf { it.isConnected }?.let { existing ->
        attachSession(existing)
      }
      refreshDiscoveredDevices()

      // If UI already requested active discovery while CastContext was initializing, start immediately
      if (isActiveScanning) {
        startDiscovery()
      }
    }.onFailure { err ->
      Log.w(TAG, "Failed to bind CastContext: ${err.message}")
      _state.update { it.copy(isCastSupported = false) }
    }
  }

  fun startDiscovery() {
    isActiveScanning = true
    val router = mediaRouter
    val selector = routeSelector
    if (router == null || selector == null) {
      _state.update { it.copy(isScanning = true, scanTimedOut = false, errorMessage = null) }
      initializeCastFramework()
      return
    }

    acquireMulticastLock()
    startMdnsWakeupScan()

    runCatching {
      router.removeCallback(routerCallback)
      router.addCallback(
        selector,
        routerCallback,
        MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN,
      )
      _state.update {
        it.copy(
          isScanning = true,
          scanTimedOut = false,
          errorMessage = null,
        )
      }
      refreshDiscoveredDevices()
    }

    // Poll MediaRouter routes for 14 seconds and stop spinning gracefully if nothing responds
    scanPollJob?.cancel()
    scanPollJob =
      scope.launch {
        repeat(14) {
          delay(1_000L)
          refreshDiscoveredDevices()
          if (_state.value.devices.isNotEmpty()) {
            _state.update { it.copy(isScanning = false, scanTimedOut = false) }
            return@launch
          }
        }
        refreshDiscoveredDevices()
        _state.update { current ->
          current.copy(
            isScanning = false,
            scanTimedOut = current.devices.isEmpty(),
          )
        }
      }
  }

  fun stopDiscovery() {
    isActiveScanning = false
    scanPollJob?.cancel()
    scanPollJob = null
    stopMdnsWakeupScan()
    releaseMulticastLock()

    val router = mediaRouter
    val selector = routeSelector
    if (router != null && selector != null) {
      runCatching {
        // Downgrade back to low-power passive discovery so Cast devices stay warm for next open
        router.removeCallback(routerCallback)
        router.addCallback(selector, routerCallback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
      }
    }
    _state.update { it.copy(isScanning = false) }
  }

  private fun acquireMulticastLock() {
    runCatching {
      if (multicastLock == null) {
        val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        multicastLock =
          wm.createMulticastLock("DooTV:CastMulticastLock").apply {
            setReferenceCounted(false)
          }
      }
      if (multicastLock?.isHeld == false) {
        multicastLock?.acquire()
      }
    }
  }

  private fun releaseMulticastLock() {
    runCatching {
      if (multicastLock?.isHeld == true) {
        multicastLock?.release()
      }
    }
  }

  private fun startMdnsWakeupScan() {
    stopMdnsWakeupScan()
    runCatching {
      val mgr = appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
      nsdManager = mgr
      val listener =
        object : NsdManager.DiscoveryListener {
          override fun onDiscoveryStarted(regType: String) {}
          override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            val cleanName = serviceInfo.serviceName.orEmpty().trim()
            if (cleanName.isNotBlank()) {
              scope.launch {
                _state.update { current ->
                  val updated = (current.mdnsHintNames + cleanName).distinct().take(6)
                  current.copy(mdnsHintNames = updated)
                }
                refreshDiscoveredDevices()
              }
            }
          }

          override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
          override fun onDiscoveryStopped(serviceType: String) {}
          override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            stopMdnsWakeupScan()
          }

          override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
      nsdDiscoveryListener = listener
      mgr.discoverServices("_googlecast._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
    }
  }

  private fun stopMdnsWakeupScan() {
    val listener = nsdDiscoveryListener ?: return
    nsdDiscoveryListener = null
    runCatching {
      nsdManager?.stopServiceDiscovery(listener)
    }
  }

  fun refreshDiscoveredDevices() {
    val router = mediaRouter ?: return
    val selector = routeSelector ?: return
    val routes =
      router.routes
        .filter { route ->
          if (route.isDefault || !route.isEnabled) return@filter false
          val matchesSelector = route.matchesSelector(selector)
          val hasCastDevice =
            runCatching { CastDevice.getFromBundle(route.extras) != null }.getOrDefault(false)
          val isRemoteCastRoute =
            route.playbackType == MediaRouter.RouteInfo.PLAYBACK_TYPE_REMOTE &&
              route.connectionState != MediaRouter.RouteInfo.CONNECTION_STATE_DISCONNECTED ||
              route.playbackType == MediaRouter.RouteInfo.PLAYBACK_TYPE_REMOTE
          matchesSelector || hasCastDevice || isRemoteCastRoute
        }
        .map { route ->
          val castDevice = runCatching { CastDevice.getFromBundle(route.extras) }.getOrNull()
          val friendlyName =
            castDevice?.friendlyName?.takeIf { it.isNotBlank() }
              ?: route.name.orEmpty().ifBlank { "Chromecast TV" }
          val desc =
            route.description.orEmpty().ifBlank {
              castDevice?.modelName.orEmpty().ifBlank { "Google Cast / Android TV" }
            }
          CastDeviceItem(
            routeId = route.id,
            name = friendlyName,
            description = desc,
            isSelected = route.isSelected,
          )
        }
        .distinctBy { it.routeId }
    _state.update { current ->
      current.copy(
        devices = routes,
        scanTimedOut = if (routes.isNotEmpty()) false else current.scanTimedOut,
      )
    }
  }

  fun connectToDevice(routeId: String) {
    val router = mediaRouter ?: return
    val target = router.routes.firstOrNull { it.id == routeId }
    if (target == null) {
      _state.update { it.copy(errorMessage = "ไม่พบอุปกรณ์ทีวีที่เลือก กรุณาสแกนใหม่") }
      return
    }
    _state.update {
      it.copy(
        isConnecting = true,
        connectedDeviceName = target.name.orEmpty(),
        errorMessage = null,
      )
    }
    runCatching {
      router.selectRoute(target)
    }.onFailure { err ->
      _state.update {
        it.copy(
          isConnecting = false,
          errorMessage = "ไม่สามารถเชื่อมต่อทีวีได้: ${err.message}",
        )
      }
    }
  }

  fun disconnect() {
    runCatching {
      sessionManager?.endCurrentSession(true)
    }
    detachSession(null)
  }

  /**
   * Loads the current movie or live TV stream onto the connected Chromecast TV.
   * Automatically checks whether Direct-to-TV is possible; otherwise starts the LAN CORS relay
   * and mediaPlayback foreground service so the video streams smoothly even with phone screen off.
   */
  fun castStream(
    title: String,
    subtitle: String,
    posterUrl: String,
    streamUrl: String,
    headers: Map<String, String>,
    isHls: Boolean,
    isLive: Boolean,
    startPositionMs: Long,
    okHttpClient: OkHttpClient,
    forceMode: CastTransportMode? = null,
  ) {
    val session = sessionManager?.currentCastSession?.takeIf { it.isConnected } ?: return
    val remoteClient = session.remoteMediaClient ?: return
    val deviceName = session.castDevice?.friendlyName.orEmpty().ifBlank { "Chromecast TV" }

    _state.update {
      it.copy(
        isBuffering = true,
        isLiveStream = isLive,
        activeTitle = title,
        errorMessage = null,
      )
    }

    scope.launch {
      val useDirect =
        when (forceMode) {
          CastTransportMode.DIRECT -> true
          CastTransportMode.LAN_RELAY -> false
          null -> CastStreamRelayServer.canCastDirectly(okHttpClient, streamUrl, headers)
        }

      val resolvedCastUrl: String
      val activeMode: CastTransportMode
      if (useDirect) {
        resolvedCastUrl = streamUrl
        activeMode = CastTransportMode.DIRECT
      } else {
        val relayUrl =
          withContext(Dispatchers.IO) {
            CastStreamRelayServer.createRelayUrl(
              context = appContext,
              client = okHttpClient,
              upstreamUrl = streamUrl,
              headers = headers,
              isHls = isHls,
            )
          }
        if (relayUrl != null) {
          resolvedCastUrl = relayUrl
          activeMode = CastTransportMode.LAN_RELAY
        } else {
          resolvedCastUrl = streamUrl
          activeMode = CastTransportMode.DIRECT
        }
      }

      lastLoadedUrl = resolvedCastUrl
      _state.update {
        it.copy(
          transportMode = activeMode,
          activeTitle = title,
          isLiveStream = isLive,
        )
      }

      // Start mediaPlayback Foreground Service + WakeLock + WifiLock so screen-off casting never drops
      CastRelayForegroundService.start(
        context = appContext,
        title = title,
        deviceName = deviceName,
      )

      val metadata =
        MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
          putString(MediaMetadata.KEY_TITLE, title)
          if (subtitle.isNotBlank()) {
            putString(MediaMetadata.KEY_SUBTITLE, subtitle)
          }
          if (posterUrl.startsWith("http", ignoreCase = true)) {
            runCatching { addImage(WebImage(Uri.parse(posterUrl))) }
          }
        }

      val contentType =
        when {
          isHls || resolvedCastUrl.contains(".m3u8", ignoreCase = true) ->
            "application/x-mpegURL"
          resolvedCastUrl.contains(".mp4", ignoreCase = true) ->
            "video/mp4"
          resolvedCastUrl.contains(".webm", ignoreCase = true) ->
            "video/webm"
          else ->
            "application/x-mpegURL"
        }

      val mediaInfo =
        MediaInfo.Builder(resolvedCastUrl)
          .setStreamType(if (isLive) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
          .setContentType(contentType)
          .setMetadata(metadata)
          .build()

      val loadRequest =
        MediaLoadRequestData.Builder()
          .setMediaInfo(mediaInfo)
          .setAutoplay(true)
          .setCurrentTime(if (isLive) 0L else startPositionMs.coerceAtLeast(0L))
          .build()

      remoteClient.load(loadRequest).setResultCallback { result ->
        if (!result.status.isSuccess) {
          Log.w(TAG, "Cast load failed: ${result.status.statusCode} ${result.status.statusMessage}")
          _state.update {
            it.copy(
              isBuffering = false,
              errorMessage =
                "ทีวีไม่สามารถเปิดสตรีมนี้ได้ (${result.status.statusMessage ?: "รหัส ${result.status.statusCode}"}) ลองสลับโหมด Direct/Relay หรือเปลี่ยนเซิร์ฟเวอร์",
            )
          }
        } else {
          syncRemotePlaybackState()
        }
      }
    }
  }

  fun togglePlayPause() {
    val client = sessionManager?.currentCastSession?.remoteMediaClient ?: return
    if (client.isPlaying) {
      client.pause()
    } else {
      client.play()
    }
  }

  fun seekTo(positionMs: Long) {
    val client = sessionManager?.currentCastSession?.remoteMediaClient ?: return
    val clamped = positionMs.coerceAtLeast(0L)
    val options =
      MediaSeekOptions.Builder()
        .setPosition(clamped)
        .setResumeState(MediaSeekOptions.RESUME_STATE_UNCHANGED)
        .build()
    client.seek(options)
    _state.update { it.copy(currentPositionMs = clamped) }
  }

  fun seekRelative(deltaMs: Long) {
    val current = _state.value
    if (current.isLiveStream) return
    val dur = current.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
    val target = (current.currentPositionMs + deltaMs).coerceIn(0L, dur)
    seekTo(target)
  }

  fun setVolume(volume: Float) {
    val session = sessionManager?.currentCastSession ?: return
    val clamped = volume.coerceIn(0f, 1f)
    runCatching {
      session.volume = clamped.toDouble()
      _state.update { it.copy(volume = clamped, isMuted = clamped <= 0.001f) }
    }
  }

  fun toggleMute() {
    val session = sessionManager?.currentCastSession ?: return
    runCatching {
      val nextMute = !session.isMute
      session.isMute = nextMute
      _state.update { it.copy(isMuted = nextMute) }
    }
  }

  private fun attachSession(session: CastSession) {
    activeRemoteClient?.unregisterCallback(remoteClientCallback)
    val client = session.remoteMediaClient
    activeRemoteClient = client
    client?.registerCallback(remoteClientCallback)

    val deviceName = session.castDevice?.friendlyName.orEmpty().ifBlank { "Chromecast TV" }
    _state.update {
      it.copy(
        isConnecting = false,
        isConnected = true,
        connectedDeviceName = deviceName,
        volume = session.volume.toFloat().coerceIn(0f, 1f),
        isMuted = session.isMute,
        errorMessage = null,
      )
    }

    startPositionPolling()
    syncRemotePlaybackState()
  }

  private fun detachSession(errorMessage: String?) {
    positionPollJob?.cancel()
    positionPollJob = null
    activeRemoteClient?.unregisterCallback(remoteClientCallback)
    activeRemoteClient = null
    lastLoadedUrl = null

    CastRelayForegroundService.stop(appContext)
    CastStreamRelayServer.stop()

    _state.update {
      it.copy(
        isConnecting = false,
        isConnected = false,
        connectedDeviceName = "",
        isPlaying = false,
        isBuffering = false,
        currentPositionMs = 0L,
        durationMs = 0L,
        activeTitle = "",
        errorMessage = errorMessage,
      )
    }
    refreshDiscoveredDevices()
  }

  private fun startPositionPolling() {
    positionPollJob?.cancel()
    positionPollJob =
      scope.launch {
        while (isActive) {
          syncRemotePlaybackState()
          delay(1_000L)
        }
      }
  }

  private fun syncRemotePlaybackState() {
    val session = sessionManager?.currentCastSession?.takeIf { it.isConnected } ?: return
    val client = session.remoteMediaClient ?: return
    val status = client.mediaStatus
    val playerState = status?.playerState ?: MediaStatus.PLAYER_STATE_IDLE
    val streamDur = client.streamDuration.takeIf { it > 0L } ?: 0L
    val streamPos = client.approximateStreamPosition.coerceAtLeast(0L)

    _state.update { current ->
      current.copy(
        isConnected = true,
        isConnecting = false,
        connectedDeviceName = session.castDevice?.friendlyName.orEmpty().ifBlank { current.connectedDeviceName },
        isPlaying = playerState == MediaStatus.PLAYER_STATE_PLAYING,
        isBuffering =
          playerState == MediaStatus.PLAYER_STATE_BUFFERING ||
            playerState == MediaStatus.PLAYER_STATE_LOADING,
        currentPositionMs = streamPos,
        durationMs = streamDur,
        volume = session.volume.toFloat().coerceIn(0f, 1f),
        isMuted = session.isMute,
      )
    }
  }

  companion object {
    private const val TAG = "ChromecastManager"

    @Volatile private var instance: ChromecastManager? = null

    fun getInstance(context: Context): ChromecastManager {
      return instance
        ?: synchronized(this) {
          instance ?: ChromecastManager(context.applicationContext).also { instance = it }
        }
    }

    fun disconnectFromNotification(context: Context) {
      instance?.disconnect()
        ?: run {
          CastStreamRelayServer.stop()
          CastRelayForegroundService.stop(context)
        }
    }
  }
}
