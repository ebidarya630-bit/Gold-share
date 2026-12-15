package com.golddrop.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.sin
import kotlin.math.cos
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

private const val GOLD_DROP_SERVICE_ID = "com.golddrop.app.nearby.v1"
private const val MAX_FOREGROUND_RECEIVE_BYTES = 250L * 1024L * 1024L
private val gold = Color(0xFFFFC45B)
private val night = Color(0xFF090A0D)
private val panel = Color(0xFF17191F)

private data class NearbyPeer(val id: String, val name: String)
private data class QueuedDropFile(val endpointId: String, val uri: Uri)

class NearbyTransferActivity : ComponentActivity() {
    private lateinit var manager: GoldDropNearbyManager
    private var currentMode = GoldDropPresenceService.ACTION_DISCOVER
    private var backgroundWasStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (GoldDropPresenceService.isActive) {
            startService(Intent(this, GoldDropPresenceService::class.java).setAction(GoldDropPresenceService.ACTION_PAUSE_FOR_FOREGROUND))
        }
        manager = GoldDropNearbyManager(this)
        currentMode = getSharedPreferences("gold_drop_background", MODE_PRIVATE)
            .getString("mode", GoldDropPresenceService.ACTION_DISCOVER) ?: GoldDropPresenceService.ACTION_DISCOVER
        setContent {
            val language = getSharedPreferences("gold_share_settings", MODE_PRIVATE).getString("language", "en") ?: "en"
            val fa = language == "fa"
            fun tr(en: String, faText: String) = if (fa) faText else en
            var status by remember { mutableStateOf(tr("Start a GOLD DROP session to share with a nearby phone.", "برای اشتراک‌گذاری با گوشی نزدیک، گلد دراپ را شروع کنید.")) }
            val peers = remember { mutableStateListOf<NearbyPeer>() }
            var pendingId by remember { mutableStateOf<String?>(null) }
            var pendingName by remember { mutableStateOf("") }
            var pendingDigits by remember { mutableStateOf("") }
            var connectedId by remember { mutableStateOf<String?>(null) }
            var pendingSharedUris by remember { mutableStateOf(extractSharedUris(intent)) }
            var selectedPeerId by remember { mutableStateOf<String?>(null) }
            var transferProgress by remember { mutableFloatStateOf(0f) }
            var transferLabel by remember { mutableStateOf("") }
            var receivedFile by remember { mutableStateOf<File?>(null) }
            var receivedFiles by remember {
                mutableStateOf(File(getExternalFilesDir(null), "Received").listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList())
            }
            var isScanning by remember { mutableStateOf(false) }
            var transferHistory by remember { mutableStateOf(getSharedPreferences("gold_drop_history", MODE_PRIVATE).getString("items", "").orEmpty().lines().filter { it.isNotBlank() }.take(20)) }
            fun addHistory(entry: String) {
                transferHistory = (listOf(entry) + transferHistory).take(20)
                getSharedPreferences("gold_drop_history", MODE_PRIVATE).edit().putString("items", transferHistory.joinToString("\n")).apply()
            }
            fun localizedStatus(message: String): String {
                if (!fa) return message
                return when {
                    message.startsWith("This phone is visible") -> "این گوشی برای دستگاه‌های نزدیک قابل مشاهده است."
                    message.startsWith("Searching for nearby") -> "در حال جستجوی گوشی‌های GOLD SHARE نزدیک…"
                    message.startsWith("Could not become discoverable:") -> "قابل‌شناسایی شدن فعال نشد: " + message.substringAfter(":")
                    message.startsWith("Discovery could not start:") -> "جستجو شروع نشد: " + message.substringAfter(":")
                    message.startsWith("Connection request failed:") -> "درخواست اتصال ناموفق بود: " + message.substringAfter(":")
                    message.startsWith("Could not accept connection:") -> "پذیرفتن اتصال ناموفق بود: " + message.substringAfter(":")
                    message.startsWith("CONNECTED ·") -> "متصل شد · " + message.substringAfter("·")
                    message == "Device disconnected." -> "دستگاه قطع شد."
                    message == "File received. Choose where to save it." -> "فایل دریافت شد. محل ذخیره را انتخاب کنید."
                    message == "Saved successfully." -> "فایل با موفقیت ذخیره شد."
                    message == "Disconnected." -> "اتصال قطع شد."
                    message == "File transfer failed or was canceled." -> "انتقال فایل ناموفق بود یا لغو شد."
                    message == "Nearby permissions are ready. Choose a GOLD DROP mode." -> "دسترسی‌ها آماده‌اند. روش GOLD DROP را انتخاب کنید."
                    message == "Some nearby permissions were denied. GOLD DROP could not start." -> "برخی دسترسی‌های لازم رد شدند و GOLD DROP شروع نشد."
                    message == "No app can open this file type." -> "برنامه‌ای برای باز کردن این نوع فایل پیدا نشد."
                    message.startsWith("Sending ") -> "در حال ارسال " + message.removePrefix("Sending ")
                    message.startsWith("Transfer failed:") -> "انتقال ناموفق بود: " + message.substringAfter(":")
                    message.startsWith("Could not prepare received file:") -> "آماده‌سازی فایل دریافتی ناموفق بود: " + message.substringAfter(":")
                    message.startsWith("Could not queue file:") -> "افزودن فایل به صف ناموفق بود: " + message.substringAfter(":")
                    message.startsWith("File send failed:") -> "ارسال فایل ناموفق بود: " + message.substringAfter(":")
                    else -> message
                }
            }

            DisposableEffect(Unit) {
                manager.listener = object : GoldDropNearbyManager.Listener {
                    override fun onStatus(message: String) { status = localizedStatus(message) }
                    override fun onPeerFound(id: String, name: String) {
                        val index = peers.indexOfFirst { it.id == id }
                        if (index >= 0) peers[index] = NearbyPeer(id, name) else peers.add(NearbyPeer(id, name))
                    }
                    override fun onPeerLost(id: String) {
                        peers.removeAll { it.id == id }
                        if (selectedPeerId == id) selectedPeerId = null
                    }
                    override fun onConnectionRequested(id: String, name: String, digits: String) {
                        pendingId = id
                        pendingName = name
                        pendingDigits = digits
                    }
                    override fun onConnected(id: String, name: String) {
                        connectedId = id
                        selectedPeerId = id
                        isScanning = false
                        pendingId = null
                        pendingDigits = ""
                        status = tr("CONNECTED · $name", "متصل شد · $name")
                        val sharedFiles = pendingSharedUris
                        if (sharedFiles.isNotEmpty()) {
                            manager.sendFiles(id, sharedFiles)
                            pendingSharedUris = emptyList()
                        }
                    }
                    override fun onDisconnected(id: String) {
                        if (connectedId == id) connectedId = null
                        status = tr("Device disconnected.", "دستگاه قطع شد.")
                    }
                    override fun onProgress(fileName: String, percent: Int, incoming: Boolean) {
                        transferProgress = percent / 100f
                        transferLabel = (if (incoming) tr("Receiving ", "دریافت ") else tr("Sending ", "ارسال ")) + fileName + " · $percent%"
                    }
                    override fun onReceived(file: File) {
                        receivedFile = file
                        receivedFiles = (listOf(file) + receivedFiles.filterNot { it.absolutePath == file.absolutePath }).sortedByDescending { it.lastModified() }
                        status = tr("File received. Choose where to save it.", "فایل دریافت شد. محل ذخیره را انتخاب کنید.")
                        transferProgress = 1f
                    }
                    override fun onTransferFinished(fileName: String, incoming: Boolean, success: Boolean) {
                        addHistory("${if (incoming) tr("Received", "دریافت شد") else tr("Sent", "ارسال شد")} · $fileName · ${if (success) tr("Complete", "کامل") else tr("Failed", "ناموفق")}")
                    }
                }
                onDispose { manager.stop() }
            }

            var pendingNearbyAction by remember { mutableStateOf<String?>(null) }
            val permissionsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
                val action = pendingNearbyAction
                pendingNearbyAction = null
                if (result.values.all { it }) {
                    when (action) {
                        "ADVERTISE" -> {
                            currentMode = GoldDropPresenceService.ACTION_ADVERTISE
                            getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putString("mode", currentMode).apply()
                            peers.clear()
                            selectedPeerId = null
                            runCatching { manager.startAdvertising() }
                                .onFailure { status = tr("Could not start discoverable mode: ${it.localizedMessage ?: "unknown error"}", "حالت قابل‌شناسایی فعال نشد: ${it.localizedMessage ?: "خطای نامشخص"}") }
                            isScanning = false
                        }
                        "DISCOVER" -> {
                            currentMode = GoldDropPresenceService.ACTION_DISCOVER
                            getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putString("mode", currentMode).apply()
                            peers.clear()
                            selectedPeerId = null
                            runCatching { manager.startDiscovery() }
                                .onFailure { status = tr("Could not start discovery: ${it.localizedMessage ?: "unknown error"}", "جستجو شروع نشد: ${it.localizedMessage ?: "خطای نامشخص"}") }
                            isScanning = true
                        }
                        else -> status = tr("Nearby permissions are ready. Choose a GOLD DROP mode.", "دسترسی‌ها آماده‌اند. روش GOLD DROP را انتخاب کنید.")
                    }
                } else {
                    status = tr("Some nearby permissions were denied. GOLD DROP could not start.", "برخی دسترسی‌های لازم رد شدند و GOLD DROP شروع نشد.")
                }
            }
            val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                if (uris.isNotEmpty() && connectedId != null) {
                    uris.forEach { uri ->
                        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    }
                    runCatching { manager.sendFiles(connectedId!!, uris) }
                        .onFailure { status = tr("Could not queue files: ${it.localizedMessage ?: "unknown error"}", "افزودن فایل‌ها به صف ناموفق بود: ${it.localizedMessage ?: "خطای نامشخص"}") }
                }
            }
            val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
                val file = receivedFile
                if (uri != null && file != null) {
                    runCatching {
                        contentResolver.openOutputStream(uri)?.use { output -> file.inputStream().use { input -> input.copyTo(output) } }
                            ?: error("Could not open destination")
                        status = tr("Saved successfully.", "فایل با موفقیت ذخیره شد.")
                    }.onFailure { status = tr("Save failed: ${it.localizedMessage ?: "unknown error"}", "ذخیره فایل ناموفق بود: ${it.localizedMessage ?: "خطای نامشخص"}") }
                }
            }

            fun prepareAnd(action: String) {
                val missing = manager.requiredPermissions().filter {
                    ContextCompat.checkSelfPermission(this@NearbyTransferActivity, it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isEmpty()) {
                    when (action) {
                        "ADVERTISE" -> {
                            currentMode = GoldDropPresenceService.ACTION_ADVERTISE
                            getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putString("mode", currentMode).apply()
                            peers.clear()
                            selectedPeerId = null
                            manager.startAdvertising()
                            isScanning = false
                        }
                        "DISCOVER" -> {
                            currentMode = GoldDropPresenceService.ACTION_DISCOVER
                            getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putString("mode", currentMode).apply()
                            peers.clear()
                            selectedPeerId = null
                            manager.startDiscovery()
                            isScanning = true
                        }
                    }
                } else {
                    pendingNearbyAction = action
                    status = tr("Allow nearby permissions. GOLD DROP will start automatically afterward.", "دسترسی‌های دستگاه‌های نزدیک را تأیید کنید تا GOLD DROP خودکار شروع شود.")
                    permissionsLauncher.launch(missing.toTypedArray())
                }
            }

            LaunchedEffect(pendingSharedUris) {
                if (pendingSharedUris.isNotEmpty()) prepareAnd("DISCOVER")
            }

            CompositionLocalProvider(LocalLayoutDirection provides if (fa) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            MaterialTheme(colorScheme = darkColorScheme(primary = gold, background = night, surface = panel, onSurface = Color.White, onBackground = Color.White)) {
                Column(Modifier.fillMaxSize().background(night).padding(20.dp)) {
                    Text("GOLD SHARE", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = Color.White)
                    Text(tr("GOLD DROP  ·  NEARBY SHARING", "گلد دراپ · اشتراک‌گذاری نزدیک"), style = MaterialTheme.typography.labelSmall, color = gold, letterSpacing = 2.sp)
                    if (pendingSharedUris.isNotEmpty()) {
                        Text(tr("Shared files are ready. Find a nearby phone to send them.", "فایل‌های انتخاب‌شده آماده‌اند. برای ارسال، گوشی نزدیک را پیدا کنید."), color = Color(0xFF62D6A0), style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(14.dp))
                    ConnectionWave(connected = connectedId != null, accent = gold)
                    Spacer(Modifier.height(8.dp))
                    GoldRadar(
                        peers = peers.toList(),
                        scanning = isScanning,
                        connected = connectedId != null,
                        selectedPeerId = selectedPeerId,
                        accent = gold,
                        fa = fa,
                        onSelect = { selectedPeerId = it }
                    )
                    val selectedPeer = peers.firstOrNull { it.id == selectedPeerId }
                    if (selectedPeer != null && connectedId == null) {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF211D15)), shape = RoundedCornerShape(16.dp)) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(tr("SELECTED DEVICE", "دستگاه انتخاب‌شده"), color = gold, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text(selectedPeer.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                                Button(onClick = { manager.requestConnection(selectedPeer.id) }) { Text(tr("Connect", "اتصال")) }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(status, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { prepareAnd("ADVERTISE") }, modifier = Modifier.weight(1f)) { Text(tr("Be discoverable", "قابل‌شناسایی شو")) }
                                OutlinedButton(onClick = { prepareAnd("DISCOVER") }, modifier = Modifier.weight(1f)) { Text(tr("Find devices", "پیدا کردن دستگاه‌ها")) }
                            }
                            OutlinedButton(onClick = { manager.stop(); peers.clear(); selectedPeerId = null; isScanning = false; status = tr("Discovery stopped.", "جستجو متوقف شد.") }, modifier = Modifier.fillMaxWidth()) { Text(tr("Stop / reset", "توقف و بازنشانی")) }
                        }
                    }
                    if (pendingId != null) {
                        Spacer(Modifier.height(14.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF292116)), shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(14.dp)) {
                                Text(tr("Connection request", "درخواست اتصال"), color = gold, fontWeight = FontWeight.Bold)
                                Text(tr("$pendingName wants to connect.", "$pendingName می‌خواهد متصل شود."), color = Color.White)
                                Spacer(Modifier.height(8.dp))
                                Text(tr("SECURITY CODE  $pendingDigits", "کد امنیتی  $pendingDigits"), color = gold, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge, letterSpacing = 2.sp)
                                Text(tr("Compare this code with the other phone. Accept only if both codes match.", "کد را با گوشی مقابل مقایسه کنید. فقط در صورت یکسان بودن، درخواست را بپذیرید."), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { manager.accept(pendingId!!); pendingId = null; pendingDigits = "" }, modifier = Modifier.weight(1f)) { Text(tr("Accept", "پذیرفتن")) }
                                    OutlinedButton(onClick = { manager.reject(pendingId!!); pendingId = null; pendingDigits = "" }, modifier = Modifier.weight(1f)) { Text(tr("Decline", "رد کردن")) }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(if (isScanning) tr("NEARBY DEVICES", "دستگاه‌های نزدیک") else tr("AVAILABLE DEVICES", "دستگاه‌های در دسترس"), color = gold, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(peers, key = { it.id }) { peer ->
                            Row(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(15.dp)).clickable {
                                selectedPeerId = peer.id
                            }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(peer.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                    Text(tr("Tap to request a secure connection", "برای درخواست اتصال امن لمس کنید"), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                }
                                Text("CONNECT  ›", color = gold, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (peers.isEmpty()) item {
                            Text(tr("No devices yet. On the second phone, install GOLD SHARE and choose the opposite role.", "هنوز دستگاهی پیدا نشده است. روی گوشی دوم GOLD SHARE را نصب کنید و حالت مخالف را انتخاب کنید."), color = Color.LightGray, modifier = Modifier.padding(vertical = 18.dp))
                        }
                    }
                    if (connectedId != null) {
                        Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(24.dp)) {
                            Column(Modifier.padding(17.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(color = Color(0x223DDC91), shape = CircleShape) {
                                        Text("✓", color = Color(0xFF62D6A0), modifier = Modifier.padding(11.dp), fontWeight = FontWeight.Black)
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(tr("SECURE CONNECTION ACTIVE", "اتصال امن برقرار است"), color = Color(0xFF62D6A0), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                                        Text(tr("You're ready to share", "آماده ارسال و دریافت هستید"), color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Spacer(Modifier.height(13.dp))
                                Text(tr("SEND A FILE", "ارسال فایل"), color = gold, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.2.sp)
                                Text(tr("Select one or several photos, videos, documents or other files. Each transfer is shown below with its live progress.", "یک یا چند عکس، ویدئو یا سند انتخاب کنید. پیشرفت هر انتقال در همین صفحه نمایش داده می‌شود."), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(9.dp))
                                Button(onClick = { filePicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(15.dp)) {
                                    Text(tr("↑   Choose files to send", "↑   انتخاب فایل برای ارسال"), fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("↓", color = gold, fontWeight = FontWeight.Black)
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(tr("RECEIVE FILES", "دریافت فایل‌ها"), color = gold, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp)
                                        Text(tr("Incoming files appear here automatically after the sender shares them.", "پس از ارسال توسط گوشی مقابل، فایل‌های دریافتی به‌صورت خودکار اینجا ظاهر می‌شوند."), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                if (transferLabel.isNotBlank()) {
                                    Spacer(Modifier.height(14.dp))
                                    Text(transferLabel, color = Color.White, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(6.dp))
                                    LinearProgressIndicator(progress = { transferProgress }, modifier = Modifier.fillMaxWidth(), color = gold, trackColor = Color(0xFF34363B))
                                }
                                Spacer(Modifier.height(14.dp))
                                OutlinedButton(onClick = { manager.cancelTransfers(); status = tr("Active transfers cancelled.", "انتقال‌های فعال لغو شدند.") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text(tr("Cancel active transfers", "لغو انتقال‌ها")) }
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(onClick = { manager.disconnect(); connectedId = null }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text(tr("End secure session", "پایان اتصال امن")) }
                            }
                        }
                    }
                    if (transferHistory.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(14.dp)) {
                                Text(tr("RECENT TRANSFERS", "انتقال‌های اخیر"), color = gold, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelMedium, letterSpacing = 1.sp)
                                Spacer(Modifier.height(8.dp))
                                transferHistory.take(8).forEach { entry ->
                                    Text(entry, color = Color.LightGray, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 3.dp))
                                }
                            }
                        }
                    }
                    if (receivedFiles.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF14251D)), shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(14.dp)) {
                                Text(tr("RECEIVED FILES", "فایل‌های دریافت‌شده"), color = Color(0xFF62D6A0), fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelMedium, letterSpacing = 1.sp)
                                Spacer(Modifier.height(8.dp))
                                receivedFiles.take(10).forEach { file ->
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                        Column(Modifier.weight(1f)) {
                                            Text(file.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(tr("${file.length() / 1024} KB · Ready to save", "${file.length() / 1024} کیلوبایت · آماده ذخیره"), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                        }
                                        val mime = java.net.URLConnection.guessContentTypeFromName(file.name) ?: "application/octet-stream"
                                        val fileUri = FileProvider.getUriForFile(this@NearbyTransferActivity, "${packageName}.files", file)
                                        TextButton(onClick = {
                                            val view = Intent(Intent.ACTION_VIEW).setDataAndType(fileUri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            runCatching { startActivity(view) }.onFailure { status = tr("No app can open this file type.", "برنامه‌ای برای باز کردن این نوع فایل پیدا نشد.") }
                                        }) { Text(tr("Open", "باز کردن")) }
                                        TextButton(onClick = {
                                            val share = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, fileUri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            startActivity(Intent.createChooser(share, "Share with…"))
                                        }) { Text(tr("Share", "اشتراک‌گذاری")) }
                                        TextButton(onClick = { receivedFile = file; savePicker.launch(file.name) }) { Text(tr("Save", "ذخیره")) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    override fun onStop() {
        if (!isFinishing && getSharedPreferences("gold_drop_background", MODE_PRIVATE).getBoolean("enabled", false)) {
            if (::manager.isInitialized) manager.stop()
            val intent = Intent(this, GoldDropPresenceService::class.java).setAction(currentMode)
            runCatching { ContextCompat.startForegroundService(this, intent) }
            backgroundWasStarted = true
        }
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        if (backgroundWasStarted) {
            startService(Intent(this, GoldDropPresenceService::class.java).setAction(GoldDropPresenceService.ACTION_PAUSE_FOR_FOREGROUND))
            backgroundWasStarted = false
            runCatching {
                if (currentMode == GoldDropPresenceService.ACTION_ADVERTISE) manager.startAdvertising()
                else manager.startDiscovery()
            }
        }
    }

    override fun onDestroy() {
        if (::manager.isInitialized) manager.stop()
        super.onDestroy()
    }
}

private fun extractSharedUris(intent: Intent): List<Uri> {
    val result = linkedSetOf<Uri>()
    intent.data?.let(result::add)
    intent.clipData?.let { clip ->
        for (index in 0 until clip.itemCount) clip.getItemAt(index).uri?.let(result::add)
    }
    @Suppress("DEPRECATION")
    when (intent.action) {
        Intent.ACTION_SEND -> (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)?.let(result::add)
        Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let(result::addAll)
    }
    return result.toList()
}

private class GoldDropNearbyManager(private val context: Context) {
    interface Listener {
        fun onStatus(message: String)
        fun onPeerFound(id: String, name: String)
        fun onPeerLost(id: String)
        fun onConnectionRequested(id: String, name: String, digits: String)
        fun onConnected(id: String, name: String)
        fun onDisconnected(id: String)
        fun onProgress(fileName: String, percent: Int, incoming: Boolean)
        fun onReceived(file: File)
        fun onTransferFinished(fileName: String, incoming: Boolean, success: Boolean)
    }

    var listener: Listener? = null
    private val client = Nearby.getConnectionsClient(context)
    private var endpointName = Build.MODEL ?: "Android device"
    private val pendingFiles = ConcurrentHashMap<Long, Payload>()
    private val fileNames = ConcurrentHashMap<Long, String>()
    private val completedFiles = ConcurrentHashMap<Long, Payload>()
    private val completedPayloadIds = ConcurrentHashMap.newKeySet<Long>()
    private val connected = ConcurrentHashMap.newKeySet<String>()
    private val endpointNames = ConcurrentHashMap<String, String>()
    private val outgoingNames = ConcurrentHashMap<Long, String>()
    private val outgoingEndpoints = ConcurrentHashMap<Long, String>()
    private val outgoingDescriptors = ConcurrentHashMap<Long, ParcelFileDescriptor>()
    private val activePayloadIds = ConcurrentHashMap.newKeySet<Long>()
    private val outgoingQueue = java.util.ArrayDeque<QueuedDropFile>()
    private var queueRunning = false

    fun requiredPermissions(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_ADVERTISE)
            add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val message = payload.asBytes()?.toString(Charsets.UTF_8) ?: return
                    val parts = message.split("|", limit = 3)
                    if (parts.size == 3 && parts[0] == "FILE") {
                        val id = parts[1].toLongOrNull() ?: return
                        fileNames[id] = parts[2]
                        finishFileIfReady(id)
                    }
                }
                Payload.Type.FILE -> {
                    pendingFiles[payload.id] = payload
                    activePayloadIds.add(payload.id)
                    if (completedPayloadIds.remove(payload.id)) completedFiles[payload.id] = payload
                    finishFileIfReady(payload.id)
                }
                else -> Unit
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            val payload = pendingFiles[update.payloadId]
            val incomingName = fileNames[update.payloadId]
            val outgoingName = outgoingNames[update.payloadId]
            val name = incomingName ?: outgoingName ?: "file"
            if (update.status == PayloadTransferUpdate.Status.IN_PROGRESS) {
                val total = update.totalBytes
                val percent = if (total > 0) ((update.bytesTransferred * 100) / total).toInt() else 0
                listener?.onProgress(name, percent, incoming = incomingName != null)
            } else if (update.status == PayloadTransferUpdate.Status.SUCCESS) {
                activePayloadIds.remove(update.payloadId)
                if (outgoingNames.containsKey(update.payloadId)) {
                    finishOutgoing(update.payloadId, true)
                } else if (payload?.type == Payload.Type.FILE) {
                    completedFiles[update.payloadId] = payload
                    finishFileIfReady(update.payloadId)
                } else {
                    completedPayloadIds.add(update.payloadId)
                    if (completedPayloadIds.size > 256) completedPayloadIds.clear()
                }
            } else if (update.status == PayloadTransferUpdate.Status.FAILURE || update.status == PayloadTransferUpdate.Status.CANCELED) {
                activePayloadIds.remove(update.payloadId)
                completedPayloadIds.remove(update.payloadId)
                if (outgoingNames.containsKey(update.payloadId)) finishOutgoing(update.payloadId, false)
                fileNames.remove(update.payloadId)?.let { listener?.onTransferFinished(it, true, false) }
                listener?.onStatus("File transfer failed or was canceled.")
            }
        }
    }

    private fun finishFileIfReady(id: Long) {
        val payload = completedFiles[id] ?: return
        val name = fileNames[id] ?: return
        val safeName = name.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120).ifBlank { "received_file" }
        val uri = payload.asFile()?.asUri() ?: return
        var target: File? = null
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("Received file is unavailable")
            val folder = File(context.getExternalFilesDir(null), "Received").apply { mkdirs() }
            var destination = File(folder, safeName)
            var suffix = 1
            while (destination.exists()) {
                val base = safeName.substringBeforeLast('.', safeName)
                val ext = safeName.substringAfterLast('.', "")
                destination = File(folder, if (ext.isBlank()) "$base ($suffix)" else "$base ($suffix).$ext")
                suffix++
            }
            target = destination
            input.use { source ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_FOREGROUND_RECEIVE_BYTES) { "File exceeds the 250 MB foreground receive limit" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            context.contentResolver.delete(uri, null, null)
            completedFiles.remove(id)
            pendingFiles.remove(id)
            fileNames.remove(id)
            listener?.onReceived(destination)
            listener?.onTransferFinished(destination.name, true, true)
        } catch (error: Exception) {
            target?.delete()
            completedFiles.remove(id)
            pendingFiles.remove(id)
            fileNames.remove(id)
            listener?.onTransferFinished(safeName, true, false)
            listener?.onStatus("Could not prepare received file: ${error.localizedMessage ?: "unknown error"}")
        }
    }

    private val lifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            endpointNames[endpointId] = info.endpointName
            listener?.onConnectionRequested(endpointId, info.endpointName, info.authenticationDigits)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                connected.add(endpointId)
                listener?.onConnected(endpointId, endpointNames[endpointId] ?: "Nearby device")
                client.stopAdvertising()
                client.stopDiscovery()
            } else {
                listener?.onStatus("Connection was not completed. Try again.")
            }
        }

        override fun onDisconnected(endpointId: String) {
            connected.remove(endpointId)
            endpointNames.remove(endpointId)
            synchronized(outgoingQueue) {
                val retained = outgoingQueue.filterNot { it.endpointId == endpointId }
                outgoingQueue.clear()
                retained.forEach { outgoingQueue.addLast(it) }
                if (outgoingQueue.isEmpty()) queueRunning = false
            }
            outgoingEndpoints.filterValues { it == endpointId }.keys.toList().forEach { finishOutgoing(it, false) }
            listener?.onDisconnected(endpointId)
        }
    }

    fun startAdvertising() {
        client.stopDiscovery()
        val options = AdvertisingOptions.Builder().setStrategy(Strategy.P2P_POINT_TO_POINT).build()
        client.startAdvertising(endpointName, GOLD_DROP_SERVICE_ID, lifecycleCallback, options)
            .addOnSuccessListener { listener?.onStatus("This phone is visible to nearby GOLD SHARE devices.") }
            .addOnFailureListener { listener?.onStatus("Could not become discoverable: ${it.localizedMessage}") }
    }

    fun startDiscovery() {
        client.stopAdvertising()
        val options = DiscoveryOptions.Builder().setStrategy(Strategy.P2P_POINT_TO_POINT).build()
        client.startDiscovery(GOLD_DROP_SERVICE_ID, object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                listener?.onPeerFound(endpointId, info.endpointName)
            }
            override fun onEndpointLost(endpointId: String) {
                listener?.onPeerLost(endpointId)
            }
        }, options).addOnSuccessListener {
            listener?.onStatus("Searching for nearby GOLD SHARE phones…")
        }.addOnFailureListener {
            listener?.onStatus("Discovery could not start: ${it.localizedMessage}")
        }
    }

    fun requestConnection(endpointId: String) {
        client.requestConnection(endpointName, endpointId, lifecycleCallback)
            .addOnFailureListener { listener?.onStatus("Connection request failed: ${it.localizedMessage}") }
    }

    fun accept(endpointId: String) {
        client.acceptConnection(endpointId, payloadCallback)
            .addOnFailureListener { listener?.onStatus("Could not accept connection: ${it.localizedMessage}") }
    }

    fun reject(endpointId: String) {
        client.rejectConnection(endpointId)
    }

    fun sendFiles(endpointId: String, uris: List<Uri>) {
        synchronized(outgoingQueue) {
            uris.forEach { outgoingQueue.addLast(QueuedDropFile(endpointId, it)) }
        }
        listener?.onStatus("${uris.size} file(s) added to the GOLD DROP transfer queue.")
        sendNextFile()
    }

    private fun sendNextFile() {
        val next = synchronized(outgoingQueue) {
            if (queueRunning) null
            else outgoingQueue.pollFirst()?.also { queueRunning = true }
        } ?: return
        try {
            sendSingleFile(next.endpointId, next.uri)
        } catch (error: Exception) {
            queueRunning = false
            listener?.onStatus("Could not queue file: ${error.localizedMessage ?: "unknown error"}")
            sendNextFile()
        }
    }

    private fun finishOutgoing(payloadId: Long, success: Boolean) {
        val name = outgoingNames.remove(payloadId) ?: return
        outgoingEndpoints.remove(payloadId)
        activePayloadIds.remove(payloadId)
        outgoingDescriptors.remove(payloadId)?.let { runCatching { it.close() } }
        listener?.onTransferFinished(name, false, success)
        if (!success) listener?.onStatus("Transfer failed: $name")
        queueRunning = false
        sendNextFile()
    }

    private fun sendSingleFile(endpointId: String, uri: Uri) {
        val details = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
                val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else -1L
                name to size
            } else null
        }
        val name = (details?.first ?: uri.lastPathSegment?.substringAfterLast('/') ?: "shared_file")
            .replace('|', '_').replace('\n', '_').replace('\r', '_').take(120).ifBlank { "shared_file" }
        val size = details?.second ?: -1L
        require(size < 0L || size <= MAX_FOREGROUND_RECEIVE_BYTES) {
            "This version supports files up to 250 MB per item."
        }
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Cannot open selected file")
        try {
            val payload = Payload.fromFile(descriptor)
            outgoingNames[payload.id] = name
            outgoingEndpoints[payload.id] = endpointId
            outgoingDescriptors[payload.id] = descriptor
            activePayloadIds.add(payload.id)
            val metadata = Payload.fromBytes("FILE|${payload.id}|$name".toByteArray(Charsets.UTF_8))
            client.sendPayload(endpointId, metadata).addOnFailureListener {
                client.cancelPayload(payload.id)
                finishOutgoing(payload.id, false)
                listener?.onStatus("Could not send file details: ${it.localizedMessage}")
            }
            client.sendPayload(endpointId, payload)
                .addOnSuccessListener { listener?.onStatus("Sending $name…") }
                .addOnFailureListener {
                    finishOutgoing(payload.id, false)
                    listener?.onStatus("File send failed: ${it.localizedMessage}")
                }
        } catch (error: Exception) {
            runCatching { descriptor.close() }
            throw error
        }
    }
    fun cancelTransfers() {
        synchronized(outgoingQueue) { outgoingQueue.clear(); queueRunning = false }
        activePayloadIds.toList().forEach { id -> client.cancelPayload(id) }
        activePayloadIds.clear()
        outgoingNames.keys.toList().forEach { finishOutgoing(it, false) }
    }

    fun disconnect() {
        cancelTransfers()
        connected.toList().forEach { client.disconnectFromEndpoint(it) }
        connected.clear()
        listener?.onStatus("Disconnected.")
    }

    fun stop() {
        activePayloadIds.toList().forEach { id -> runCatching { client.cancelPayload(id) } }
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        activePayloadIds.clear()
        completedPayloadIds.clear()
        completedFiles.clear()
        pendingFiles.clear()
        fileNames.clear()
        synchronized(outgoingQueue) { outgoingQueue.clear(); queueRunning = false }
        outgoingNames.clear()
        outgoingEndpoints.clear()
        outgoingDescriptors.values.forEach { runCatching { it.close() } }
        outgoingDescriptors.clear()
        connected.clear()
    }
}

 
@Composable
private fun ConnectionWave(connected: Boolean, accent: Color) {
    val transition = rememberInfiniteTransition(label = "goldDropWave")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (connected) 1900 else 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "waveTravel"
    )
    Canvas(Modifier.fillMaxWidth().height(116.dp)) {
        val w = size.width
        val h = size.height
        val headY = progress * h
        drawRect(
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                colors = listOf(accent.copy(alpha = if (connected) .22f else .08f), Color.Transparent),
                startY = 0f,
                endY = h * .72f
            ),
            size = size
        )
        for (ring in 0..2) {
            val y = (headY - ring * 22.dp.toPx()).coerceAtLeast(0f)
            if (headY >= ring * 22.dp.toPx()) {
                val path = Path().apply {
                    moveTo(0f, y)
                    val segments = 48
                    for (i in 0..segments) {
                        val x = w * i / segments
                        val ripple = sin((i.toFloat() / segments * Math.PI * 3.0) + ring * .8).toFloat()
                        val yy = y + ripple * (5.dp.toPx() + ring * 1.5.dp.toPx())
                        lineTo(x, yy)
                    }
                }
                drawPath(path, accent.copy(alpha = if (connected) .10f else .035f), style = Stroke(width = 13.dp.toPx()))
                drawPath(path, accent.copy(alpha = if (connected) .72f else .20f), style = Stroke(width = 1.7.dp.toPx()))
            }
        }
        drawCircle(
            color = accent.copy(alpha = if (connected) .8f else .28f),
            radius = if (connected) 4.dp.toPx() else 2.dp.toPx(),
            center = Offset(w / 2f, headY.coerceIn(2.dp.toPx(), h - 2.dp.toPx()))
        )
    }
}


@Composable
private fun GoldRadar(
    peers: List<NearbyPeer>,
    scanning: Boolean,
    connected: Boolean,
    selectedPeerId: String?,
    accent: Color,
    fa: Boolean = false,
    onSelect: (String) -> Unit
) {
    val transition = rememberInfiniteTransition(label = "goldRadar")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radarSweep"
    )
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("GOLD RADAR", color = accent, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelMedium, letterSpacing = 2.sp)
                Text(
                    when {
                        connected -> if (fa) "اتصال امن برقرار است" else "SECURE LINK ACTIVE"
                        scanning -> if (fa) "جستجوی زنده · ${peers.size} دستگاه" else "LIVE SCAN · ${peers.size} DEVICE(S) FOUND"
                        else -> if (fa) "آماده · برای جستجو شروع کنید" else "READY · START DISCOVERY TO SCAN"
                    },
                    color = if (connected) Color(0xFF62D6A0) else Color.LightGray,
                    style = MaterialTheme.typography.labelSmall
                )
            }
            Surface(color = accent.copy(alpha = if (scanning) .16f else .08f), shape = CircleShape) {
                Text(if (scanning) (if (fa) "● در حال جستجو" else "● SCANNING") else (if (fa) "○ آماده‌باش" else "○ STANDBY"), color = accent, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
        Canvas(
            Modifier.fillMaxWidth().height(184.dp)
                .pointerInput(peers, selectedPeerId) {
                    detectTapGestures { tap ->
                        val hitRadius = 30.dp.toPx()
                        val nearest = peers.mapIndexed { index, peer ->
                            val point = radarPeerCenter(index, peers.size, size.width.toFloat(), size.height.toFloat())
                            val dx = tap.x - point.x
                            val dy = tap.y - point.y
                            peer to (dx * dx + dy * dy)
                        }.filter { it.second <= hitRadius * hitRadius }.minByOrNull { it.second }
                        nearest?.first?.let { onSelect(it.id) }
                    }
                }
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = minOf(size.width * .42f, size.height * .44f)
            for (ring in 1..4) {
                drawCircle(
                    color = accent.copy(alpha = if (connected) .25f else .13f),
                    radius = radius * ring / 4f,
                    center = center,
                    style = Stroke(width = if (ring == 4) 1.4.dp.toPx() else 1.dp.toPx())
                )
            }
            drawLine(
                color = accent.copy(alpha = if (scanning) .82f else .25f),
                start = center,
                end = Offset(center.x + cos(sweep) * radius, center.y + sin(sweep) * radius),
                strokeWidth = 2.dp.toPx()
            )
            drawCircle(color = accent.copy(alpha = .07f), radius = radius * .32f, center = center)
            drawCircle(color = accent.copy(alpha = .18f), radius = 10.dp.toPx(), center = center)
            drawCircle(color = accent, radius = 4.dp.toPx(), center = center)
            peers.forEachIndexed { index, peer ->
                val point = radarPeerCenter(index, peers.size, size.width, size.height)
                val selected = peer.id == selectedPeerId
                val pointRadius = if (selected) 6.dp.toPx() else 4.dp.toPx()
                if (selected) {
                    drawCircle(color = accent.copy(alpha = .20f), radius = 18.dp.toPx(), center = point)
                    drawCircle(color = accent.copy(alpha = .75f), radius = 11.dp.toPx(), center = point, style = Stroke(width = 1.5.dp.toPx()))
                } else {
                    drawCircle(color = accent.copy(alpha = .18f), radius = 11.dp.toPx(), center = point)
                }
                drawCircle(color = accent, radius = pointRadius, center = point)
            }
        }
        Text(
            if (peers.isEmpty()) (if (fa) "هنوز دستگاه GOLD SHARE نزدیکی پیدا نشده است." else "No nearby GOLD SHARE device detected yet.") else (if (fa) "دستگاه را روی رادار یا از فهرست پایین انتخاب کنید." else "Tap a glowing device on the radar or select it from the list below."),
            color = Color.LightGray,
            style = MaterialTheme.typography.bodySmall
        )
        Text(if (fa) "موقعیت‌های رادار نمایشی هستند و فاصله یا جهت واقعی را اندازه‌گیری نمی‌کنند." else "Radar positions are visual indicators, not measured distance or direction.", color = Color(0xFF858891), style = MaterialTheme.typography.labelSmall)
    }
}

private fun radarPeerCenter(index: Int, count: Int, width: Float, height: Float): Offset {
    if (count <= 0) return Offset(width / 2f, height / 2f)
    val angle = (-Math.PI / 2.0) + (2.0 * Math.PI * index / count)
    val radius = minOf(width * .42f, height * .44f) * (0.66f + (index % 3) * .10f)
    return Offset(
        width / 2f + cos(angle).toFloat() * radius,
        height / 2f + sin(angle).toFloat() * radius
    )
}
