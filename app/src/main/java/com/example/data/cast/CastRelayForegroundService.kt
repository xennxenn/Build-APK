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

/**
 * Foreground service that keeps the local LAN HTTP stream relay, CPU WakeLock, and
 * Wi-Fi High-Performance Lock alive while Chromecast is playing—even when the user
 * turns off the phone screen or switches apps.
 */
class CastRelayForegroundService : Service() {

  private var wakeLock: PowerManager.WakeLock? = null
  private var wifiLock: WifiManager.WifiLock? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      releaseLocks()
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
      return START_NOT_STICKY
    }

    val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "DooTV" }
    val deviceName = intent?.getStringExtra(EXTRA_DEVICE_NAME).orEmpty().ifBlank { "Chromecast TV" }

    ensureNotificationChannel()
    val notification = buildNotification(title = title, deviceName = deviceName)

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
    runCatching {
      if (wakeLock == null) {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock =
          pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DooTV:CastRelayWakeLock").apply {
            setReferenceCounted(false)
          }
      }
      if (wakeLock?.isHeld == false) {
        wakeLock?.acquire(6 * 60 * 60 * 1000L) // Up to 6 hours of screen-off casting
      }
    }

    runCatching {
      if (wifiLock == null) {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lockMode =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
          } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
          }
        wifiLock =
          wm.createWifiLock(lockMode, "DooTV:CastRelayWifiLock").apply {
            setReferenceCounted(false)
          }
      }
      if (wifiLock?.isHeld == false) {
        wifiLock?.acquire()
      }
    }
  }

  private fun releaseLocks() {
    runCatching {
      if (wakeLock?.isHeld == true) wakeLock?.release()
    }
    runCatching {
      if (wifiLock?.isHeld == true) wifiLock?.release()
    }
  }

  private fun ensureNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java) ?: return
      if (manager.getNotificationChannel(CHANNEL_ID) == null) {
        val channel =
          NotificationChannel(
            CHANNEL_ID,
            "Chromecast สตรีมเบื้องหลัง",
            NotificationManager.IMPORTANCE_LOW,
          ).apply {
            description = "รักษาการเชื่อมต่อสตรีม Chromecast อย่างลื่นไหลแม้ปิดหน้าจอโทรศัพท์"
            setShowBadge(false)
          }
        manager.createNotificationChannel(channel)
      }
    }
  }

  private fun buildNotification(title: String, deviceName: String): Notification {
    val openIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val contentPendingIntent =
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
    val stopPendingIntent =
      PendingIntent.getService(
        this,
        1,
        stopIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_cinebeam_mark)
      .setContentTitle("กำลังแคสต์ไปยัง $deviceName")
      .setContentText("$title • ปิดหน้าจอโทรศัพท์ได้ สตรีมทำงานเบื้องหลัง")
      .setOngoing(true)
      .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setContentIntent(contentPendingIntent)
      .addAction(0, "หยุดแคสต์", stopPendingIntent)
      .build()
  }

  override fun onDestroy() {
    releaseLocks()
    super.onDestroy()
  }

  companion object {
    private const val CHANNEL_ID = "dootv_chromecast_relay"
    private const val NOTIFICATION_ID = 4207
    private const val ACTION_START = "com.example.action.START_CAST_RELAY"
    private const val ACTION_STOP = "com.example.action.STOP_CAST_RELAY"
    private const val EXTRA_TITLE = "extra_title"
    private const val EXTRA_DEVICE_NAME = "extra_device_name"

    fun start(context: Context, title: String, deviceName: String) {
      val appCtx = context.applicationContext
      val intent =
        Intent(appCtx, CastRelayForegroundService::class.java).apply {
          action = ACTION_START
          putExtra(EXTRA_TITLE, title)
          putExtra(EXTRA_DEVICE_NAME, deviceName)
        }
      runCatching {
        ContextCompat.startForegroundService(appCtx, intent)
      }
    }

    fun stop(context: Context) {
      val appCtx = context.applicationContext
      runCatching {
        appCtx.stopService(Intent(appCtx, CastRelayForegroundService::class.java))
      }
    }
  }
}
