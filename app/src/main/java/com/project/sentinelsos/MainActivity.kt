package com.project.sentinelsos

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.project.sentinelsos.data.SecurityPrefs
import com.project.sentinelsos.service.AntiTheftService
import com.project.sentinelsos.service.RemoteCommandMessagingService
import com.project.sentinelsos.ui.theme.SentinelSOSTheme
import com.project.sentinelsos.util.DeviceSecurityHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        RemoteCommandMessagingService.syncTokenToCloud(this)

        setContent {
            SentinelSOSTheme {
                SentinelMainScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SentinelMainScreen() {
    var selectedTab by remember { mutableIntStateOf(0) }
    val isAlarmActive by AntiTheftService.isAlarmActive.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = if (isAlarmActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("SentinelSOS v2", fontWeight = FontWeight.Bold)
                            Text(
                                text = if (isAlarmActive) "STOLEN ALERT ACTIVE" else "Anti-Theft Defense System",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isAlarmActive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Security, contentDescription = "Control") },
                    label = { Text("Control") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Tune, contentDescription = "Setup") },
                    label = { Text("Setup") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.History, contentDescription = "Logs") },
                    label = { Text("Audit Logs") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            when (selectedTab) {
                0 -> ControlTab(isAlarmActive = isAlarmActive)
                1 -> SetupTab()
                2 -> LogsTab()
            }
        }
    }
}

