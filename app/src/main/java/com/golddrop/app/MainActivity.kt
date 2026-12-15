package com.golddrop.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.sin
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.VideoView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

private data class ShareTheme(val name: String, val background: Color, val surface: Color, val accent: Color, val special: Boolean = false)

private val shareThemes = listOf(
    ShareTheme("Gold & Black", Color(0xFF08090C), Color(0xFF15171D), Color(0xFFFFC45B)),
    ShareTheme("Midnight Blue", Color(0xFF071321), Color(0xFF10243A), Color(0xFF65BDFF), true),
    ShareTheme("Emerald", Color(0xFF071712), Color(0xFF10271F), Color(0xFF55D6A4), true),
    ShareTheme("Royal Purple", Color(0xFF140D20), Color(0xFF251735), Color(0xFFC19AFF), true),
    ShareTheme("Crimson", Color(0xFF1B0B11), Color(0xFF2C141D), Color(0xFFFF788D), true),
    ShareTheme("Arctic", Color(0xFF0B171B), Color(0xFF17282D), Color(0xFF7BE2E5), true),
    ShareTheme("Rose Gold", Color(0xFF1C1210), Color(0xFF2C1D19), Color(0xFFE9A68D), true),
    ShareTheme("Silver", Color(0xFF111318), Color(0xFF22252D), Color(0xFFD8DEE9), true)
)

private val ink = Color(0xFFF6F3EC)
private val muted = Color(0xFFA8ABB4)

