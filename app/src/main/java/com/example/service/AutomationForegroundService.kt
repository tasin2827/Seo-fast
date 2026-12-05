package com.example.service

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
import com.example.MainActivity
import com.example.R
import com.example.core.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AutomationForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.example.action.START_AUTOMATION"
        const val ACTION_STOP = "com.example.action.STOP_AUTOMATION"
        const val ACTION_ACTIVITY_BACKGROUND = "com.example.action.ACTIVITY_BACKGROUND"
        const val ACTION_ACTIVITY_FOREGROUND = "com.example.action.ACTIVITY_FOREGROUND"
        const val EXTRA_HOURS = "extra_hours"

        private const val CHANNEL_ID = "sf_autopro_engine_channel"
        private const val CAPTCHA_CHANNEL_ID = "sf_autopro_captcha_channel"
        private const val NOTIFICATION_ID = 1001
        private const val CAPTCHA_NOTIFICATION_ID = 1002

        fun startEngine(context: Context, hours: Int) {
            val intent = Intent(context, AutomationForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_HOURS, hours)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopEngine(context: Context) {
            val intent = Intent(context, AutomationForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }.onFailure {
                ServiceLocator.youtubeEngine.stop("Stopped by user.")
                runCatching { context.stopService(intent) }
            }
        }

        fun notifyActivityBackground(context: Context) {
            val intent = Intent(context, AutomationForegroundService::class.java).apply {
                action = ACTION_ACTIVITY_BACKGROUND
            }
            runCatching { context.startService(intent) }
        }

        fun notifyActivityForeground(context: Context) {
            val intent = Intent(context, AutomationForegroundService::class.java).apply {
                action = ACTION_ACTIVITY_FOREGROUND
            }
            runCatching { context.startService(intent) }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var lastCaptchaAlertState = false

    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(applicationContext)
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val hours = intent.getIntExtra(EXTRA_HOURS, 2)
                promoteToForeground()
                acquireLocks()
                ServiceLocator.youtubeEngine.start(hours) {
                    serviceScope.launch { stopSelfSafely() }
                }
                startNotificationUpdates()
            }
            ACTION_STOP -> {
                ServiceLocator.youtubeEngine.stop("Stopped from notification or user.")
                stopSelfSafely()
            }
            ACTION_ACTIVITY_BACKGROUND -> {
                if (ServiceLocator.youtubeEngine.state.value.isRunning) {
                    ServiceLocator.webViewManager.resetContextToApplication(applicationContext)
                    ServiceLocator.webViewManager.attachTo1pxOverlay(applicationContext)
                }
            }
            ACTION_ACTIVITY_FOREGROUND -> {
                ServiceLocator.webViewManager.detachOverlayIfPresent()
            }
            else -> {
                // START_STICKY restart if killed by OEM
                if (ServiceLocator.youtubeEngine.state.value.isRunning) {
                    promoteToForeground()
                    acquireLocks()
                }
            }
        }
        return START_STICKY
    }

    private fun promoteToForeground() {
        val notification = buildStatusNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startNotificationUpdates() {
        notificationJob?.cancel()
        notificationJob = serviceScope.launch {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            while (isActive && ServiceLocator.youtubeEngine.state.value.isRunning) {
                nm.notify(NOTIFICATION_ID, buildStatusNotification())
                val isCaptcha = ServiceLocator.youtubeEngine.state.value.isPausedForCaptcha
                if (isCaptcha && !lastCaptchaAlertState) {
                    nm.notify(CAPTCHA_NOTIFICATION_ID, buildCaptchaNotification())
                } else if (!isCaptcha && lastCaptchaAlertState) {
                    nm.cancel(CAPTCHA_NOTIFICATION_ID)
                }
                lastCaptchaAlertState = isCaptcha
                delay(1_000L)
            }
        }
    }

    private fun buildStatusNotification(): Notification {
        val engine = ServiceLocator.youtubeEngine.state.value
        val stats = ServiceLocator.statsRepository.dailyStats.value

        val remainingStr = when {
            engine.remainingSeconds < 0L -> "∞ Non-Stop"
            else -> formatHms(engine.remainingSeconds)
        }
        val stateStr = engine.phaseLabel
        val contentText = "Left: $remainingStr • $stateStr • Bal: ${stats.lastBalance} • YT: ${stats.ytCompleted}"

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AutomationForegroundService::class.java).apply {
                action = ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(
                if (engine.isPausedForCaptcha) "⚠️ Captcha Detected — SF AutoPro"
                else "SF AutoPro • Running 24/7"
            )
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Stop", stopPendingIntent)
            .build()
    }

    private fun buildCaptchaNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CAPTCHA_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("⚠️ Captcha Detected")
            .setContentText("Automation paused. Open SF AutoPro to solve the captcha and resume.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val engineChannel = NotificationChannel(
                CHANNEL_ID,
                "SF AutoPro Engine",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent status notification for 24/7 automation"
            }
            val captchaChannel = NotificationChannel(
                CAPTCHA_CHANNEL_ID,
                "Captcha Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a captcha pauses the automation engine"
            }
            nm.createNotificationChannel(engineChannel)
            nm.createNotificationChannel(captchaChannel)
        }
    }

    private fun acquireLocks() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SFAutoPro::EngineWakeLock").apply {
                    setReferenceCounted(false)
                    acquire(24 * 60 * 60 * 1000L)
                }
            }
        } catch (_: Throwable) {
        }
        try {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "SFAutoPro::EngineWifiLock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Throwable) {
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

    private fun stopSelfSafely() {
        notificationJob?.cancel()
        notificationJob = null
        ServiceLocator.webViewManager.detachOverlayIfPresent()
        releaseLocks()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(CAPTCHA_NOTIFICATION_ID)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        releaseLocks()
        notificationJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun formatHms(totalSeconds: Long): String {
        val s = totalSeconds.coerceAtLeast(0L)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return "%02d:%02d:%02d".format(h, m, sec)
    }
}
