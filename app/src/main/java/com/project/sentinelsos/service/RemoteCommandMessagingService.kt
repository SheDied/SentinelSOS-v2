package com.project.sentinelsos.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.project.sentinelsos.data.SecurityPrefs
import com.project.sentinelsos.util.DeviceSecurityHelper

class RemoteCommandMessagingService : FirebaseMessagingService() {

    companion object {
        fun syncTokenToCloud(context: Context) {
            runCatching {
                FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                    if (token.isNullOrBlank()) return@addOnSuccessListener
                    val prefs = SecurityPrefs(context)
                    prefs.saveFcmToken(token)
                    uploadToken(prefs.getDeviceId(), token)
                }
            }
        }

        private fun uploadToken(deviceId: String, token: String) {
            runCatching {
                FirebaseFirestore.getInstance()
                    .collection("devices")
                    .document(deviceId)
                    .set(
                        mapOf(
                            "deviceId" to deviceId,
                            "fcmToken" to token,
                            "updatedAt" to System.currentTimeMillis()
                        ),
                        SetOptions.merge()
                    )
            }
        }
    }

    override fun onNewToken(token: String) {
        val prefs = SecurityPrefs(this)
        prefs.saveFcmToken(token)
        uploadToken(prefs.getDeviceId(), token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val command = data["command"]?.trim()?.uppercase() ?: return
        val pin = data["pin"] ?: return
        val replyPhone = data["replyPhone"] ?: ""

        val prefs = SecurityPrefs(this)
        if (!prefs.verifyPin(pin)) {
            prefs.appendLog("AUTH_FAILED", "FCM_PUSH", "Rejected remote command [$command] due to invalid PIN.")
            return
        }

        when (command) {
            "TRIGGER" -> {
                prefs.appendLog("SOS_TRIGGERED", "FCM_PUSH", "Full theft alarm triggered from Web Dashboard.")
                val intent = Intent(this, AntiTheftService::class.java).apply {
                    action = AntiTheftService.ACTION_START
                    putExtra(AntiTheftService.EXTRA_REPLY_PHONE, replyPhone)
                    putExtra(AntiTheftService.EXTRA_TRIGGER_SOURCE, "FCM_PUSH")
                }
                ContextCompat.startForegroundService(this, intent)
            }

            "LOCATE" -> {
                prefs.appendLog("STEALTH_LOCATE", "FCM_PUSH", "Silent location ping requested from Web Dashboard.")
                val intent = Intent(this, AntiTheftService::class.java).apply {
                    action = AntiTheftService.ACTION_LOCATE_ONLY
                    putExtra(AntiTheftService.EXTRA_REPLY_PHONE, replyPhone)
                    putExtra(AntiTheftService.EXTRA_TRIGGER_SOURCE, "FCM_LOCATE")
                }
                ContextCompat.startForegroundService(this, intent)
            }

            "LOCK" -> {
                val locked = DeviceSecurityHelper.lockDeviceNow(this)
                prefs.appendLog(
                    "REMOTE_LOCK",
                    "FCM_PUSH",
                    if (locked) "Screen locked via remote command." else "Lock failed: Device Admin disabled."
                )
            }

            "STOP" -> {
                prefs.appendLog("ALARM_STOPPED", "FCM_PUSH", "Alarm disarmed from Web Dashboard.")
                val intent = Intent(this, AntiTheftService::class.java).apply {
                    action = AntiTheftService.ACTION_STOP
                }
                startService(intent)
            }
        }
    }
}