class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        val background = getSharedPreferences("gold_drop_background", MODE_PRIVATE)
        if (background.getBoolean("enabled", false) && !GoldDropPresenceService.isActive) {
            val mode = if (background.getBoolean("touch_mode", false)) GoldDropPresenceService.ACTION_TOUCH_MODE
                else background.getString("mode", GoldDropPresenceService.ACTION_ADVERTISE) ?: GoldDropPresenceService.ACTION_ADVERTISE
            runCatching {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, GoldDropPresenceService::class.java).setAction(mode)
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val enableTouchFromTile = intent?.getBooleanExtra("enable_gold_drop_touch", false) == true
        intent?.removeExtra("enable_gold_drop_touch")
        val prefs = getSharedPreferences("gold_drop_settings", MODE_PRIVATE)
        setContent {
            var selectedThemeName by remember { mutableStateOf(prefs.getString("theme", "Gold & Black") ?: "Gold & Black") }
            var waveStyle by remember { mutableStateOf(prefs.getString("wave_style", "Aurora") ?: "Aurora") }
            var customAccent by remember { mutableIntStateOf(prefs.getInt("custom_accent", 0xFFFFC45B.toInt())) }
            var customBackground by remember { mutableIntStateOf(prefs.getInt("custom_background", 0xFF08090C.toInt())) }
            var showCustom by remember { mutableStateOf(false) }
            var showIntro by remember { mutableStateOf(true) }
            var refreshKey by remember { mutableIntStateOf(0) }
            var language by remember { mutableStateOf(getSharedPreferences("gold_share_settings", MODE_PRIVATE).getString("language", "en") ?: "en") }
            var dropEnabled by remember { mutableStateOf(getSharedPreferences("gold_drop_background", MODE_PRIVATE).getBoolean("enabled", false)) }
            var dropMode by remember { mutableStateOf(getSharedPreferences("gold_drop_background", MODE_PRIVATE).getString("mode", GoldDropPresenceService.ACTION_ADVERTISE) ?: GoldDropPresenceService.ACTION_ADVERTISE) }
            var statusText by remember { mutableStateOf("Your device setup is ready to check.") }
            LaunchedEffect(Unit) {
                while (true) {
                    val backgroundState = getSharedPreferences("gold_drop_background", MODE_PRIVATE)
                    dropEnabled = backgroundState.getBoolean("enabled", false)
                    dropMode = backgroundState.getString("mode", GoldDropPresenceService.ACTION_ADVERTISE) ?: GoldDropPresenceService.ACTION_ADVERTISE
                    backgroundState.getString("last_error", null)?.let { failure ->
                        if (statusText != failure) statusText = failure
                    }
                    delay(1500)
                }
            }
            var bootVideoUri by remember { mutableStateOf(prefs.getString("boot_video_uri", null)?.let(Uri::parse)) }

            LaunchedEffect(showIntro) { if (showIntro) { delay(2600); showIntro = false } }
            val bootVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    bootVideoUri = uri
                    prefs.edit().putString("boot_video_uri", uri.toString()).apply()
                    showIntro = true
                }
            }

            val preset = shareThemes.firstOrNull { it.name == selectedThemeName } ?: shareThemes.first()
            val accent = if (selectedThemeName == "Custom") Color(customAccent) else preset.accent
            val bg = if (selectedThemeName == "Custom") Color(customBackground) else preset.background
            val surface = if (selectedThemeName == "Custom") Color(0xFF191B21) else preset.surface
            val scheme = darkColorScheme(
                primary = accent, onPrimary = Color(0xFF17120A), secondary = accent,
                background = bg, surface = surface, surfaceVariant = surface,
                onSurface = ink, onBackground = ink, onSurfaceVariant = muted
            )

            fun saveTheme(name: String, accentInt: Int? = null, bgInt: Int? = null) {
                selectedThemeName = name
                prefs.edit().putString("theme", name).apply()
                accentInt?.let { customAccent = it; prefs.edit().putInt("custom_accent", it).apply() }
                bgInt?.let { customBackground = it; prefs.edit().putInt("custom_background", it).apply() }
            }

            val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                statusText = if (granted) (if (language == "fa") "دسترسی دوربین برای استفاده از GOLD HAND آماده است." else "Camera permission is ready for an active GOLD HAND session.") else (if (language == "fa") "دسترسی دوربین تأیید نشد. می‌توانید آن را از تنظیمات اندروید فعال کنید." else "Camera permission was not granted. You can enable it in Android settings.")
                refreshKey++
            }
            var pendingBackgroundAction by remember { mutableStateOf<String?>(null) }
            val permissionsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
                val action = pendingBackgroundAction
                pendingBackgroundAction = null
                if (result.values.all { it }) {
                    if (action != null) {
                        val serviceIntent = Intent(this@MainActivity, GoldDropPresenceService::class.java).setAction(action)
                        runCatching { ContextCompat.startForegroundService(this@MainActivity, serviceIntent) }
                            .onSuccess { statusText = if (language == "fa") "دسترسی‌ها تأیید شد. حالت پس‌زمینه GOLD DROP در حال شروع است." else "Nearby permissions granted. GOLD DROP background mode is starting." }
                            .onFailure { statusText = if (language == "fa") "شروع GOLD DROP ناموفق بود: ${it.localizedMessage ?: "محدودیت سیستم"}" else "Could not start GOLD DROP: ${it.localizedMessage ?: "system restriction"}" }
                    } else {
                        statusText = if (language == "fa") "دسترسی دستگاه‌های نزدیک فعال شد." else "Nearby permissions are enabled."
                    }
                } else {
                    dropEnabled = false
                    getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
                    statusText = if (language == "fa") "بعضی دسترسی‌ها فعال نشدند؛ GOLD DROP شروع نشد." else "Some permissions are still off. GOLD DROP was not started."
                }
                refreshKey++
            }

            fun requestNearby() {
                val required = buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        add(Manifest.permission.BLUETOOTH_SCAN)
                        add(Manifest.permission.BLUETOOTH_ADVERTISE)
                        add(Manifest.permission.BLUETOOTH_CONNECT)
                    } else {
                        add(Manifest.permission.ACCESS_COARSE_LOCATION)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                    if (Build.VERSION.SDK_INT >= 33) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                        add(Manifest.permission.NEARBY_WIFI_DEVICES)
                    }
                }
                val missing = required.filter { ContextCompat.checkSelfPermission(this@MainActivity, it) != PackageManager.PERMISSION_GRANTED }
                if (missing.isEmpty()) { statusText = "All currently required nearby permissions are granted."; refreshKey++ }
                else permissionsLauncher.launch(missing.toTypedArray())
            }

            fun startBackgroundPresence(action: String) {
                dropEnabled = true
                getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit()
                    .putString("mode", action).putBoolean("enabled", true).remove("last_error").apply()
                val required = buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        add(Manifest.permission.BLUETOOTH_SCAN)
                        add(Manifest.permission.BLUETOOTH_ADVERTISE)
                        add(Manifest.permission.BLUETOOTH_CONNECT)
                    } else {
                        add(Manifest.permission.ACCESS_COARSE_LOCATION)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                    if (Build.VERSION.SDK_INT >= 33) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                        add(Manifest.permission.NEARBY_WIFI_DEVICES)
                    }
                }
                val missing = required.distinct().filter { ContextCompat.checkSelfPermission(this@MainActivity, it) != PackageManager.PERMISSION_GRANTED }
                if (missing.isNotEmpty()) {
                    pendingBackgroundAction = action
                    statusText = if (language == "fa") "دسترسی‌های خواسته‌شده را تأیید کنید تا GOLD DROP خودکار شروع شود." else "Allow the requested permissions. GOLD DROP will start automatically afterward."
                    permissionsLauncher.launch(missing.toTypedArray())
                    return
                }
                val serviceIntent = Intent(this@MainActivity, GoldDropPresenceService::class.java).setAction(action)
                runCatching { ContextCompat.startForegroundService(this@MainActivity, serviceIntent) }
                    .onSuccess { statusText = if (language == "fa") "فعال‌سازی حالت پس‌زمینه درخواست شد. برای توقف از اعلان دائمی استفاده کنید." else "Background presence requested. Use the ongoing notification to stop it." }
                    .onFailure { statusText = if (language == "fa") "شروع حالت پس‌زمینه ناموفق بود: " + (it.localizedMessage ?: "محدودیت سیستم") else "Could not start background presence: " + (it.localizedMessage ?: "system restriction") }
            }
            LaunchedEffect(enableTouchFromTile) {
                if (enableTouchFromTile) startBackgroundPresence(GoldDropPresenceService.ACTION_TOUCH_MODE)
            }

            fun stopBackgroundPresence() {
                startService(Intent(this@MainActivity, GoldDropPresenceService::class.java).setAction(GoldDropPresenceService.ACTION_STOP))
                dropEnabled = false
                getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
                statusText = if (language == "fa") "GOLD DROP خاموش شد." else "GOLD DROP has been turned off."
            }
            fun openBatterySettings() {
                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                runCatching { startActivity(intent) }.onFailure {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }

            fun openXiaomiAutostart() {
                val intent = Intent("miui.intent.action.OP_AUTO_START").apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    setPackage("com.miui.securitycenter")
                }
                runCatching { startActivity(intent) }.onFailure {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }

            val nearbyGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
                    .all { ContextCompat.checkSelfPermission(this@MainActivity, it) == PackageManager.PERMISSION_GRANTED }
            } else {
                val coarse = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                val fine = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                coarse && fine
            }
            val cameraGranted = ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            val notificationsGranted = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            val batteryUnrestricted = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || powerManager.isIgnoringBatteryOptimizations(packageName)

            CompositionLocalProvider(LocalLayoutDirection provides if (language == "fa") LayoutDirection.Rtl else LayoutDirection.Ltr) {
            MaterialTheme(colorScheme = scheme) {
                Box(Modifier.fillMaxSize().background(bg)) {
                    MainScreen(
                        themeName = selectedThemeName, accent = accent, surface = surface, bg = bg,
                        showCustom = showCustom, onToggleCustom = { showCustom = !showCustom },
                        onSelectTheme = { saveTheme(it) },
                        waveStyle = waveStyle, onSelectWaveStyle = { waveStyle = it; prefs.edit().putString("wave_style", it).apply() },
                        bootVideoSelected = bootVideoUri != null,
                        onChooseBootVideo = { bootVideoPicker.launch(arrayOf("video/*")) },
                        onResetBootVideo = { bootVideoUri = null; prefs.edit().remove("boot_video_uri").apply() },
                        onCustomAccent = { saveTheme("Custom", it) },
                        onCustomBackground = { saveTheme("Custom", bgInt = it) },
                        customAccent = customAccent, customBackground = customBackground,
                        nearbyGranted = nearbyGranted, cameraGranted = cameraGranted,
                        notificationsGranted = notificationsGranted, batteryUnrestricted = batteryUnrestricted,
                        statusText = statusText, refreshKey = refreshKey,
                        language = language, dropEnabled = dropEnabled, dropMode = dropMode,
                        onToggleLanguage = {
                            language = if (language == "en") "fa" else "en"
                            getSharedPreferences("gold_share_settings", MODE_PRIVATE).edit().putString("language", language).apply()
                            refreshKey++
                        },
                        onToggleDrop = { enabled ->
                            if (enabled) startBackgroundPresence(dropMode)
                            else stopBackgroundPresence()
                        },
                        onSelectDropMode = { mode ->
                            dropMode = mode
                            getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putString("mode", mode).apply()
                            if (dropEnabled) startBackgroundPresence(mode)
                        },
                        onActivate = { startBackgroundPresence(dropMode) },
                        onBackgroundAdvertise = { startBackgroundPresence(GoldDropPresenceService.ACTION_ADVERTISE) },
                        onBackgroundDiscover = { startBackgroundPresence(GoldDropPresenceService.ACTION_DISCOVER) },
                        onStopBackground = { stopBackgroundPresence() },
                        onCamera = {
                            if (cameraGranted) statusText = if (language == "fa") "دسترسی دوربین فعال است. GOLD HAND فقط هنگام اجرای نشست از دوربین استفاده می‌کند." else "Camera is already allowed. GOLD HAND uses the camera only during an active session."
                            else cameraLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onBattery = { openBatterySettings() },
                        onXiaomi = { openXiaomiAutostart() },
                        onAppSettings = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) },
                        onRefresh = { refreshKey++; statusText = if (language == "fa") "وضعیت دسترسی‌ها و باتری به‌روزرسانی شد." else "Device permissions and battery status refreshed." },
                        onOpenTransfer = { if (GoldDropPresenceService.isActive) startService(Intent(this@MainActivity, GoldDropPresenceService::class.java).setAction(GoldDropPresenceService.ACTION_PAUSE_FOR_FOREGROUND)); startActivity(Intent(this@MainActivity, NearbyTransferActivity::class.java).putExtra("wave_style", waveStyle)) },
                        onOpenGoldHand = { startActivity(Intent(this@MainActivity, GoldHandActivity::class.java)) }
                    )
                    AnimatedVisibility(visible = showIntro) {
                        BootIntro(accent = accent, background = bg, customMedia = bootVideoUri)
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun MainScreen(
    themeName: String, accent: Color, surface: Color, bg: Color,
    showCustom: Boolean, onToggleCustom: () -> Unit, onSelectTheme: (String) -> Unit,
    waveStyle: String, onSelectWaveStyle: (String) -> Unit,
    bootVideoSelected: Boolean, onChooseBootVideo: () -> Unit, onResetBootVideo: () -> Unit,
    onCustomAccent: (Int) -> Unit, onCustomBackground: (Int) -> Unit,
    customAccent: Int, customBackground: Int,
    nearbyGranted: Boolean, cameraGranted: Boolean, notificationsGranted: Boolean, batteryUnrestricted: Boolean,
    statusText: String, refreshKey: Int, language: String, dropEnabled: Boolean, dropMode: String,
    onToggleLanguage: () -> Unit, onToggleDrop: (Boolean) -> Unit, onSelectDropMode: (String) -> Unit, onActivate: () -> Unit,
    onBackgroundAdvertise: () -> Unit, onBackgroundDiscover: () -> Unit, onStopBackground: () -> Unit,
    onCamera: () -> Unit,
    onBattery: () -> Unit, onXiaomi: () -> Unit, onAppSettings: () -> Unit, onRefresh: () -> Unit, onOpenTransfer: () -> Unit, onOpenGoldHand: () -> Unit
) {
    val fa = language == "fa"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("GOLD SHARE", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, letterSpacing = 1.4.sp)
                Text(if (fa) "از خانواده گولد دراگون" else "A GOLD DRAGON BRAND", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                Text(if (fa) "نزدیک‌تر، متصل‌تر." else "A little closer. A lot more connected.", color = muted, style = MaterialTheme.typography.bodySmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                Image(painter = painterResource(R.drawable.gold_share_logo), contentDescription = "GOLD SHARE app logo", modifier = Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, accent.copy(alpha = .55f), RoundedCornerShape(16.dp)))
                TextButton(onClick = onToggleLanguage) { Text(if (fa) "English" else "فارسی") }
            }
        }
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(surface, bg, accent.copy(alpha = .13f))))
                .border(1.dp, accent.copy(alpha = .22f), RoundedCornerShape(28.dp)).padding(20.dp)
        ) {
            Column {
                Text(if (fa) "دنیای تو، رنگ‌های تو" else "YOUR WORLD. YOUR COLORS.", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                Spacer(Modifier.height(8.dp))
                Text(if (fa) "با یک لمس، اشتراک‌گذاری کن." else "Share in a touch.", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(if (fa) "گوشی‌های نزدیک را پیدا کن، امن متصل شو و فایل بفرست یا دریافت کن." else "Discover nearby phones, connect securely, then send or receive files.", color = muted, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniPill(if (fa) "گلد دراپ" else "GOLD DROP", accent)
                    MiniPill(if (fa) "گلد هند · حرکتی" else "GOLD HAND · GESTURE MODE", accent)
                }
            }
        }

        SectionTitle(if (fa) "ظاهر برنامه" else "Appearance", if (fa) "ظاهر GOLD SHARE را شخصی‌سازی کنید." else "Make GOLD SHARE yours.", accent)
        SurfaceCard(surface) {
            Text(if (fa) "پوسته انتخاب‌شده" else "Selected look", color = muted, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(4.dp))
            Text(themeName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            Text(if (fa) "پوسته‌های ویژه" else "SPECIAL THEMES", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(shareThemes) { item ->
                    Column(Modifier.width(78.dp).clickable { onSelectTheme(item.name) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(54.dp).clip(CircleShape).background(item.background).border(if (themeName == item.name) 2.dp else 1.dp, if (themeName == item.name) item.accent else Color.White.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(22.dp).clip(CircleShape).background(item.accent))
                            if (themeName == item.name) Text("✓", color = item.background, fontWeight = FontWeight.Black)
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(item.name, style = MaterialTheme.typography.labelSmall, color = if (themeName == item.name) accent else muted, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = onToggleCustom, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) {
                Text(if (fa) (if (showCustom) "بستن رنگ‌های سفارشی" else "ساخت رنگ دلخواه") else (if (showCustom) "Close custom colors" else "Create my own color"))
            }
            AnimatedVisibility(showCustom) {
                Column {
                    Spacer(Modifier.height(12.dp))
                    Text(if (fa) "رنگ تأکیدی" else "Accent", color = muted, style = MaterialTheme.typography.labelMedium)
                    ColorSwatches(onCustomAccent)
                    Spacer(Modifier.height(10.dp))
                    Text(if (fa) "پس‌زمینه" else "Background", color = muted, style = MaterialTheme.typography.labelMedium)
                    ColorSwatches(onCustomBackground, backgrounds = true)
                    Text(if (fa) "انتخاب شما به‌صورت خودکار در این دستگاه ذخیره می‌شود." else "Your selection is saved automatically on this device.", color = muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }


        SectionTitle(if (fa) "انیمیشن اتصال" else "Connection animation", if (fa) "نمایش موج نور هنگام اتصال دستگاه‌ها را انتخاب کنید." else "Choose how the light wave appears when devices connect.", accent)
        SurfaceCard(surface) {
            val waveOptions = listOf(
                "Aurora" to "Soft flowing light",
                "Pulse" to "A bright expanding pulse",
                "Stream" to "A fast traveling energy line"
            )
            waveOptions.forEach { option ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                        .background(if (waveStyle == option.first) accent.copy(alpha = .12f) else Color.Transparent)
                        .clickable { onSelectWaveStyle(option.first) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(accent.copy(alpha = .18f)), contentAlignment = Alignment.Center) {
                        Text(if (option.first == "Aurora") "〰" else if (option.first == "Pulse") "◎" else "➜", color = accent)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(option.first, fontWeight = FontWeight.SemiBold)
                        Text(option.second, color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                    if (waveStyle == option.first) Text("✓", color = accent, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.height(6.dp))
            }
            Text(if (fa) "انتخاب شما ذخیره می‌شود و در صفحه اتصال استفاده خواهد شد." else "Your choice is saved on this phone and used in the connection screen.", color = muted, style = MaterialTheme.typography.bodySmall)
        }
        SectionTitle(if (fa) "انیمیشن شروع" else "Boot animation", if (fa) "انیمیشن هنگام باز شدن برنامه را شخصی‌سازی کنید." else "Personalize the animation shown when GOLD SHARE opens.", accent)
        SurfaceCard(surface) {
            Text(if (fa) (if (bootVideoSelected) "یک انیمیشن از گالری انتخاب شده است." else "از انیمیشن موج نور پیش‌فرض GOLD SHARE استفاده می‌شود.") else (if (bootVideoSelected) "A gallery animation is selected." else "Using the built-in GOLD SHARE light-wave animation."), color = muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Button(onClick = onChooseBootVideo, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) { Text(if (fa) "انتخاب ویدئو از گالری" else "Choose boot video from gallery") }
            if (bootVideoSelected) OutlinedButton(onClick = onResetBootVideo, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) { Text(if (fa) "بازگشت به انیمیشن پیش‌فرض" else "Use default boot animation") }
            Text(if (fa) "یک ویدئوی کوتاه انتخاب کنید. ویدئو هنگام شروع بی‌صدا پخش می‌شود و انتخاب شما روی همین دستگاه ذخیره خواهد شد. فایل‌های فقط ابری ممکن است بدون اینترنت در دسترس نباشند." else "Choose a short video. It plays muted during startup and the selection is saved on this device. Some cloud-only items may not remain available offline.", color = muted, style = MaterialTheme.typography.bodySmall)
        }

        SectionTitle(if (fa) "راه‌اندازی دستگاه" else "Device activation", if (fa) "راه‌اندازی مرحله‌به‌مرحله با کنترل شما." else "A guided setup, with you in control.", accent)
        SurfaceCard(surface) {
            StatusRow(if (fa) "دستگاه‌های نزدیک" else "Nearby devices", if (fa) "مجوزهای شناسایی بلوتوث" else "Bluetooth discovery permissions", nearbyGranted, accent, fa)
            Spacer(Modifier.height(12.dp))
            StatusRow(if (fa) "اعلان‌ها" else "Notifications", if (fa) "برای نمایش وضعیت فعالیت پس‌زمینه" else "Needed for supported background service notices", notificationsGranted, accent, fa)
            Spacer(Modifier.height(12.dp))
            StatusRow(if (fa) "بهینه‌سازی باتری" else "Battery optimization", if (fa) "حالت بدون محدودیت به پایداری کمک می‌کند" else "Unrestricted mode helps reliability", batteryUnrestricted, accent, fa)
            Spacer(Modifier.height(12.dp))
            StatusRow(if (fa) "دوربین" else "Camera", if (fa) "فقط هنگام استفاده از GOLD HAND لازم است" else "Required while using an active GOLD HAND camera session", cameraGranted, accent, fa)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onActivate, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
                Text(if (fa) "شروع GOLD DROP" else "Start GOLD DROP", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) { Text(if (fa) "به‌روزرسانی وضعیت دستگاه" else "Refresh device status") }
            Text(statusText, color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }


        SectionTitle(if (fa) "روشن/خاموش GOLD DROP" else "GOLD DROP power", if (fa) "با یک کلید، حالت نزدیک را روشن یا خاموش کن." else "Turn nearby mode on or off with one switch.", accent)
        SurfaceCard(surface) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (dropEnabled) (if (fa) "روشن است" else "ON") else (if (fa) "خاموش است" else "OFF"), fontWeight = FontWeight.Bold, color = if (dropEnabled) Color(0xFF52D69A) else muted)
                    Text(if (dropMode == GoldDropPresenceService.ACTION_ADVERTISE) (if (fa) "در این حالت، گوشی‌های دیگر می‌توانند این دستگاه را پیدا کنند." else "In this mode, nearby GOLD SHARE phones can discover this device.") else (if (fa) "در این حالت، این گوشی دستگاه‌های دیگر را جستجو می‌کند." else "In this mode, this phone searches for other devices."), color = muted, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = dropEnabled, onCheckedChange = onToggleDrop)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onSelectDropMode(GoldDropPresenceService.ACTION_ADVERTISE) }, modifier = Modifier.weight(1f)) {
                    Text(if (fa) "آماده دریافت" else "Ready to receive")
                }
                OutlinedButton(onClick = { onSelectDropMode(GoldDropPresenceService.ACTION_DISCOVER) }, modifier = Modifier.weight(1f)) {
                    Text(if (fa) "جستجوی گوشی‌ها" else "Find phones")
                }
            }
            Text(if (dropMode == GoldDropPresenceService.ACTION_ADVERTISE) (if (fa) "حالت فعلی: این گوشی برای دیگران قابل مشاهده است." else "Mode: this phone is visible to others.") else (if (fa) "حالت فعلی: این گوشی در حال جستجوی دستگاه‌های دیگر است." else "Mode: this phone is searching for other devices."), color = muted, style = MaterialTheme.typography.bodySmall)
            Text(if (fa) "برای اتصال، یک گوشی روی «آماده دریافت» و گوشی دیگر روی «جستجوی گوشی‌ها» باشد." else "For a connection, set one phone to Ready to receive and the other to Find phones.", color = muted, style = MaterialTheme.typography.bodySmall)
        }
        SectionTitle(if (fa) "حریم خصوصی و دسترسی‌ها" else "Privacy & special access", if (fa) "فقط دسترسی‌های موردنیاز قابلیت‌ها را فعال کنید." else "Only enable what a feature genuinely needs.", accent)
        SurfaceCard(surface) {
            StatusRow(if (fa) "سرویس دسترس‌پذیری" else "Accessibility service", if (fa) "برای قابلیت‌های فعلی لازم نیست" else "Not required by the current GOLD SHARE features", true, accent, fa)
            Spacer(Modifier.height(10.dp))
            StatusRow(if (fa) "نمایش روی برنامه‌های دیگر" else "Display over other apps", if (fa) "برای انتقال فایل نزدیک لازم نیست" else "Not required for nearby file transfer", true, accent, fa)
            Spacer(Modifier.height(10.dp))
            Text(if (fa) "GOLD SHARE به دسترسی دسترس‌پذیری یا نمایش روی برنامه‌ها نیاز ندارد. مجوزها، دوربین، اعلان‌ها و تنظیمات باتری در کنترل شما هستند." else "GOLD SHARE does not ask for Accessibility or overlay access. Android permission prompts, camera access, notifications and battery settings remain under your control.", color = muted, style = MaterialTheme.typography.bodySmall)
        }

        SectionTitle(if (fa) "شیائومی / هایپر‌اواس" else "Xiaomi / HyperOS", if (fa) "تنظیمات تکمیلی برای پایداری بیشتر در پس‌زمینه." else "Extra steps for better background reliability.", accent)
        SurfaceCard(surface) {
            Text(if (fa) "در گوشی‌های شیائومی، تنظیمات باتری و شروع خودکار ممکن است جداگانه توسط هایپر‌اواس مدیریت شوند." else "On Xiaomi phones, battery and auto-start controls may be managed separately by HyperOS. These settings vary by device and software version.", color = muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onXiaomi, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) { Text(if (fa) "تنظیمات شروع خودکار شیائومی" else "Open Xiaomi auto-start settings") }
            OutlinedButton(onClick = onBattery, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) { Text(if (fa) "تنظیمات باتری اندروید" else "Open Android battery settings") }
            OutlinedButton(onClick = onAppSettings, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) { Text(if (fa) "تنظیمات برنامه GOLD SHARE" else "Open GOLD SHARE app settings") }
        }

        SectionTitle(if (fa) "اتصال واقعی به دستگاه نزدیک" else "Real nearby connection", if (fa) "یک دستگاه GOLD SHARE دیگر پیدا کنید و فایل بفرستید." else "Discover another GOLD SHARE device and transfer files.", accent)
        SurfaceCard(surface) {
            Text(if (fa) "دو گوشی اندرویدی را با ارتباط مستقیم و رمزگذاری‌شده متصل کنید. هر دو کاربر باید اتصال را تأیید کنند." else "Connect two Android phones using encrypted peer-to-peer transport. Both users must approve the connection.", color = muted, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onOpenTransfer, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) { Text(if (fa) "باز کردن صفحه اتصال GOLD SHARE" else "Open GOLD SHARE connection", fontWeight = FontWeight.Bold) }
        }

        SectionTitle(if (fa) "روش‌های اشتراک‌گذاری" else "Sharing modes", if (fa) "هر قابلیت فقط دسترسی موردنیاز خودش را درخواست می‌کند." else "Each mode asks only for what it needs.", accent)
        SurfaceCard(surface) {
            ModeCard("GOLD DROP", if (fa) "دستگاه‌های نزدیک را پیدا کنید، با تأیید امن متصل شوید و فایل بفرستید." else "Discover nearby devices, connect securely and transfer files.", if (fa) "راه‌اندازی دسترسی نزدیک" else "Set up nearby access", accent, fa, onActivate)
            HorizontalDivider(color = Color.White.copy(alpha = .08f), modifier = Modifier.padding(vertical = 14.dp))
            ModeCard("GOLD HAND", if (fa) "با مشت کردن دست، عکس، ویدئو یا فایل انتخاب‌شده را آماده کنید؛ گوشی مقابل با باز کردن کف دست، دریافت را تأیید می‌کند." else "Present a selected image, video or file with a fist; open your palm on the other phone to complete the handoff.", if (fa) "باز کردن GOLD HAND" else "Open GOLD HAND", accent, fa, onOpenGoldHand)
        }
        SectionTitle(if (fa) "گولد دراگون" else "GOLD DRAGON", if (fa) "برند سازنده GOLD SHARE." else "The brand behind GOLD SHARE.", accent)
        SurfaceCard(surface) {
            Image(
                painter = painterResource(R.drawable.gold_dragon_brand),
                contentDescription = "GOLD DRAGON brand emblem",
                modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(18.dp))
            )
            Spacer(Modifier.height(12.dp))
            Text(if (fa) "GOLD SHARE یکی از محصولات خانواده برند GOLD DRAGON است." else "GOLD SHARE is part of the GOLD DRAGON brand family.", color = muted, style = MaterialTheme.typography.bodySmall)
        }

        Text(if (fa) "کنترل نهایی مجوزها و محدودیت‌های پس‌زمینه همیشه در اختیار اندروید است. فعال‌سازی، دستگاه را آماده می‌کند اما پایداری دائمی در همه گوشی‌ها تضمین‌شدنی نیست." else "Android always keeps final control of permissions and background limits. Activation prepares the device; it cannot guarantee permanent background discovery on every phone.", color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 16.dp, bottom = 28.dp))
    }
}

@Composable
private fun BootIntro(accent: Color, background: Color, customMedia: Uri?) {
    val transition = rememberInfiniteTransition(label = "boot")
    val travel by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "bootWaveTravel"
    )
    val pulse by transition.animateFloat(
        initialValue = .72f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
        label = "bootPulse"
    )
    Box(Modifier.fillMaxSize().background(background), contentAlignment = Alignment.Center) {
        if (customMedia != null) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val video = remember(customMedia) { VideoView(context) }
            DisposableEffect(video) {
                video.setVideoURI(customMedia)
                video.setOnPreparedListener { player -> player.isLooping = true; player.setVolume(0f, 0f); player.start() }
                onDispose { runCatching { video.stopPlayback() } }
            }
            AndroidView(factory = { video }, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .30f)))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("GOLD SHARE", color = Color.White, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, letterSpacing = 2.4.sp)
                Text("CONNECTING WORLDS", color = accent, style = MaterialTheme.typography.labelSmall, letterSpacing = 2.2.sp)
            }
        } else {
        Canvas(Modifier.fillMaxSize()) {
            val headY = travel * size.height
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(accent.copy(alpha = .24f), Color.Transparent),
                    startY = 0f,
                    endY = size.height * .72f
                ),
                size = size
            )
            for (layer in 0..3) {
                val y = headY - layer * 24.dp.toPx()
                if (y >= 0f) {
                    val path = Path().apply {
                        moveTo(0f, y)
                        val segments = 64
                        for (i in 0..segments) {
                            val x = size.width * i / segments
                            val ripple = sin(i.toFloat() / segments * Math.PI * 3.0 + layer * .65).toFloat()
                            lineTo(x, y + ripple * (7.dp.toPx() + layer * 2.dp.toPx()))
                        }
                    }
                    drawPath(path, accent.copy(alpha = .10f), style = Stroke(width = 18.dp.toPx()))
                    drawPath(path, accent.copy(alpha = .68f), style = Stroke(width = 2.dp.toPx()))
                }
            }
            drawCircle(accent.copy(alpha = .9f), radius = 4.dp.toPx(), center = androidx.compose.ui.geometry.Offset(size.width / 2f, headY.coerceIn(2.dp.toPx(), size.height - 2.dp.toPx())))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(128.dp), contentAlignment = Alignment.Center) {
                repeat(3) { index ->
                    Box(Modifier.size((70 + index * 25).dp).alpha((.24f + pulse * .16f) / (index + 1)).border(1.5.dp, accent, CircleShape))
                }
                Image(painter = painterResource(R.drawable.gold_share_logo), contentDescription = "GOLD SHARE app logo", modifier = Modifier.size((82 * pulse).dp).clip(RoundedCornerShape(24.dp)))
            }
            Spacer(Modifier.height(22.dp))
            Text("GOLD SHARE", color = ink, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, letterSpacing = 2.4.sp)
            Spacer(Modifier.height(5.dp))
            Text("A GOLD DRAGON BRAND", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(Modifier.height(7.dp))
            Text("CONNECTING WORLDS", color = accent, style = MaterialTheme.typography.labelSmall, letterSpacing = 2.2.sp)
        }
        }
    }
}