@Composable
private fun ControlTab(isAlarmActive: Boolean) {
    val context = LocalContext.current
    val prefs = remember { SecurityPrefs(context) }
    var disarmPin by remember { mutableStateOf("") }
    val hasPin = remember(isAlarmActive) { prefs.hasPinConfigured() }
    val deviceId = remember { prefs.getDeviceId() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (isAlarmActive) Color(0xFF450A0A) else MaterialTheme.colorScheme.surface
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            isAlarmActive -> "THEFT ALARM RUNNING"
                            hasPin -> "SYSTEM ARMED"
                            else -> "SETUP REQUIRED"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isAlarmActive -> Color(0xFFFCA5A5)
                            hasPin -> MaterialTheme.colorScheme.secondary
                            else -> Color(0xFFFBBF24)
                        }
                    )
                    Icon(
                        imageVector = if (isAlarmActive) Icons.Default.Warning else Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = if (isAlarmActive) Color(0xFFEF4444) else MaterialTheme.colorScheme.secondary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Device ID: $deviceId",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    IconButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("SentinelSOS ID", deviceId))
                        Toast.makeText(context, "Device ID copied", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy ID")
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("SMS Remote Commands (Works Offline)", fontWeight = FontWeight.SemiBold)
                Text("• SOS#<PIN>     — Danger Siren + STOLEN Banner + Flash + GPS", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                Text("• LOCATE#<PIN>  — Silent GPS Reply (Stealth)", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                Text("• LOCK#<PIN>    — Lock Screen Immediately", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                Text("• STOP#<PIN>    — Disarm Siren, Banner & Flashlight", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Viva Live Demo Controls", fontWeight = FontWeight.SemiBold)

                Button(
                    onClick = {
                        prefs.appendLog("DEMO_TRIGGER", "UI_BUTTON", "Manual test alarm triggered.")
                        val intent = Intent(context, AntiTheftService::class.java).apply {
                            action = AntiTheftService.ACTION_START
                            putExtra(AntiTheftService.EXTRA_TRIGGER_SOURCE, "DEMO_BUTTON")
                        }
                        ContextCompat.startForegroundService(context, intent)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Campaign, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Test Danger Siren + STOLEN Banner")
                }

                OutlinedButton(
                    onClick = {
                        val intent = Intent(context, AntiTheftService::class.java).apply {
                            action = AntiTheftService.ACTION_LOCATE_ONLY
                            putExtra(AntiTheftService.EXTRA_TRIGGER_SOURCE, "DEMO_LOCATE")
                        }
                        ContextCompat.startForegroundService(context, intent)
                        Toast.makeText(context, "Fetching & dispatching GPS ping...", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.LocationOn, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Test Stealth GPS Ping")
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                OutlinedTextField(
                    value = disarmPin,
                    onValueChange = { disarmPin = it },
                    label = { Text("Enter Secret PIN to Disarm") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        if (!prefs.hasPinConfigured() || prefs.verifyPin(disarmPin)) {
                            val stopIntent = Intent(context, AntiTheftService::class.java).apply {
                                action = AntiTheftService.ACTION_STOP
                            }
                            context.startService(stopIntent)
                            prefs.appendLog("ALARM_STOPPED", "UI_PIN", "Disarmed cleanly via PIN.")
                            disarmPin = ""
                            Toast.makeText(context, "Alarm Disarmed", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Incorrect PIN", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.LockOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Disarm Active Alarm")
                }
            }
        }
    }
}

@Composable
private fun SetupTab() {
    val context = LocalContext.current
    val prefs = remember { SecurityPrefs(context) }

    var pinInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf(prefs.getTrustedPhone()) }
    var simProtection by remember { mutableStateOf(prefs.isSimProtectionEnabled()) }
    var adminActive by remember { mutableStateOf(DeviceSecurityHelper.isDeviceAdminActive(context)) }
    var batteryExempt by remember { mutableStateOf(DeviceSecurityHelper.isIgnoringBatteryOptimizations(context)) }
    var overlayActive by remember { mutableStateOf(DeviceSecurityHelper.canDrawOverlays(context)) }
    val autoGpsReady = remember { DeviceSecurityHelper.hasWriteSecureSettings(context) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.count { it }
        Toast.makeText(context, "$granted/${results.size} runtime permissions granted", Toast.LENGTH_SHORT).show()
    }

    val adminLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        adminActive = DeviceSecurityHelper.isDeviceAdminActive(context)
    }

    val overlayLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        overlayActive = DeviceSecurityHelper.canDrawOverlays(context)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("1. Authentication & Trusted Contact", fontWeight = FontWeight.SemiBold)

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it },
                    label = { Text("New Secret PIN (stored as salted SHA-256)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { phoneInput = it },
                    label = { Text("Emergency Contact Phone (e.g., +919876543210)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        if (pinInput.isNotBlank() && pinInput.length < 4) {
                            Toast.makeText(context, "PIN must be at least 4 characters", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (pinInput.isNotBlank()) {
                            prefs.savePin(pinInput)
                            pinInput = ""
                        }
                        prefs.saveTrustedPhone(phoneInput)
                        prefs.appendLog("CONFIG_SAVED", "SETUP", "Security PIN/Contact updated.")
                        RemoteCommandMessagingService.syncTokenToCloud(context)
                        Toast.makeText(context, "Security Configuration Saved", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Configuration")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("2. Permissions, Overlay & Hardening", fontWeight = FontWeight.SemiBold)

                OutlinedButton(
                    onClick = {
                        val perms = buildList {
                            add(Manifest.permission.RECEIVE_SMS)
                            add(Manifest.permission.SEND_SMS)
                            add(Manifest.permission.ACCESS_FINE_LOCATION)
                            add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            add(Manifest.permission.READ_PHONE_STATE)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }.toTypedArray()
                        permLauncher.launch(perms)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Grant SMS, GPS, Phone & Notification Perms")
                }

                OutlinedButton(
                    onClick = {
                        overlayLauncher.launch(DeviceSecurityHelper.createOverlayPermissionIntent(context))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (overlayActive) "STOLEN Screen Banner: ACTIVE" else "Enable 'STOLEN' Screen Banner")
                }

                OutlinedButton(
                    onClick = {
                        adminLauncher.launch(DeviceSecurityHelper.createEnableAdminIntent(context))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (adminActive) "Device Admin: ACTIVE" else "Enable Device Admin (Remote Lock)")
                }

                OutlinedButton(
                    onClick = {
                        context.startActivity(DeviceSecurityHelper.createBatteryExemptionIntent(context))
                        batteryExempt = DeviceSecurityHelper.isIgnoringBatteryOptimizations(context)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.BatterySaver, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (batteryExempt) "Battery Unrestricted: YES" else "Disable Battery Optimization")
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = if (autoGpsReady) {
                        "Auto-Enable GPS via SMS: READY (WRITE_SECURE_SETTINGS granted)"
                    } else {
                        "Auto-Enable GPS via SMS: Locked by Android OS (keep Location ON, or grant WRITE_SECURE_SETTINGS once via ADB/Shizuku)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (autoGpsReady) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("3. Boot-Time SIM-Swap Guard", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Saves current SIM baseline; sends stealth GPS SMS if SIM changes after reboot.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = simProtection,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                val fp = DeviceSecurityHelper.readCurrentSimFingerprint(context)
                                if (fp == null) {
                                    Toast.makeText(context, "Grant Phone permission first", Toast.LENGTH_SHORT).show()
                                } else {
                                    prefs.saveSimFingerprint(fp)
                                    prefs.setSimProtectionEnabled(true)
                                    simProtection = true
                                    prefs.appendLog("SIM_BASELINE_SET", "SETUP", fp)
                                    Toast.makeText(context, "SIM Baseline Locked", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                prefs.setSimProtectionEnabled(false)
                                simProtection = false
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LogsTab() {
    val context = LocalContext.current
    val prefs = remember { SecurityPrefs(context) }
    var logs by remember { mutableStateOf(prefs.getLogs()) }
    val fmt = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Security Audit Trail", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row {
                IconButton(onClick = { logs = prefs.getLogs() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                }
                IconButton(onClick = {
                    prefs.clearLogs()
                    logs = emptyList()
                }) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear")
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (logs.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No security events recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(logs) { log ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(log.eventType, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text(
                                    fmt.format(Date(log.timestamp)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text("Source: ${log.source}", style = MaterialTheme.typography.labelMedium)
                            Text(log.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
