package com.project.sentinelsos.data

data class AlertLogEntry(
    val timestamp: Long,
    val eventType: String,
    val source: String,
    val details: String
)