@Composable
private fun SurfaceCard(surface: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(surface).border(1.dp, Color.White.copy(alpha = .06f), RoundedCornerShape(24.dp)).padding(16.dp), content = content)
}

@Composable
private fun SectionTitle(title: String, subtitle: String, accent: Color) {
    Column(Modifier.padding(top = 26.dp, bottom = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(subtitle, color = muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun MiniPill(label: String, accent: Color) {
    Box(Modifier.clip(CircleShape).background(accent.copy(alpha = .14f)).padding(horizontal = 12.dp, vertical = 7.dp)) {
        Text(label, color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatusRow(title: String, detail: String, enabled: Boolean, accent: Color, fa: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (enabled) Color(0xFF52D69A) else accent.copy(alpha = .8f)))
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, color = muted, style = MaterialTheme.typography.bodySmall)
        }
        Text(if (enabled) (if (fa) "آماده" else "Ready") else (if (fa) "نیازمند تنظیم" else "Setup"), color = if (enabled) Color(0xFF52D69A) else accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ColorSwatches(onPick: (Int) -> Unit, backgrounds: Boolean = false) {
    val colors = if (backgrounds) listOf(0xFF08090C, 0xFF071321, 0xFF071712, 0xFF140D20, 0xFF1B0B11, 0xFF101318, 0xFF211A12) else listOf(0xFFFFC45B, 0xFF65BDFF, 0xFF55D6A4, 0xFFC19AFF, 0xFFFF788D, 0xFF7BE2E5, 0xFFE9A68D, 0xFFD8DEE9, 0xFFFFFFFF)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 9.dp)) {
        items(colors) { value ->
            Box(Modifier.size(35.dp).clip(CircleShape).background(Color(value.toInt())).border(1.dp, Color.White.copy(alpha = .18f), CircleShape).clickable { onPick(value.toInt()) })
        }
    }
}

@Composable
private fun ModeCard(title: String, description: String, action: String, accent: Color, fa: Boolean, onClick: () -> Unit) {
    Column {
        Text(title, color = accent, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
        Text(description, color = muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text(action) }
    }
}
