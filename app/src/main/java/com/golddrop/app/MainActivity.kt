package com.golddrop.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

private data class DropTheme(val name: String, val background: Color, val accent: Color, val special: Boolean = false)

private val dropThemes = listOf(
    DropTheme("Gold & Black", Color(0xFF090A0D), Color(0xFFFFC247)),
    DropTheme("Midnight Blue", Color(0xFF081426), Color(0xFF58B8FF), true),
    DropTheme("Emerald", Color(0xFF071A16), Color(0xFF48D6A0), true),
    DropTheme("Royal Purple", Color(0xFF160D24), Color(0xFFBE91FF), true),
    DropTheme("Crimson", Color(0xFF200D12), Color(0xFFFF7185), true),
    DropTheme("Arctic", Color(0xFF101A20), Color(0xFF78E5E8), true),
    DropTheme("Rose Gold", Color(0xFF211511), Color(0xFFE9A68D), true),
    DropTheme("Silver", Color(0xFF17191D), Color(0xFFD4D9E2), true)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("gold_drop_settings", MODE_PRIVATE)
        setContent {
            var selectedThemeName by remember { mutableStateOf(prefs.getString("theme", "Gold & Black") ?: "Gold & Black") }
            var customAccent by remember { mutableStateOf(prefs.getInt("custom_accent", 0xFFFFC247.toInt())) }
            var showCustomColors by remember { mutableStateOf(false) }
            var permissionMessage by remember { mutableStateOf("Set up the access GOLD DROP needs on this device.") }
            var activationStep by remember { mutableStateOf("Not activated yet") }

            val selectedTheme = dropThemes.firstOrNull { it.name == selectedThemeName } ?: dropThemes.first()
            val accent = if (selectedThemeName == "Custom") Color(customAccent) else selectedTheme.accent
            val background = if (selectedThemeName == "Custom") Color(0xFF090A0D) else selectedTheme.background
            val scheme = darkColorScheme(
                primary = accent,
                onPrimary = Color(0xFF17120A),
                secondary = accent,
                background = background,
                surface = background.copy(red = (background.red + 0.045f).coerceAtMost(1f), green = (background.green + 0.045f).coerceAtMost(1f), blue = (background.blue + 0.045f).coerceAtMost(1f)),
                surfaceVariant = Color(0xFF202127),
                onSurface = Color(0xFFF5F3EE),
                onBackground = Color(0xFFF5F3EE),
                onSurfaceVariant = Color(0xFFB8B7BE)
            )

            fun saveTheme(name: String, color: Int? = null) {
                selectedThemeName = name
                prefs.edit().putString("theme", name).apply()
                if (color != null) {
                    customAccent = color
                    prefs.edit().putInt("custom_accent", color).apply()
                }
            }

            val cameraLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                permissionMessage = if (granted) "Camera access enabled. GOLD HAND can use it only during an active session." else "Camera access was declined. Allow it in Android Settings to use GOLD HAND."
            }

            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val allGranted = results.values.all { it }
                permissionMessage = if (allGranted) "Nearby-device permissions are enabled." else
                    "Some permissions were declined. You can enable them later in Android Settings."
                activationStep = if (allGranted) "Permissions checked" else "Needs your attention"
            }

            fun activateOnDevice() {
                val required = buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        add(Manifest.permission.BLUETOOTH_SCAN)
                        add(Manifest.permission.BLUETOOTH_ADVERTISE)
                        add(Manifest.permission.BLUETOOTH_CONNECT)
                    } else {
                        add(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                }
                val missing = required.filter {
                    ContextCompat.checkSelfPermission(this@MainActivity, it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isEmpty()) {
                    permissionMessage = "Nearby-device permissions are already enabled."
                    activationStep = "Permissions checked"
                } else {
                    permissionLauncher.launch(missing.toTypedArray())
                }
            }

            MaterialTheme(colorScheme = scheme) {
                Scaffold(containerColor = scheme.background) { padding ->
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("GOLD DROP", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                                Text("Share nearby. Keep control.", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                            }
                            Box(Modifier.size(42.dp).background(accent.copy(alpha = .14f), CircleShape), contentAlignment = Alignment.Center) {
                                Text("✦", color = accent, style = MaterialTheme.typography.headlineSmall)
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Text("Appearance", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Choose the look that feels right.", color = scheme.onSurfaceVariant)
                        Spacer(Modifier.height(14.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant), shape = RoundedCornerShape(22.dp)) {
                            Column(Modifier.padding(16.dp)) {
                                Text("Default theme", fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(10.dp))
                                ThemeChoice("Gold & Black", Color(0xFFFFC247), selectedThemeName == "Gold & Black") { saveTheme("Gold & Black") }
                                Spacer(Modifier.height(12.dp))
                                Text("Special themes", fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(10.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(dropThemes.filter { it.special }) { theme ->
                                        Column(
                                            Modifier.width(76.dp).clickable { saveTheme(theme.name) },
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(Modifier.size(48.dp).background(theme.background, CircleShape), contentAlignment = Alignment.Center) {
                                                Box(Modifier.size(20.dp).background(theme.accent, CircleShape))
                                                if (selectedThemeName == theme.name) Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
                                            }
                                            Spacer(Modifier.height(5.dp))
                                            Text(theme.name, style = MaterialTheme.typography.labelSmall, color = if (selectedThemeName == theme.name) accent else scheme.onSurfaceVariant, maxLines = 1)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                OutlinedButton(onClick = { showCustomColors = !showCustomColors }, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (showCustomColors) "Hide custom colors" else "Choose your own color")
                                }
                                if (showCustomColors) {
                                    Spacer(Modifier.height(12.dp))
                                    Text("Accent color", style = MaterialTheme.typography.labelLarge)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 10.dp)) {
                                        items(listOf(0xFFFFC247, 0xFF58B8FF, 0xFF48D6A0, 0xFFBE91FF, 0xFFFF7185, 0xFF78E5E8, 0xFFE9A68D, 0xFFD4D9E2)) { value ->
                                            val color = Color(value)
                                            Box(
                                                Modifier.size(34.dp).background(color, CircleShape)
                                                    .clickable { saveTheme("Custom", value.toInt()) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (selectedThemeName == "Custom" && customAccent == value.toInt()) Text("✓", color = Color.Black)
                                            }
                                        }
                                    }
                                    Text("Custom colors are saved on this device.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                                }
                            }
                        }

                        Spacer(Modifier.height(22.dp))
                        Text("Device activation", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Prepare Android so nearby sharing can work reliably.", color = scheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant), shape = RoundedCornerShape(22.dp)) {
                            Column(Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("1", color = accent, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Nearby-device permissions", fontWeight = FontWeight.SemiBold)
                                        Text("Bluetooth access and notifications when needed.", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text("●", color = accent)
                                }
                                Spacer(Modifier.height(12.dp))
                                Button(onClick = { activateOnDevice() }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Activate on this device")
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(permissionMessage, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Color.White.copy(alpha = .10f))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("2", color = accent, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Background & battery", fontWeight = FontWeight.SemiBold)
                                        Text("Review Android battery restrictions manually.", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                        runCatching { startActivity(intent) }.onFailure {
                                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Open battery settings") }
                                Spacer(Modifier.height(6.dp))
                                Text("Choose GOLD DROP and allow unrestricted background use if Android offers that option. The choice stays under your control.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(
                                    onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Open app permissions") }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Spacer(Modifier.height(22.dp))
                        Text("Sharing modes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(16.dp)) {
                                Text("GOLD TOUCH", fontWeight = FontWeight.Bold, color = accent)
                                Text("Prepare nearby Bluetooth discovery.", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { activateOnDevice() }, modifier = Modifier.fillMaxWidth()) { Text("Set up GOLD TOUCH") }
                                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Color.White.copy(alpha = .10f))
                                Text("GOLD HAND", fontWeight = FontWeight.Bold, color = accent)
                                Text("Camera access is requested only when you choose to start gesture detection.", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(
                                    onClick = {
                                        val granted = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                                        if (granted) permissionMessage = "Camera access is already enabled. Gesture detection will run only in an active session."
                                        else cameraLauncher.launch(Manifest.permission.CAMERA)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Set up GOLD HAND") }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Android keeps final control of permissions and background restrictions. GOLD DROP cannot silently grant access or guarantee always-on discovery when the system restricts background activity.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeChoice(label: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(if (selected) color.copy(alpha = .12f) else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(28.dp).background(color, CircleShape))
        Spacer(Modifier.width(12.dp))
        Text(label, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
        if (selected) Text("✓", color = color, fontWeight = FontWeight.Bold)
    }
}
