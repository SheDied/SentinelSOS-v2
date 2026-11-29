package com.project.sentinelsos

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.project.sentinelsos.data.SecurityPrefs
import com.project.sentinelsos.service.AntiTheftService
import com.project.sentinelsos.ui.theme.SentinelSOSTheme

class StolenAlertActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            SentinelSOSTheme {
                val isAlarmActive by AntiTheftService.isAlarmActive.collectAsState()
                LaunchedEffect(isAlarmActive) {
                    if (!isAlarmActive) {
                        finish()
                    }
                }
                StolenLockScreenCard(onDisarmed = { finish() })
            }
        }
    }
}

@Composable
private fun StolenLockScreenCard(onDisarmed: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { SecurityPrefs(context) }
    val trustedPhone = remember { prefs.getTrustedPhone() }
    var pinInput by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090D16))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF450A0A)),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(2.dp, Color(0xFFEF4444), RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color(0xFFFCA5A5),
                    modifier = Modifier.size(48.dp)
                )

                Text(
                    text = "STOLEN DEVICE",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.5.sp
                )

                Text(
                    text = "This phone has been marked stolen.\nLive GPS location & alarm are active.",
                    color = Color(0xFFFECACA),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium
                )

                if (trustedPhone.isNotBlank()) {
                    Text(
                        text = "Return / Owner Contact: $trustedPhone",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Spacer(Modifier.height(4.dp))

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { pinInput = it },
                    label = { Text("Owner PIN to Disarm") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        if (!prefs.hasPinConfigured() || prefs.verifyPin(pinInput)) {
                            val stopIntent = Intent(context, AntiTheftService::class.java).apply {
                                action = AntiTheftService.ACTION_STOP
                            }
                            context.startService(stopIntent)
                            prefs.appendLog("ALARM_STOPPED", "LOCKSCREEN_PIN", "Disarmed from STOLEN alert screen.")
                            onDisarmed()
                        } else {
                            Toast.makeText(context, "Incorrect PIN", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("DISARM ALARM", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
