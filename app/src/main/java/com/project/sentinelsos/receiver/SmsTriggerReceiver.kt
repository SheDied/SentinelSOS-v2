package com.project.sentinelsos.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.project.sentinelsos.data.SecurityPrefs
import com.project.sentinelsos.service.AntiTheftService
import com.project.sentinelsos.util.DeviceSecurityHelper

class SmsTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val sender = messages.firstOrNull()?.originatingAddress ?: ""
        val fullBody = messages.joinToString("") { it.messageBody ?: "" }

        val prefs = SecurityPrefs(context)
        when (prefs.parseSmsCommand(fullBody)) {
            SecurityPrefs.CommandResult.TRIGGER -> {
                prefs.appendLog("SOS_TRIGGERED", "SMS ($sender)", "Full theft alarm activated via SMS.")
                val serviceIntent = Intent(context, AntiTheftService::class.java).apply {
                    action = AntiTheftService.ACTION_START
                    putExtra(AntiTheftService.EXTRA_REPLY_PHONE, sender)
                    putExtra(AntiTheftService.EXTRA_TRIGGER_SOURCE, "SMS")
                }
                ContextCompat.startForegroundService(context, serviceIntent)
            }

            SecurityPrefs.CommandResult.LOCATE -> {
                prefs.appendLog("STEALTH_LOCATE", "SMS ($sender)", "Silent GPS location requested via SMS.")
                val serviceIntent = Intent(context, AntiTheftService::class.java).apply {
                    action = AntiTheftService.ACTION_LOCATE_ONLY
                    putExtra(AntiTheftService.EXTRA_REPLY_PHONE, sender)
                    putExtra(AntiTheftService.EXTRA_TRIGGER_SOURCE, "SMS_LOCATE")
                }
                ContextCompat.startForegroundService(context, serviceIntent)
            }

            SecurityPrefs.CommandResult.LOCK -> {
                val locked = DeviceSecurityHelper.lockDeviceNow(context)
                prefs.appendLog(
                    "REMOTE_LOCK",
                    "SMS ($sender)",
                    if (locked) "Device screen locked remotely." else "Lock failed: Device Admin not active."
                )
            }

            SecurityPrefs.CommandResult.STOP -> {
                prefs.appendLog("ALARM_STOPPED", "SMS ($sender)", "Alarm disarmed remotely via SMS.")
                val stopIntent = Intent(context, AntiTheftService::class.java).apply {
                    action = AntiTheftService.ACTION_STOP
                }
                context.startService(stopIntent)
            }

            SecurityPrefs.CommandResult.IGNORED -> Unit
        }
    }
}
