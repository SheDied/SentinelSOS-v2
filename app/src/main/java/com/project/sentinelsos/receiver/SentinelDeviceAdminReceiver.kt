package com.project.sentinelsos.receiver

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.project.sentinelsos.data.SecurityPrefs

class SentinelDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        SecurityPrefs(context).appendLog(
            eventType = "ADMIN_ENABLED",
            source = "SYSTEM",
            details = "Device Admin protection activated."
        )
        Toast.makeText(context, "SentinelSOS Device Admin Enabled", Toast.LENGTH_SHORT).show()
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        SecurityPrefs(context).appendLog(
            eventType = "ADMIN_DISABLED",
            source = "SYSTEM",
            details = "Device Admin protection deactivated."
        )
        Toast.makeText(context, "SentinelSOS Device Admin Disabled", Toast.LENGTH_SHORT).show()
    }
}
