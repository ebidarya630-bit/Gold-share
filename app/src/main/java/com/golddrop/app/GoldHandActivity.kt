package com.golddrop.app

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.*
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val GOLD_HAND_SERVICE_ID = "com.golddrop.app.goldhand.v1"
private const val HAND_MODEL_URL = "https://storage.googleapis.com/mediapipe-models/gesture_recognizer/gesture_recognizer/float16/1/gesture_recognizer.task"
private const val HAND_MAX_FILE_BYTES = 250L * 1024L * 1024L
private val handGold = Color(0xFFFFC45B)
private val handBg = Color(0xFF08090C)
private val handPanel = Color(0xFF17191F)

private data class HandPeer(val id: String, val name: String)
private data class HandReceivedFile(val file: File, val mime: String)

class GoldHandActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val incoming = readSharedUris(intent)
        setContent {
            GoldHandScreen(
                initialUris = incoming,
                onFinish = { finish() }
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun readSharedUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            )
            Intent.ACTION_SEND_MULTIPLE -> {
                if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                else (intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty())
            }
            else -> emptyList()
        }
    }
}

@Composable
private fun GoldHandScreen(initialUris: List<Uri>, onFinish: () -> Unit) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val client = remember { Nearby.getConnectionsClient(context) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val selectedUris = remember { mutableStateListOf<Uri>().apply { addAll(initialUris) } }
    val peers = remember { mutableStateListOf<HandPeer>() }
    val received = remember {
        mutableStateListOf<HandReceivedFile>().apply {
            val folder = File(context.getExternalFilesDir(null), "GoldHandReceived")
            folder.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }?.forEach { file ->
                add(HandReceivedFile(file, java.net.URLConnection.guessContentTypeFromName(file.name) ?: "application/octet-stream"))
            }
        }
    }
    var status by remember { mutableStateOf("Choose a file or share one here from Gallery, Photos, Files or another app.") }
    var role by remember { mutableStateOf("NONE") }
    var connectedId by remember { mutableStateOf<String?>(null) }
    var pendingId by remember { mutableStateOf<String?>(null) }
    var pendingName by remember { mutableStateOf("") }
    var authDigits by remember { mutableStateOf("") }
    var modelReady by remember { mutableStateOf(false) }
    var modelLoading by remember { mutableStateOf(true) }
    var modelLoadAttempt by remember { mutableIntStateOf(0) }
    var modelError by remember { mutableStateOf("") }
    var cameraGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var cameraSessionActive by remember { mutableStateOf(false) }
    var nearbyGranted by remember { mutableStateOf(false) }
    var remoteReady by remember { mutableStateOf(false) }
    var localGesture by remember { mutableStateOf("No hand detected") }
    var fileReadyAnimation by remember { mutableStateOf(false) }
    var transferMessage by remember { mutableStateOf("") }
    var recognizer by remember { mutableStateOf<GestureRecognizer?>(null) }
    val outgoing = remember { ConcurrentHashMap<Long, android.os.ParcelFileDescriptor>() }
    val incomingNames = remember { ConcurrentHashMap<Long, Pair<String, String>>() }
    val incomingPayloads = remember { ConcurrentHashMap<Long, Payload>() }
    val completedPayloads = remember { ConcurrentHashMap.newKeySet<Long>() }
    var pendingSave by remember { mutableStateOf<HandReceivedFile?>(null) }
    val transferHistory = remember {
        mutableStateListOf<String>().apply {
            addAll(context.getSharedPreferences("gold_hand_history", android.content.Context.MODE_PRIVATE)
                .getString("items", "").orEmpty().lines().filter { it.isNotBlank() }.take(30))
        }
    }
    fun recordHistory(entry: String) {
        transferHistory.add(0, entry)
        while (transferHistory.size > 30) transferHistory.removeAt(transferHistory.lastIndex)
        context.getSharedPreferences("gold_hand_history", android.content.Context.MODE_PRIVATE)
            .edit().putString("items", transferHistory.joinToString("\n")).apply()
    }
    val outgoingNames = remember { ConcurrentHashMap<Long, String>() }
    val handSendQueue = remember { java.util.ArrayDeque<Uri>() }

    val nearbyPermissions = remember {
        buildList {
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (android.os.Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (android.os.Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        nearbyGranted = nearbyPermissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        status = if (result.values.all { it }) "Permissions ready. Choose your GOLD HAND role." else "Some permissions were declined. Enable them in Android settings to continue."
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri -> runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            selectedUris.clear()
            selectedUris.addAll(uris)
            status = "${uris.size} file(s) selected. Prepare to send."
        }
    }
    val savePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val item = pendingSave
        if (uri != null && item != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out -> item.file.inputStream().use { it.copyTo(out) } }
                    ?: error("Cannot open destination")
                status = "Saved ${item.file.name} to your selected location."
            }.onFailure { status = "Save failed: ${it.localizedMessage}" }
        }
        pendingSave = null
    }

    fun requestPermissions() {
        val missing = nearbyPermissions.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED } +
            listOf(Manifest.permission.CAMERA).filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            nearbyGranted = true
            cameraGranted = true
        } else permissionLauncher.launch(missing.distinct().toTypedArray())
    }

    fun stopNearby() {
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        connectedId = null
        pendingId = null
        peers.clear()
        role = "NONE"
        cameraSessionActive = false
        remoteReady = false
        fileReadyAnimation = false
        outgoing.values.forEach { runCatching { it.close() } }
        outgoing.clear()
        outgoingNames.clear()
        handSendQueue.clear()
        incomingPayloads.clear()
        incomingNames.clear()
        completedPayloads.clear()
        status = "GOLD HAND session ended."
    }

    fun finishIncoming(id: Long) {
        val payload = incomingPayloads[id] ?: return
        val metadata = incomingNames[id] ?: return
        if (id !in completedPayloads) return
        val uri = payload.asFile()?.asUri() ?: return
        val safeName = metadata.first.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120).ifBlank { "shared_file" }
        var target: File? = null
        try {
            val source = context.contentResolver.openInputStream(uri) ?: error("Incoming file is unavailable")
            val folder = File(context.getExternalFilesDir(null), "GoldHandReceived").apply { mkdirs() }
            var destination = File(folder, safeName)
            var suffix = 1
            while (destination.exists()) {
                val base = safeName.substringBeforeLast('.', safeName)
                val ext = safeName.substringAfterLast('.', "")
                destination = File(folder, if (ext.isBlank()) "$base ($suffix)" else "$base ($suffix).$ext")
                suffix++
            }
            target = destination
            source.use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= HAND_MAX_FILE_BYTES) { "File exceeds the 250 MB GOLD HAND limit" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            context.contentResolver.delete(uri, null, null)
            received.add(0, HandReceivedFile(destination, metadata.second))
            recordHistory("Received · ${destination.name}")
            status = "Received: ${destination.name}. Choose Open, Save or Share."
            incomingPayloads.remove(id)
            incomingNames.remove(id)
            completedPayloads.remove(id)
        } catch (error: Exception) {
            target?.delete()
            incomingPayloads.remove(id)
            incomingNames.remove(id)
            completedPayloads.remove(id)
            status = "Could not store received file: ${error.localizedMessage ?: "unknown error"}"
        }
    }

    fun sendNextHandFile(endpointId: String) {
        if (outgoing.isNotEmpty()) return
        val uri = handSendQueue.pollFirst()
        if (uri == null) {
            transferMessage = "All queued GOLD HAND files have been processed."
            return
        }
        var pfd: android.os.ParcelFileDescriptor? = null
        try {
            val size = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else -1L
                } else -1L
            } ?: -1L
            require(size < 0L || size <= HAND_MAX_FILE_BYTES) { "Files must be 250 MB or smaller." }
            pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: error("File unavailable")
            val name = queryDisplayName(context, uri).replace("|", "_").replace("\n", "_").replace("\r", "_").take(120)
            val mime = (context.contentResolver.getType(uri) ?: "application/octet-stream").replace("|", "_").replace("\n", "_").replace("\r", "_")
            val filePayload = Payload.fromFile(pfd)
            outgoing[filePayload.id] = pfd
            outgoingNames[filePayload.id] = name
            val metadata = Payload.fromBytes("GHFILE|${filePayload.id}|$name|$mime".toByteArray(Charsets.UTF_8))
            client.sendPayload(endpointId, metadata).addOnFailureListener {
                client.cancelPayload(filePayload.id)
                outgoing.remove(filePayload.id)?.let { fd -> runCatching { fd.close() } }
                if (outgoingNames.remove(filePayload.id) != null) {
                    recordHistory("Failed · $name")
                    transferMessage = "Could not send file details: ${it.localizedMessage}"
                    sendNextHandFile(endpointId)
                }
            }
            client.sendPayload(endpointId, filePayload).addOnSuccessListener {
                transferMessage = "Sending $name…"
            }.addOnFailureListener {
                outgoing.remove(filePayload.id)?.let { fd -> runCatching { fd.close() } }
                if (outgoingNames.remove(filePayload.id) != null) {
                    recordHistory("Failed · $name")
                    transferMessage = "File send failed: ${it.localizedMessage}"
                    sendNextHandFile(endpointId)
                }
            }
        } catch (error: Exception) {
            pfd?.let { runCatching { it.close() } }
            recordHistory("Failed · ${queryDisplayName(context, uri)}")
            val errorMessage = error.localizedMessage ?: "unknown error"
            transferMessage = "Could not prepare file: $errorMessage"
            sendNextHandFile(endpointId)
        }
    }

    val payloadCallback = remember {
        object : PayloadCallback() {
            override fun onPayloadReceived(endpointId: String, payload: Payload) {
                when (payload.type) {
                    Payload.Type.BYTES -> {
                        val parts = String(payload.asBytes() ?: return, Charsets.UTF_8).split("|", limit = 4)
                        if (parts.size == 4 && parts[0] == "GHFILE") {
                            val id = parts[1].toLongOrNull() ?: return
                            incomingNames[id] = parts[2] to parts[3]
                            finishIncoming(id)
                        } else if (parts.size >= 2 && parts[0] == "GH") {
                            when (parts[1]) {
                                "READY" -> {
                                    if (role == "RECEIVE" && connectedId == endpointId) {
                                        remoteReady = true
                                        status = "Sender presented the file. Open your palm in front of THIS receiver phone's camera to accept."
                                    }
                                }
                                "RELEASE" -> {
                                    if (role == "SEND" && connectedId == endpointId && fileReadyAnimation) {
                                        status = "Receiver opened their palm. Starting the GOLD HAND file queue…"
                                        handSendQueue.clear()
                                        selectedUris.forEach { handSendQueue.addLast(it) }
                                        sendNextHandFile(endpointId)
                                        fileReadyAnimation = false
                                    }
                                }
                            }
                        }
                    }
                    Payload.Type.FILE -> {
                        incomingPayloads[payload.id] = payload
                        finishIncoming(payload.id)
                    }
                    else -> Unit
                }
            }

            override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
                when (update.status) {
                    PayloadTransferUpdate.Status.IN_PROGRESS -> transferMessage = "Transferring · ${update.bytesTransferred} / ${update.totalBytes} bytes"
                    PayloadTransferUpdate.Status.SUCCESS -> {
                        outgoing.remove(update.payloadId)?.let { runCatching { it.close() } }
                        val sentName = outgoingNames.remove(update.payloadId)
                        if (sentName != null) {
                            recordHistory("Sent · $sentName")
                            transferMessage = "Sent successfully: $sentName"
                            sendNextHandFile(endpointId)
                        } else {
                            completedPayloads.add(update.payloadId)
                            if (completedPayloads.size > 256) completedPayloads.clear()
                            if (incomingPayloads.containsKey(update.payloadId)) finishIncoming(update.payloadId)
                        }
                    }
                    PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED -> {
                        outgoing.remove(update.payloadId)?.let { runCatching { it.close() } }
                        val failedName = outgoingNames.remove(update.payloadId)
                        if (failedName != null) {
                            recordHistory("Failed · $failedName")
                            transferMessage = "Transfer failed or was canceled."
                            sendNextHandFile(endpointId)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    val lifecycleCallback = remember {
        object : ConnectionLifecycleCallback() {
            override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
                pendingId = endpointId
                pendingName = info.endpointName
                authDigits = info.authenticationDigits
                status = "Compare the security code on both phones before accepting."
            }
            override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
                if (result.status.isSuccess) {
                    connectedId = endpointId
                    pendingId = null
                    status = "GOLD HAND connected securely to ${pendingName.ifBlank { "nearby device" }}."
                } else {
                    pendingId = null
                    status = "Connection was not completed."
                }
            }
            override fun onDisconnected(endpointId: String) {
                if (connectedId == endpointId) connectedId = null
                remoteReady = false
                handSendQueue.clear()
                outgoing.values.forEach { runCatching { it.close() } }
                outgoing.clear()
                outgoingNames.clear()
                status = "The other device disconnected."
            }
        }
    }

    LaunchedEffect(modelLoadAttempt) {
        modelLoading = true
        try {
            val loaded = withContext(Dispatchers.IO) {
                val model = File(context.filesDir, "gold_hand_gesture_recognizer.task")
                if (!model.exists() || model.length() < 5_000_000L) {
                    val temporary = File(context.cacheDir, "gold_hand_gesture_recognizer.download")
                    temporary.delete()
                    val connection = (URL(HAND_MODEL_URL).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15000
                        readTimeout = 60000
                        requestMethod = "GET"
                    }
                    try {
                        connection.inputStream.use { input -> temporary.outputStream().use { output -> input.copyTo(output) } }
                        require(temporary.length() > 5_000_000L) { "Gesture model download was incomplete." }
                        if (model.exists()) model.delete()
                        require(temporary.renameTo(model)) { "Could not install gesture model." }
                    } finally { connection.disconnect(); temporary.delete() }
                }
                val bytes = model.readBytes()
                val buffer = ByteBuffer.allocateDirect(bytes.size).apply { put(bytes); rewind() }
                val base = BaseOptions.builder().setModelAssetBuffer(buffer).build()
                val options = GestureRecognizer.GestureRecognizerOptions.builder()
                    .setBaseOptions(base)
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumHands(1)
                    .build()
                GestureRecognizer.createFromOptions(context, options)
            }
            recognizer = loaded
            modelReady = true
            modelError = ""
        } catch (error: Exception) {
            File(context.filesDir, "gold_hand_gesture_recognizer.task").delete()
            modelError = error.localizedMessage ?: "Could not load hand-recognition model."
        } finally {
            modelLoading = false
        }
    }

    LaunchedEffect(recognizer) {
        // Camera analysis runs in the dedicated executor below; this effect only owns recognizer lifecycle.
    }

    val cameraPreview = remember {
        PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
    }
    DisposableEffect(cameraGranted, modelReady, recognizer, cameraSessionActive, role) {
        val gestureEngine = recognizer
        if (cameraGranted && modelReady && gestureEngine != null && cameraSessionActive) {
            val providerFuture = ProcessCameraProvider.getInstance(context)
            val listener = Runnable {
                try {
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also { it.surfaceProvider = cameraPreview.surfaceProvider }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setTargetResolution(android.util.Size(640, 480))
                        .build()
                    var lastGesture = ""
                    var streak = 0
                    var lastEvent = 0L
                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                        try {
                            val bitmap = imageProxyToBitmap(imageProxy)
                            val mpImage = BitmapImageBuilder(bitmap).build()
                            val timestamp = imageProxy.imageInfo.timestamp / 1_000_000L
                            val processing = ImageProcessingOptions.builder().setRotationDegrees(imageProxy.imageInfo.rotationDegrees).build()
                            val result = gestureEngine.recognizeForVideo(mpImage, processing, timestamp)
                            mpImage.close()
                            val category = result.gestures().firstOrNull()?.firstOrNull()
                            val gesture = if (category != null && category.score() >= 0.65f) category.categoryName() else ""
                            if (gesture == lastGesture && gesture.isNotBlank()) streak++ else { lastGesture = gesture; streak = 1 }
                            if (streak >= 3 && System.currentTimeMillis() - lastEvent > 1800) {
                                lastEvent = System.currentTimeMillis()
                                activity.runOnUiThread {
                                    localGesture = if (gesture == "Closed_Fist") "FIST · READY" else if (gesture == "Open_Palm") "OPEN PALM · RELEASE" else gesture.replace('_', ' ')
                                    if (gesture == "Closed_Fist" && role == "SEND" && connectedId != null && !fileReadyAnimation) {
                                        fileReadyAnimation = true
                                        status = "Your fist presented the file. Waiting for the receiver to open their palm in front of the receiver phone."
                                        client.sendPayload(connectedId!!, Payload.fromBytes("GH|READY".toByteArray()))
                                    }
                                    if (gesture == "Open_Palm" && role == "RECEIVE" && connectedId != null && remoteReady) {
                                        remoteReady = false
                                        status = "Your open palm was detected on the receiver phone. Authorizing the sender…"
                                        client.sendPayload(connectedId!!, Payload.fromBytes("GH|RELEASE".toByteArray()))
                                    }
                                }
                            }
                        } catch (_: Exception) {
                            // Drop an invalid camera frame; the next frame is analyzed.
                        } finally {
                            imageProxy.close()
                        }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(activity, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
                } catch (error: Exception) {
                    status = "Could not start camera: ${error.localizedMessage}"
                }
            }
            providerFuture.addListener(listener, ContextCompat.getMainExecutor(context))
            onDispose {
                runCatching { ProcessCameraProvider.getInstance(context).get().unbindAll() }
            }
        } else onDispose { }
    }

    DisposableEffect(Unit) {
        onDispose {
            client.stopAdvertising()
            client.stopDiscovery()
            client.stopAllEndpoints()
            outgoing.values.forEach { runCatching { it.close() } }
            cameraExecutor.shutdown()
        }
    }

    DisposableEffect(recognizer) {
        val activeRecognizer = recognizer
        onDispose { activeRecognizer?.close() }
    }

    val scale by animateFloatAsState(if (fileReadyAnimation) 0.82f else 1f, label = "file-present")
    MaterialTheme(colorScheme = darkColorScheme(primary = handGold, background = handBg, surface = handPanel, onSurface = Color.White)) {
        Column(Modifier.fillMaxSize().background(handBg).verticalScroll(rememberScrollState()).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("GOLD SHARE", color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineMedium)
                    Text("GOLD HAND  ·  GESTURE TRANSFER", color = handGold, letterSpacing = 1.5.sp, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = onFinish) { Text("Close", color = handGold) }
            }
            Spacer(Modifier.height(12.dp))
            Card(colors = CardDefaults.cardColors(containerColor = handPanel), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text(status, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    if (modelLoading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = handGold)
                    if (modelReady) Text("Hand recognition ready · model stored on this device", color = Color(0xFF62D6A0), style = MaterialTheme.typography.labelSmall)
                    if (modelError.isNotBlank()) {
                        Text("Gesture model unavailable: $modelError. Connect to the internet once and retry.", color = Color(0xFFFF9B87), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { modelLoadAttempt++ }) { Text("Retry gesture setup", color = handGold) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { requestPermissions() }, modifier = Modifier.weight(1f)) { Text("Grant access") }
                        OutlinedButton(onClick = { requestPermissions() }, modifier = Modifier.weight(1f)) { Text("Check again") }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    if (selectedUris.isEmpty()) {
                        status = "Choose a file first, then prepare to send."
                    } else {
                    role = "SEND"
                    cameraSessionActive = true
                    remoteReady = false
                    fileReadyAnimation = false
                    if (!cameraGranted || !nearbyGranted) { requestPermissions(); status = "Grant camera and nearby permissions first." }
                    else {
                        client.stopDiscovery()
                        client.stopAdvertising()
                        client.startAdvertising(android.os.Build.MODEL ?: "GOLD SHARE", GOLD_HAND_SERVICE_ID, lifecycleCallback,
                        AdvertisingOptions.Builder().setStrategy(Strategy.P2P_POINT_TO_POINT).build())
                        .addOnSuccessListener { status = "Ready to send. Keep this phone visible and close to the receiver." }
                        .addOnFailureListener { status = "Could not advertise: ${it.localizedMessage}" }
                    }
                    }
                }, modifier = Modifier.weight(1f)) { Text("Prepare to send") }
                OutlinedButton(onClick = {
                    role = "RECEIVE"
                    cameraSessionActive = true
                    remoteReady = false
                    if (!cameraGranted || !nearbyGranted) { requestPermissions(); status = "Grant camera and nearby permissions first." }
                    else {
                        client.stopAdvertising()
                        client.stopDiscovery()
                        client.startDiscovery(GOLD_HAND_SERVICE_ID, object : EndpointDiscoveryCallback() {
                        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                            if (peers.none { it.id == endpointId }) peers.add(HandPeer(endpointId, info.endpointName))
                        }
                        override fun onEndpointLost(endpointId: String) { peers.removeAll { it.id == endpointId } }
                    }, DiscoveryOptions.Builder().setStrategy(Strategy.P2P_POINT_TO_POINT).build())
                        .addOnSuccessListener { status = "Ready to receive. Find the sending phone below." }
                        .addOnFailureListener { status = "Could not search: ${it.localizedMessage}" }
                    }
                }, modifier = Modifier.weight(1f)) { Text("Ready to receive") }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { filePicker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) { Text("Choose files") }
                OutlinedButton(onClick = { stopNearby() }, modifier = Modifier.weight(1f)) { Text("Stop session") }
            }
            if (selectedUris.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Card(Modifier.fillMaxWidth().scale(scale), colors = CardDefaults.cardColors(containerColor = Color(0xFF292116)), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(if (fileReadyAnimation) "FILE PRESENTED · WAITING FOR OPEN HAND" else "READY TO SHARE", color = handGold, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        selectedUris.forEach { uri -> Text(queryDisplayName(context, uri), color = Color.White, maxLines = 1, style = MaterialTheme.typography.bodySmall) }
                        if (fileReadyAnimation) Text("The file card moves back as the handoff is prepared.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (pendingId != null) {
                Spacer(Modifier.height(10.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF292116))) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Pair with $pendingName", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Compare code: $authDigits", color = handGold, style = MaterialTheme.typography.titleLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { client.acceptConnection(pendingId!!, payloadCallback); pendingId = null }, modifier = Modifier.weight(1f)) { Text("Accept") }
                            OutlinedButton(onClick = { client.rejectConnection(pendingId!!); pendingId = null }, modifier = Modifier.weight(1f)) { Text("Decline") }
                        }
                    }
                }
            }
            if (peers.isNotEmpty()) {
                Text("NEARBY GOLD HAND DEVICES", color = handGold, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
                peers.forEach { peer ->
                    TextButton(onClick = {
                        client.requestConnection(android.os.Build.MODEL ?: "GOLD SHARE", peer.id, lifecycleCallback)
                            .addOnFailureListener { status = "Connection request failed: ${it.localizedMessage}" }
                    }) { Text("Connect to ${peer.name}", color = Color.White) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(22.dp)).background(handPanel), contentAlignment = Alignment.Center) {
                if (cameraGranted && modelReady && cameraSessionActive) {
                    AndroidView(factory = { cameraPreview }, modifier = Modifier.fillMaxSize())
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .65f)).padding(12.dp)) {
                        Text("LIVE HAND DETECTION", color = handGold, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                        Text(localGesture, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(if (role == "SEND") "Make a fist to present the selected file." else if (role == "RECEIVE") "Open your palm in front of the RECEIVER phone camera after the sender presents the file." else "Choose Send or Receive to activate the gesture.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("✋", fontSize = 58.sp, color = handGold)
                    Text(if (modelLoading) "Preparing gesture recognition…" else "Choose Send or Receive to activate the camera", color = Color.LightGray)
                }
            }
            if (transferMessage.isNotBlank()) Text(transferMessage, color = handGold, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            if (received.isNotEmpty()) {
                Text("RECEIVED ITEMS", color = handGold, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                LazyColumn(Modifier.heightIn(max = 170.dp)) {
                    items(received) { item ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.file.name, color = Color.White, maxLines = 1)
                                Text("${item.file.length() / 1024} KB", color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", item.file)
                                val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, item.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                runCatching { context.startActivity(view) }.onFailure { status = "No app can open this file type." }
                            }) { Text("Open", color = handGold) }
                            TextButton(onClick = { pendingSave = item; savePicker.launch(item.file.name) }) { Text("Save", color = handGold) }
                            TextButton(onClick = {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", item.file)
                                val share = Intent(Intent.ACTION_SEND).setType(item.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                context.startActivity(Intent.createChooser(share, "Share with…"))
                            }) { Text("Share", color = handGold) }
                        }
                    }
                }
            }

            if (transferHistory.isNotEmpty()) {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = handPanel), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("GOLD HAND HISTORY", color = handGold, fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelMedium, letterSpacing = 1.sp)
                        transferHistory.take(6).forEach { entry ->
                            Text(entry, color = Color.LightGray, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 5.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String {
    var name = "shared_file"
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) name = cursor.getString(0) ?: name
    }
    return name
}

private fun imageProxyToBitmap(image: androidx.camera.core.ImageProxy): Bitmap {
    val width = image.width
    val height = image.height
    val planes = image.planes
    val yPlane = planes[0]
    val uPlane = planes[1]
    val vPlane = planes[2]
    val yBuffer = yPlane.buffer
    val uBuffer = uPlane.buffer
    val vBuffer = vPlane.buffer
    val yBase = yBuffer.position()
    val uBase = uBuffer.position()
    val vBase = vBuffer.position()
    val pixels = IntArray(width * height)
    for (row in 0 until height) {
        val yRow = yBase + row * yPlane.rowStride
        val uvRow = uBase + (row shr 1) * uPlane.rowStride
        val vvRow = vBase + (row shr 1) * vPlane.rowStride
        for (col in 0 until width) {
            val yValue = (yBuffer.get(yRow + col * yPlane.pixelStride).toInt() and 0xff).coerceAtLeast(16)
            val uvCol = (col shr 1)
            val uValue = (uBuffer.get(uvRow + uvCol * uPlane.pixelStride).toInt() and 0xff) - 128
            val vValue = (vBuffer.get(vvRow + uvCol * vPlane.pixelStride).toInt() and 0xff) - 128
            val y1192 = 1192 * (yValue - 16).coerceAtLeast(0)
            val red = (y1192 + 1634 * vValue).coerceIn(0, 262143)
            val green = (y1192 - 833 * vValue - 400 * uValue).coerceIn(0, 262143)
            val blue = (y1192 + 2066 * uValue).coerceIn(0, 262143)
            pixels[row * width + col] =
                (0xff shl 24) or
                ((red shr 10) shl 16) or
                ((green shr 10) shl 8) or
                (blue shr 10)
        }
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}
