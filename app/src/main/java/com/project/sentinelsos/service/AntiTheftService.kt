package com.project.sentinelsos.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.telephony.SmsManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.firestore.FirebaseFirestore
import com.project.sentinelsos.R
import com.project.sentinelsos.StolenAlertActivity
import com.project.sentinelsos.data.SecurityPrefs
import com.project.sentinelsos.util.DeviceSecurityHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AntiTheftService : Service() {

    companion object {
        const val ACTION_START = "com.project.sentinelsos.ACTION_START"
        const val ACTION_LOCATE_ONLY = "com.project.sentinelsos.ACTION_LOCATE_ONLY"
        const val ACTION_STOP = "com.project.sentinelsos.ACTION_STOP"
        const val EXTRA_REPLY_PHONE = "EXTRA_REPLY_PHONE"
        const val EXTRA_TRIGGER_SOURCE = "EXTRA_TRIGGER_SOURCE"

        private const val CHANNEL_ID = "sentinel_sos_active_channel_v2"
        private const val NOTIF_ID = 1001

        private val _isAlarmActive = MutableStateFlow(false)
        val isAlarmActive: StateFlow<Boolean> = _isAlarmActive
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var sosFlashJob: Job? = null
    private var volumeGuardJob: Job? = null
    private var trackingJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var backFlashCameraId: String? = null
    private var stolenOverlayView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        if (action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }

        val prefs = SecurityPrefs(this)
        val replyPhone = intent?.getStringExtra(EXTRA_REPLY_PHONE)
            ?.ifBlank { prefs.getTrustedPhone() }
            ?: prefs.getTrustedPhone()
        val source = intent?.getStringExtra(EXTRA_TRIGGER_SOURCE) ?: "MANUAL"

        if (action == ACTION_LOCATE_ONLY) {
            promoteToForeground(
                title = "SentinelSOS Telemetry",
                text = "Acquiring GPS coordinates ($source)...",
                includeFullScreenStolenAlert = false
            )
            acquireWakeLock(60_000L)
            serviceScope.launch {
                val toggledOn = DeviceSecurityHelper.tryEnableLocationAutomatically(this@AntiTheftService)
                if (toggledOn) {
                    prefs.appendLog("GPS_AUTO_ENABLED", source, "Turned on system Location automatically.")
                    delay(2500L)
                }
                fetchAndSendLocation(replyPhone, source, sendSmsReply = true) {
                    if (!_isAlarmActive.value) {
                        stopEverything()
                    }
                }
            }
            return START_NOT_STICKY
        }

        _isAlarmActive.value = true
        promoteToForeground(
            title = "STOLEN DEVICE — SentinelSOS Active",
            text = "Device marked stolen ($source). Danger siren, SOS flash & live GPS active.",
            includeFullScreenStolenAlert = true
        )
        acquireWakeLock(10 * 60 * 1000L)
        showStolenOverlayBanner()
        launchStolenScreenIfAllowed()
        startDangerSiren()
        startVolumeGuard()
        startSosFlashlight()
        startBreadcrumbTracking(replyPhone, source)

        return START_STICKY
    }

    private fun launchStolenScreenIfAllowed() {
        if (!DeviceSecurityHelper.canDrawOverlays(this)) return
        mainHandler.post {
            runCatching {
                val alertIntent = Intent(this, StolenAlertActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                startActivity(alertIntent)
            }
        }
    }

    private fun promoteToForeground(
        title: String,
        text: String,
        includeFullScreenStolenAlert: Boolean
    ) {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "SentinelSOS Emergency Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_MAX)

        if (includeFullScreenStolenAlert) {
            val alertIntent = Intent(this, StolenAlertActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val fullScreenPendingIntent = PendingIntent.getActivity(
                this,
                2001,
                alertIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.setFullScreenIntent(fullScreenPendingIntent, true)
            builder.setContentIntent(fullScreenPendingIntent)
        }

        val notification: Notification = builder.build()

        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIF_ID, notification, serviceType)
    }

    private fun showStolenOverlayBanner() {
        if (!DeviceSecurityHelper.canDrawOverlays(this)) return

        mainHandler.post {
            if (stolenOverlayView != null) return@post
            runCatching {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val density = resources.displayMetrics.density
                val padH = (18 * density).toInt()
                val padV = (12 * density).toInt()

                val container = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(padH, padV, padH, padV)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#DC2626"))
                        cornerRadius = 16 * density
                        setStroke((2 * density).toInt(), Color.WHITE)
                    }
                }

                val titleTv = TextView(this).apply {
                    text = "⚠ STOLEN DEVICE"
                    setTextColor(Color.WHITE)
                    textSize = 18f
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.CENTER
                }

                val subTv = TextView(this).apply {
                    text = "SOS Alarm & GPS Tracking Active"
                    setTextColor(Color.parseColor("#FEE2E2"))
                    textSize = 12f
                    gravity = Gravity.CENTER
                }

                container.addView(titleTv)
                container.addView(subTv)

                @Suppress("DEPRECATION")
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = (96 * density).toInt()
                }

                wm.addView(container, params)
                stolenOverlayView = container
            }
        }
    }

    private fun removeStolenOverlayBanner() {
        mainHandler.post {
            val view = stolenOverlayView ?: return@post
            runCatching {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                wm.removeView(view)
            }
            stolenOverlayView = null
        }
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SentinelSOS::AlarmWakeLock")
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(timeoutMs)
        }
    }

    private fun forceMaxAlarmVolume() {
        runCatching {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
        }
    }

    private fun startDangerSiren() {
        forceMaxAlarmVolume()
        if (mediaPlayer?.isPlaying == true) return

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val startedCustom = runCatching {
            val afd = resources.openRawResourceFd(R.raw.danger_siren)
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(audioAttrs)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                isLooping = true
                prepare()
                start()
            }
            true
        }.getOrDefault(false)

        if (!startedCustom) {
            val fallbackUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            runCatching {
                mediaPlayer = MediaPlayer().apply {
                    setAudioAttributes(audioAttrs)
                    setDataSource(applicationContext, fallbackUri)
                    isLooping = true
                    prepare()
                    start()
                }
            }
        }
    }

    private fun startVolumeGuard() {
        if (volumeGuardJob?.isActive == true) return
        volumeGuardJob = serviceScope.launch {
            while (isActive) {
                forceMaxAlarmVolume()
                delay(1500L)
            }
        }
    }

    private fun startSosFlashlight() {
        if (sosFlashJob?.isActive == true) return
        val cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        backFlashCameraId = findFlashCameraId(cameraManager) ?: return

        val sosPattern = longArrayOf(
            200, 200, 200, 200, 200, 400,
            600, 200, 600, 200, 600, 400,
            200, 200, 200, 200, 200, 1400
        )

        sosFlashJob = serviceScope.launch {
            try {
                while (isActive) {
                    var lightOn = true
                    for (durationMs in sosPattern) {
                        if (!isActive) break
                        runCatching { cameraManager.setTorchMode(backFlashCameraId!!, lightOn) }
                        delay(durationMs)
                        lightOn = !lightOn
                    }
                }
            } finally {
                runCatching { cameraManager.setTorchMode(backFlashCameraId!!, false) }
            }
        }
    }

    private fun findFlashCameraId(cm: CameraManager): String? {
        return runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            }
        }.getOrNull()
    }

    private fun startBreadcrumbTracking(replyPhone: String, source: String) {
        trackingJob?.cancel()
        trackingJob = serviceScope.launch {
            val toggledOn = DeviceSecurityHelper.tryEnableLocationAutomatically(this@AntiTheftService)
            if (toggledOn) {
                SecurityPrefs(this@AntiTheftService).appendLog(
                    "GPS_AUTO_ENABLED",
                    source,
                    "System Location turned ON automatically via WRITE_SECURE_SETTINGS."
                )
                delay(2500L)
            }

            for (pingIndex in 0 until 15) {
                if (!isActive) break
                val sendSmsNow = (pingIndex == 0)
                fetchAndSendLocation(replyPhone, source, sendSmsReply = sendSmsNow)
                delay(45_000L)
            }
        }
    }

    private fun fetchAndSendLocation(
        replyPhone: String,
        source: String,
        sendSmsReply: Boolean,
        onComplete: (() -> Unit)? = null
    ) {
        if (ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            SecurityPrefs(this).appendLog("GPS_SKIPPED", source, "Location permission not granted.")
            onComplete?.invoke()
            return
        }

        val fusedClient = LocationServices.getFusedLocationProviderClient(this)
        val tokenSource = CancellationTokenSource()

        fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token)
            .addOnSuccessListener { location ->
                if (location != null) {
                    dispatchLocation(location.latitude, location.longitude, location.accuracy, replyPhone, source, sendSmsReply)
                    onComplete?.invoke()
                } else {
                    fusedClient.lastLocation.addOnSuccessListener { lastLoc ->
                        if (lastLoc != null) {
                            dispatchLocation(lastLoc.latitude, lastLoc.longitude, lastLoc.accuracy, replyPhone, source, sendSmsReply)
                        } else {
                            val locStatus = if (DeviceSecurityHelper.isLocationEnabled(this)) {
                                "GPS ON, waiting for satellite lock."
                            } else {
                                "Phone Location toggle is OFF (Android blocks non-ADB apps from turning GPS on)."
                            }
                            SecurityPrefs(this).appendLog("GPS_UNAVAILABLE", source, locStatus)
                            if (sendSmsReply && replyPhone.isNotBlank() &&
                                ActivityCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) ==
                                PackageManager.PERMISSION_GRANTED
                            ) {
                                runCatching {
                                    sendSms(replyPhone, "SentinelSOS [$source]: Alarm triggered! $locStatus")
                                }
                            }
                        }
                        onComplete?.invoke()
                    }.addOnFailureListener { onComplete?.invoke() }
                }
            }
            .addOnFailureListener {
                SecurityPrefs(this).appendLog("GPS_ERROR", source, it.message ?: "Location request failed.")
                onComplete?.invoke()
            }
    }

    private fun dispatchLocation(
        lat: Double,
        lng: Double,
        accuracyMeters: Float,
        replyPhone: String,
        source: String,
        sendSmsReply: Boolean
    ) {
        val prefs = SecurityPrefs(this)
        val mapsUrl = "https://maps.google.com/?q=$lat,$lng"
        val report = "SentinelSOS [$source] STOLEN Device Location (±${accuracyMeters.toInt()}m): $mapsUrl"

        prefs.appendLog("GPS_SENT", source, "Lat: %.5f, Lng: %.5f".format(lat, lng))

        if (sendSmsReply && replyPhone.isNotBlank() &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { sendSms(replyPhone, report) }
        }

        runCatching {
            val deviceId = prefs.getDeviceId()
            FirebaseFirestore.getInstance()
                .collection("devices")
                .document(deviceId)
                .collection("alerts")
                .add(
                    mapOf(
                        "deviceId" to deviceId,
                        "lat" to lat,
                        "lng" to lng,
                        "accuracy" to accuracyMeters,
                        "mapsUrl" to mapsUrl,
                        "triggerSource" to source,
                        "timestamp" to System.currentTimeMillis()
                    )
                )
        }
    }

    @Suppress("DEPRECATION")
    private fun sendSms(phone: String, message: String) {
        val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(SmsManager::class.java)
        } else {
            SmsManager.getDefault()
        }
        smsManager.sendTextMessage(phone, null, message, null, null)
    }

    private fun stopEverything() {
        _isAlarmActive.value = false
        sosFlashJob?.cancel()
        volumeGuardJob?.cancel()
        trackingJob?.cancel()
        removeStolenOverlayBanner()

        runCatching {
            backFlashCameraId?.let { id ->
                val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
                cm.setTorchMode(id, false)
            }
        }

        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null

        if (wakeLock?.isHeld == true) {
            runCatching { wakeLock?.release() }
        }

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopEverything()
        serviceScope.cancel()
        super.onDestroy()
    }
}
