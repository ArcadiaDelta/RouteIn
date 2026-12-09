package com.routein.app.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.routein.app.MainActivity
import com.routein.app.R
import com.routein.app.ui.state.AlarmMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Layanan latar Sleep Alarm (Blueprint §8.3A, `foregroundServiceType="location"`).
 *
 * Membaca GPS tiap 5 detik lewat [LocationManager], memperbarui notifikasi jarak, dan
 * saat jarak ke halte tujuan ≤ radius: bunyi (stream alarm, menembus mode senyap/DND bila
 * izinnya diberikan) dan/atau getar, plus layar "Bangun!" di atas layar kunci.
 */
class SleepAlarmService : Service(), LocationListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var repository: SleepAlarmRepository
    private var config: SleepAlarmConfig = SleepAlarmConfig()
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var previousAlarmVolume: Int? = null
    private var previousInterruptionFilter: Int? = null
    /** Bunyi saat ini hanya tes: mematikannya tidak menghentikan pemantauan yang sedang jalan. */
    private var testRinging = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        repository = SleepAlarmRepository(this)
        createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                if (testRinging && SleepAlarmRuntime.status.value.monitoring) {
                    // Tes selesai, Sleep Alarm sungguhan tetap memantau.
                    stopRinging()
                    SleepAlarmRuntime.update { it.copy(ringing = false) }
                    notify(statusNotification("Sleep Alarm aktif", "Tujuan ${config.targetName}"))
                    return START_STICKY
                }
                scope.launch { repository.setEnabled(false) }
                shutdown()
                return START_NOT_STICKY
            }
            ACTION_TEST -> {
                scope.launch {
                    config = repository.current()
                    goForeground(statusNotification(getString(R.string.app_name), "Tes alarm"))
                    ring(test = true)
                }
                return START_NOT_STICKY
            }
            else -> scope.launch {
                config = repository.current()
                if (!config.hasTarget) {
                    shutdown()
                    return@launch
                }
                goForeground(statusNotification("Sleep Alarm aktif", "Menunggu posisi GPS… · tujuan ${config.targetName}"))
                SleepAlarmRuntime.update { it.copy(monitoring = true, targetName = config.targetName) }
                startLocationUpdates()
            }
        }
        return START_STICKY
    }

    private fun goForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            shutdown()
            return
        }
        val manager = getSystemService(LocationManager::class.java)
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (manager.allProviders.contains(provider)) {
                manager.requestLocationUpdates(provider, SleepAlarmRules.LOCATION_INTERVAL_MS, 0f, this, Looper.getMainLooper())
                manager.getLastKnownLocation(provider)?.let { onLocationChanged(it) }
            }
        }
    }

    override fun onLocationChanged(location: Location) {
        if (!config.hasTarget) return
        val distance = SleepAlarmRules.distanceMeters(location.latitude, location.longitude, config)
        SleepAlarmRuntime.update { it.copy(distanceMeters = distance) }
        if (SleepAlarmRuntime.status.value.ringing) return
        if (SleepAlarmRules.shouldRing(distance, config.radiusMeters)) {
            ring(test = false)
        } else {
            notify(
                statusNotification(
                    "Sleep Alarm aktif · ${SleepAlarmRules.formatDistance(distance)} lagi",
                    "Berbunyi ${SleepAlarmRules.formatDistance(config.radiusMeters.toDouble())} sebelum ${config.targetName}",
                ),
            )
        }
    }

    @Deprecated("Wajib untuk API < 30")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit

    // --- Membunyikan alarm ---

    private fun ring(test: Boolean) {
        testRinging = test
        SleepAlarmRuntime.update { it.copy(ringing = true, targetName = config.targetName) }
        acquireWakeLock()
        if (SleepAlarmRules.playsSound(config.mode)) playSound()
        if (SleepAlarmRules.vibrates(config.mode)) vibrate()
        val title = if (test) "Tes Sleep Alarm" else "Bangun! Sebentar lagi sampai"
        notify(ringNotification(title, "Halte tujuan: ${config.targetName ?: "-"}"))
    }

    private fun playSound() {
        val audio = getSystemService(AudioManager::class.java)
        val notifications = getSystemService(NotificationManager::class.java)
        // Menembus "Jangan Ganggu" hanya bila pengguna memberi izin akses kebijakan notifikasi.
        if (notifications.isNotificationPolicyAccessGranted) {
            previousInterruptionFilter = notifications.currentInterruptionFilter
            notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        }
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        previousAlarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, SleepAlarmRules.streamVolume(max, config.volumePercent), 0)

        val uri = config.ringtoneUri?.let(Uri::parse)
            ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(this@SleepAlarmService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            player?.release()
            player = null
        }
    }

    private fun vibrate() {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator = v
        v.vibrate(VibrationEffect.createWaveform(SleepAlarmRules.VIBRATION_PATTERN_MS, 0))
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RouteIn:SleepAlarm")
            .apply { acquire(10 * 60 * 1000L) }
    }

    private fun stopRinging() {
        player?.run { runCatching { stop() }; release() }
        player = null
        vibrator?.cancel()
        vibrator = null
        val audio = getSystemService(AudioManager::class.java)
        previousAlarmVolume?.let { audio.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) }
        previousAlarmVolume = null
        val notifications = getSystemService(NotificationManager::class.java)
        previousInterruptionFilter?.let { if (notifications.isNotificationPolicyAccessGranted) notifications.setInterruptionFilter(it) }
        previousInterruptionFilter = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun shutdown() {
        stopRinging()
        getSystemService(LocationManager::class.java).removeUpdates(this)
        SleepAlarmRuntime.reset()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopRinging()
        getSystemService(LocationManager::class.java).removeUpdates(this)
        SleepAlarmRuntime.reset()
        scope.cancel()
        super.onDestroy()
    }

    // --- Notifikasi ---

    private fun notify(notification: Notification) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun stopIntent(): PendingIntent = PendingIntent.getService(
        this, 1, Intent(this, SleepAlarmService::class.java).setAction(ACTION_STOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun statusNotification(title: String, text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .addAction(0, "Matikan", stopIntent())
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .build()

    private fun ringNotification(title: String, text: String): Notification {
        val wake = PendingIntent.getActivity(
            this, 2,
            Intent(this, WakeAlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_RING)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setFullScreenIntent(wake, true)
            .setContentIntent(wake)
            .addAction(0, "Matikan alarm", stopIntent())
            .build()
    }

    companion object {
        const val ACTION_START = "com.routein.app.alarm.START"
        const val ACTION_STOP = "com.routein.app.alarm.STOP"
        const val ACTION_TEST = "com.routein.app.alarm.TEST"
        private const val NOTIFICATION_ID = 4210
        private const val CHANNEL_STATUS = "sleep_alarm_status"
        private const val CHANNEL_RING = "sleep_alarm_ring"

        fun start(context: Context) = ContextCompat.startForegroundService(
            context, Intent(context, SleepAlarmService::class.java).setAction(ACTION_START),
        )

        fun test(context: Context) = ContextCompat.startForegroundService(
            context, Intent(context, SleepAlarmService::class.java).setAction(ACTION_TEST),
        )

        fun stop(context: Context) {
            context.startService(Intent(context, SleepAlarmService::class.java).setAction(ACTION_STOP))
        }

        private fun createChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_STATUS, "Sleep Alarm aktif", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Jarak ke halte tujuan selama Sleep Alarm menyala"
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_RING, "Sleep Alarm berbunyi", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Alarm saat mendekati halte tujuan"
                    setSound(null, null) // suara diputar sendiri lewat stream alarm
                    setBypassDnd(true)
                },
            )
        }
    }
}
