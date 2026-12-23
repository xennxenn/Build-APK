package com.example.data.cast

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Policy-compliant mediaPlayback foreground service that keeps the Cast LAN stream relay,
 * Wi-Fi radio, and partial CPU wake lock smoothly active even when the user turns off
 * their phone screen while watching on Chromecast / Google TV.
 */
class CastRelayForegroundService : Service() {

  private var wakeLock: PowerManager.WakeLock? = null
  private var wifiLock: WifiManager.WifiLock? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      _isIpadRelayActive.value = false
      ChromecastManager.disconnectFromNotification(applicationContext)
      stopSelf()
      return START_NOT_STICKY
    }

    val deviceName = intent?.getStringExtra(EXTRA_DEVICE_NAME).orEmpty().ifBlank { "Chromecast TV" }
    val mediaTitle = intent?.getStringExtra(EXTRA_MEDIA_TITLE).orEmpty().ifBlank { "DooTV" }
    val usingRelay = intent?.getBooleanExtra(EXTRA_USING_RELAY, true) ?: true
    val isIpadMode = intent?.getBooleanExtra(EXTRA_IPAD_MODE, false) ?: false
    if (isIpadMode) {
      _isIpadRelayActive.value = true
    }

    ensureNotificationChannel()
    val notification = buildNotification(deviceName, mediaTitle, usingRelay)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }

    acquireLocks()
    return START_STICKY
  }

  private fun acquireLocks() {
    if (wakeLock?.isHeld != true) {
      val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
      wakeLock =
        pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DooTV:CastRelayWakeLock")?.apply {
          setReferenceCounted(false)
          // Bounded safety timeout (4 hours); released immediately when casting stops
          acquire(4L * 60L * 60L * 1000L)
        }
    }

    if (wifiLock?.isHeld != true) {
      val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
      @Suppress("DEPRECATION")
      val lockMode =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
          WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
      wifiLock =
        wm?.createWifiLock(lockMode, "DooTV:CastRelayWifiLock")?.apply {
          setReferenceCounted(false)
          acquire()
        }
    }
  }

  private fun releaseLocks() {
    runCatching {
      if (wakeLock?.isHeld == true) wakeLock?.release()
    }
    wakeLock = null
    runCatching {
      if (wifiLock?.isHeld == true) wifiLock?.release()
    }
    wifiLock = null
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          "การแคสต์วิดีโอไปยังทีวี (Chromecast)",
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = "คงการเชื่อมต่อสตรีมวิดีโอไปยังทีวีให้ลื่นไหลแม้ปิดหน้าจอโทรศัพท์"
          setShowBadge(false)
        }
      nm.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(
    deviceName: String,
    mediaTitle: String,
    usingRelay: Boolean,
  ): Notification {
    val openIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val openPending =
      PendingIntent.getActivity(
        this,
        0,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent =
      Intent(this, CastRelayForegroundService::class.java).apply {
        action = ACTION_STOP
      }
    val stopPending =
      PendingIntent.getService(
        this,
        1,
        stopIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val modeLabel = if (usingRelay) "สตรีมผ่านรีเลย์ Wi-Fi • ปิดหน้าจอได้" else "สตรีมตรงเข้าทีวี • ปิดหน้าจอได้"
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("กำลังแคสต์ไปยัง $deviceName")
      .setContentText("$mediaTitle • $modeLabel")
      .setOngoing(true)
      .setSilent(true)
      .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setContentIntent(openPending)
      .addAction(0, "หยุดแคสต์", stopPending)
      .build()
  }

  override fun onDestroy() {
    _isIpadRelayActive.value = false
    releaseLocks()
    CastStreamRelayServer.stop()
    super.onDestroy()
  }

  companion object {
    private const val CHANNEL_ID = "dootv_cast_relay_channel"
    private const val NOTIFICATION_ID = 4102
    private const val ACTION_STOP = "com.example.cast.ACTION_STOP"
    private const val EXTRA_DEVICE_NAME = "extra_device_name"
    private const val EXTRA_MEDIA_TITLE = "extra_media_title"
    private const val EXTRA_USING_RELAY = "extra_using_relay"
    private const val EXTRA_IPAD_MODE = "extra_ipad_mode"

    private val _isIpadRelayActive = MutableStateFlow(false)
    val isIpadRelayActive: StateFlow<Boolean> = _isIpadRelayActive.asStateFlow()

    fun start(
      context: Context,
      deviceName: String,
      mediaTitle: String,
      usingRelay: Boolean,
      isIpadMode: Boolean = false,
    ) {
      if (isIpadMode) {
        _isIpadRelayActive.value = true
      }
      val intent =
        Intent(context.applicationContext, CastRelayForegroundService::class.java).apply {
          putExtra(EXTRA_DEVICE_NAME, deviceName)
          putExtra(EXTRA_MEDIA_TITLE, mediaTitle)
          putExtra(EXTRA_USING_RELAY, usingRelay)
          putExtra(EXTRA_IPAD_MODE, isIpadMode)
        }
      runCatching {
        ContextCompat.startForegroundService(context.applicationContext, intent)
      }
    }

    fun stop(context: Context) {
      _isIpadRelayActive.value = false
      runCatching {
        context.applicationContext.stopService(
          Intent(context.applicationContext, CastRelayForegroundService::class.java)
        )
      }
    }
  }
}
