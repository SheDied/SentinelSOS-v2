package com.project.sentinelsos.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.project.sentinelsos.data.SecurityPrefs
import com.project.sentinelsos.service.AntiTheftService
import com.project.sentinelsos.util.DeviceSecurityHelper

class SimSwapBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        runCatching {
            val prefs = SecurityPrefs(context)
            if (!prefs.isSimProtectionEnabled()) return

            val savedFingerprint = prefs.getSimFingerprint()
            if (savedFingerprint.isBlank()) return

            val currentFingerprint = DeviceSecurityHelper.readCurrentSimFingerprint(context) ?: return
            if (currentFingerprint != savedFingerprint) {
                prefs.appendLog(
                    eventType = "SIM_SWAP_DETECTED",
                    source = "BOOT_GUARD",
                    details = "Baseline [$savedFingerprint] changed to [$currentFingerprint]"
                )
                val alertIntent = Intent(context, AntiTheftService::class.java).apply {
                    action = AntiTheftService.ACTION_LOCATE_ONLY
                    putExtra(AntiTheftService.EXTRA_REPLY_PHONE, prefs.getTrustedPhone())
                    putExtra(AntiTheftService.EXTRA_TRIGGER_SOURCE, "SIM_SWAP_BOOT")
                }
                ContextCompat.startForegroundService(context, alertIntent)
            }
        }
    }
}
