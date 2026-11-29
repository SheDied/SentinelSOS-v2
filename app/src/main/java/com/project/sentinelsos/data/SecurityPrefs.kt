package com.project.sentinelsos.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

class SecurityPrefs(context: Context) {

    private val prefs = context.getSharedPreferences("sentinel_prefs", Context.MODE_PRIVATE)

    fun getDeviceId(): String {
        val existing = prefs.getString("device_id", null)
        if (existing != null) return existing
        val newId = "SNTL-" + UUID.randomUUID().toString().take(8).uppercase()
        prefs.edit().putString("device_id", newId).apply()
        return newId
    }

    fun savePin(rawPin: String) {
        val salt = prefs.getString("pin_salt", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("pin_salt", it).apply()
        }
        val hash = sha256("$salt:${rawPin.trim()}")
        prefs.edit().putString("pin_hash", hash).apply()
    }

    fun verifyPin(inputPin: String): Boolean {
        val salt = prefs.getString("pin_salt", null) ?: return false
        val savedHash = prefs.getString("pin_hash", null) ?: return false
        return sha256("$salt:${inputPin.trim()}") == savedHash
    }

    fun hasPinConfigured(): Boolean = prefs.getString("pin_hash", null) != null

    fun saveTrustedPhone(phone: String) {
        prefs.edit().putString("trusted_phone", phone.trim()).apply()
    }

    fun getTrustedPhone(): String = prefs.getString("trusted_phone", "") ?: ""

    fun saveSimFingerprint(fingerprint: String) {
        prefs.edit().putString("sim_fingerprint", fingerprint).apply()
    }

    fun getSimFingerprint(): String = prefs.getString("sim_fingerprint", "") ?: ""

    fun setSimProtectionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("sim_protection_enabled", enabled).apply()
    }

    fun isSimProtectionEnabled(): Boolean = prefs.getBoolean("sim_protection_enabled", false)

    fun saveFcmToken(token: String) {
        prefs.edit().putString("fcm_token", token).apply()
    }

    fun getFcmToken(): String = prefs.getString("fcm_token", "") ?: ""

    fun parseSmsCommand(message: String): CommandResult {
        val cleaned = message.trim()
        val parts = cleaned.split("#")
        if (parts.size != 2) return CommandResult.IGNORED
        val keyword = parts[0].trim().uppercase()
        val pin = parts[1].trim()
        if (!verifyPin(pin)) return CommandResult.IGNORED

        return when (keyword) {
            "SOS" -> CommandResult.TRIGGER
            "STOP" -> CommandResult.STOP
            "LOCATE" -> CommandResult.LOCATE
            "LOCK" -> CommandResult.LOCK
            else -> CommandResult.IGNORED
        }
    }

    fun appendLog(eventType: String, source: String, details: String) {
        val arr = runCatching {
            JSONArray(prefs.getString("alert_logs", "[]") ?: "[]")
        }.getOrElse { JSONArray() }

        val entry = JSONObject().apply {
            put("timestamp", System.currentTimeMillis())
            put("eventType", eventType)
            put("source", source)
            put("details", details)
        }

        val updated = JSONArray()
        updated.put(entry)
        val maxKeep = 25
        for (i in 0 until minOf(arr.length(), maxKeep - 1)) {
            updated.put(arr.getJSONObject(i))
        }
        prefs.edit().putString("alert_logs", updated.toString()).apply()
    }

    fun getLogs(): List<AlertLogEntry> {
        val raw = prefs.getString("alert_logs", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { return emptyList() }
        val list = mutableListOf<AlertLogEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            list.add(
                AlertLogEntry(
                    timestamp = obj.optLong("timestamp", 0L),
                    eventType = obj.optString("eventType", "EVENT"),
                    source = obj.optString("source", "SYSTEM"),
                    details = obj.optString("details", "")
                )
            )
        }
        return list
    }

    fun clearLogs() {
        prefs.edit().putString("alert_logs", "[]").apply()
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    enum class CommandResult {
        TRIGGER,
        STOP,
        LOCATE,
        LOCK,
        IGNORED
    }
}
