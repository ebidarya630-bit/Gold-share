package com.golddrop.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.connection.*
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.UUID

private const val CHANNEL_ID = "gold_drop_presence"
private const val NOTIFICATION_ID = 4601
private const val TOUCH_NOTIFICATION_ID = 4602
private const val TOUCH_CHANNEL_ID = "gold_drop_touch_events"
private const val SERVICE_ID = "com.golddrop.app.nearby.v1"
private const val MAX_RECEIVE_BYTES = 250L * 1024L * 1024L

/**
 * User-started foreground Nearby service.
 * Standard mode requires explicit user acceptance. Touch mode only auto-accepts
 * after a recent local impact and a single matching nearby endpoint are present.
 * Once connected, this service can receive a file without keeping the Activity open.
 */
class GoldDropPresenceService : Service(), SensorEventListener {
    private val client by lazy { Nearby.getConnectionsClient(this) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mode: String = ACTION_ADVERTISE
    private var endpointName: String = Build.MODEL ?: "Android device"
    private var pendingEndpointId: String? = null
    private var outgoingEndpointId: String? = null
    private var connectedEndpointId: String? = null
    private var discoveredEndpointId: String? = null
    private var discoveredEndpointName: String? = null
    private var touchMode = false
    private var lastImpactAt = 0L
    private var lastConnectAttemptAt = 0L
    private var sensorManager: SensorManager? = null
    private var touchDiscoveryReady = false
    private var touchAdvertisingReady = false
    private var touchStartFailed = false
    private val touchCandidates = ConcurrentHashMap<String, String>()
    private val fileNames = ConcurrentHashMap<Long, String>()
    private val filePayloads = ConcurrentHashMap<Long, Payload>()
    private val completedPayloads = ConcurrentHashMap<Long, Payload>()

    private val lifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            pendingEndpointId = endpointId
            val direction = if (endpointId == outgoingEndpointId) "Confirm your connection to" else "Connection request from"
            mainHandler.postDelayed({
                val isReciprocalTouchPair = touchMode &&
                    pendingEndpointId == endpointId &&
                    isRecentLocalImpact() &&
                    touchCandidates.size == 1 &&
                    touchCandidates.containsKey(endpointId)
                if (isReciprocalTouchPair) {
                    client.acceptConnection(endpointId, payloadCallback)
                        .addOnSuccessListener {
                            updateNotification(localized("Both phones detected the touch · securely pairing with " + info.endpointName, "هر دو گوشی تماس را تشخیص دادند · اتصال امن با " + info.endpointName))
                        }
                        .addOnFailureListener {
                            updateNotification("Could not accept matched touch connection: " + (it.localizedMessage ?: "unknown error"))
                        }
                } else {
                    updateNotification(
                        "$direction ${info.endpointName}. Compare security code ${info.authenticationDigits} on both phones before accepting.",
                        listOf("Accept" to ACTION_ACCEPT, "Decline" to ACTION_DECLINE)
                    )
                }
            }, TOUCH_PAIRING_SETTLE_MS)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                pendingEndpointId = null
                outgoingEndpointId = null
                connectedEndpointId = endpointId
                updateNotification("Connected securely. Waiting for a shared file.")
                if (touchMode) showTouchConnectedNotification()
            } else {
                pendingEndpointId = null
                outgoingEndpointId = null
                updateNotification("Connection was not completed. Still available nearby.")
            }
        }

        override fun onDisconnected(endpointId: String) {
            pendingEndpointId = null
            if (connectedEndpointId == endpointId) connectedEndpointId = null
            if (outgoingEndpointId == endpointId) outgoingEndpointId = null
            updateNotification("Device disconnected. Nearby mode is still active.")
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val parts = String(payload.asBytes() ?: return, Charsets.UTF_8).split("|", limit = 3)
                    if (parts.size == 3 && parts[0] == "FILE") {
                        fileNames[parts[1].toLongOrNull() ?: return] = parts[2]
                        finishFileIfReady(parts[1].toLong())
                    }
                }
                Payload.Type.FILE -> {
                    filePayloads[payload.id] = payload
                }
                else -> Unit
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            if (update.status == PayloadTransferUpdate.Status.IN_PROGRESS) {
                updateNotification("Receiving file · ${update.bytesTransferred} bytes received")
            } else if (update.status == PayloadTransferUpdate.Status.SUCCESS) {
                filePayloads[update.payloadId]?.let { completedPayloads[update.payloadId] = it }
                finishFileIfReady(update.payloadId)
            } else if (update.status == PayloadTransferUpdate.Status.FAILURE ||
                update.status == PayloadTransferUpdate.Status.CANCELED) {
                updateNotification("File transfer failed or was canceled.")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_STOP && intent?.action != ACTION_PAUSE_FOR_FOREGROUND) {
            startForeground(NOTIFICATION_ID, buildNotification(localized("Preparing nearby presence…", "در حال آماده‌سازی ارتباط نزدیک…")))
        }
        when (intent?.action) {
            ACTION_STOP -> {
                stopPresence(clearEnabled = true)
                getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().remove("last_error").apply()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RETRY -> {
                val prefs = getSharedPreferences("gold_drop_background", MODE_PRIVATE)
                touchMode = prefs.getBoolean("touch_mode", false)
                mode = prefs.getString("mode", ACTION_ADVERTISE) ?: ACTION_ADVERTISE
                startPresence()
                return START_STICKY
            }
            ACTION_TOUCH_MODE -> {
                touchMode = true
                getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit()
                    .putBoolean("touch_mode", true).putBoolean("enabled", true).apply()
                startPresence()
                return START_STICKY
            }
            ACTION_PAUSE_FOR_FOREGROUND -> {
                stopPresence(clearEnabled = false)
                updateNotification(localized("Paused while GOLD SHARE is open.", "هنگام باز بودن GOLD SHARE، حالت پس‌زمینه موقتاً متوقف است."))
                return START_STICKY
            }
            ACTION_ACCEPT -> {
                val id = intent.getStringExtra(EXTRA_ENDPOINT_ID) ?: pendingEndpointId
                if (id != null) {
                    client.acceptConnection(id, payloadCallback)
                        .addOnSuccessListener { updateNotification("Connection accepted. Waiting for a file.") }
                        .addOnFailureListener { updateNotification("Could not accept connection: ${it.localizedMessage}") }
                }
                return START_STICKY
            }
            ACTION_DECLINE -> {
                val id = intent.getStringExtra(EXTRA_ENDPOINT_ID) ?: pendingEndpointId
                if (id != null) client.rejectConnection(id)
                pendingEndpointId = null
                updateNotification("Request declined. Still available nearby.")
                return START_STICKY
            }
            ACTION_CONNECT -> {
                val id = intent.getStringExtra(EXTRA_ENDPOINT_ID) ?: discoveredEndpointId
                val name = intent.getStringExtra(EXTRA_ENDPOINT_NAME) ?: discoveredEndpointName ?: "Nearby device"
                if (id != null) {
                    outgoingEndpointId = id
                    client.requestConnection(endpointName, id, lifecycleCallback)
                        .addOnFailureListener { updateNotification("Could not request connection: ${it.localizedMessage}") }
                    updateNotification("Requesting connection to $name…")
                }
                return START_STICKY
            }
            ACTION_DISCOVER -> { touchMode = false; mode = ACTION_DISCOVER }
            ACTION_ADVERTISE -> { touchMode = false; mode = ACTION_ADVERTISE }
            ACTION_TOUCH_MODE -> Unit
            else -> if (!isRunning) {
                val prefs = getSharedPreferences("gold_drop_background", MODE_PRIVATE)
                touchMode = prefs.getBoolean("touch_mode", false)
                mode = prefs.getString("mode", ACTION_ADVERTISE) ?: ACTION_ADVERTISE
            }
        }

        startPresence()
        return START_STICKY
    }

    private var isRunning = false

    private fun startPresence() {
        if (isRunning) stopPresence(clearEnabled = false)
        getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().remove("last_error").apply()
        val androidId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        val prefs = getSharedPreferences("gold_drop_background", MODE_PRIVATE)
        val fallbackTag = prefs.getString("touch_device_tag", null) ?: UUID.randomUUID().toString().takeLast(8).also {
            prefs.edit().putString("touch_device_tag", it).apply()
        }
        val modelLabel = (Build.MODEL ?: "Android").replace(Regex("[^A-Za-z0-9_-]"), "").take(12).ifBlank { "Android" }
        val stableTag = androidId.takeLast(8).ifBlank { fallbackTag }
        endpointName = "${modelLabel}-${stableTag}"
        if (touchMode) {
            startTouchPresence()
            return
        }
        if (mode == ACTION_DISCOVER) {
            client.stopAdvertising()
            val options = DiscoveryOptions.Builder().setStrategy(Strategy.P2P_POINT_TO_POINT).build()
            client.startDiscovery(SERVICE_ID, object : EndpointDiscoveryCallback() {
                override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                    discoveredEndpointId = endpointId
                    discoveredEndpointName = info.endpointName
                    updateNotification(
                        "Found ${info.endpointName}. Tap Connect to request a session.",
                        listOf("Connect" to ACTION_CONNECT)
                    )
                }
                override fun onEndpointLost(endpointId: String) {
                    if (discoveredEndpointId == endpointId) {
                        discoveredEndpointId = null
                        discoveredEndpointName = null
                        updateNotification("Searching for nearby GOLD DROP devices…")
                    }
                }
            }, options).addOnSuccessListener {
                isRunning = true
                isActive = true
                getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putString("mode", mode).putBoolean("enabled", true).apply()
                updateNotification(localized("Searching nearby · runs in background", "در حال جستجوی دستگاه‌های نزدیک · فعال در پس‌زمینه"))
            }.addOnFailureListener { error ->
                reportStartFailure("Nearby search", error)
            }
        } else {
            client.stopDiscovery()
            val options = AdvertisingOptions.Builder().setStrategy(Strategy.P2P_POINT_TO_POINT).build()
            client.startAdvertising(endpointName, SERVICE_ID, lifecycleCallback, options)
                .addOnSuccessListener {
                    isRunning = true
                    isActive = true
                    getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putString("mode", mode).putBoolean("enabled", true).apply()
                    updateNotification(localized("Available to nearby devices · runs in background", "برای دستگاه‌های نزدیک قابل‌شناسایی است · فعال در پس‌زمینه"))
                }.addOnFailureListener {
                    getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
                    updateNotification(localized("Could not become discoverable. Open GOLD DROP to retry.", "قابل‌شناسایی شدن فعال نشد. برنامه را باز کنید و دوباره تلاش کنید."))
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
        }
    }

    /**
     * Touch mode advertises and discovers at the same time. An impact-like
     * accelerometer event is a trigger candidate; Nearby discovery supplies
     * the second condition. Android sensors cannot identify which physical
     * edge was touched, so this is a best-effort contact gesture detector.
     */
    private fun startTouchPresence() {
        client.stopAdvertising()
        client.stopDiscovery()
        touchCandidates.clear()
        lastImpactAt = 0L
        lastConnectAttemptAt = 0L
        val manager = getSystemService(SENSOR_SERVICE) as SensorManager
        sensorManager = manager
        val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensor == null) {
            reportStartFailure("Touch detection", IllegalStateException("This device has no accelerometer"))
            return
        }
        manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        touchDiscoveryReady = false
        touchAdvertisingReady = false
        touchStartFailed = false
        val strategy = Strategy.P2P_CLUSTER
        val options = DiscoveryOptions.Builder().setStrategy(strategy).build()
        client.startDiscovery(SERVICE_ID, object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                touchCandidates[endpointId] = info.endpointName
                discoveredEndpointId = endpointId
                discoveredEndpointName = info.endpointName
                if (isRecentLocalImpact()) evaluateTouchPairing()
                else if (touchCandidates.size > 1) {
                    updateNotification(localized(
                        "Several GOLD DROP devices are nearby. Move close to only the phone you want to pair with.",
                        "چند دستگاه GOLD DROP نزدیک هستند. برای اتصال، فقط گوشی موردنظر را نزدیک نگه دارید."
                    ))
                }
            }
            override fun onEndpointLost(endpointId: String) {
                touchCandidates.remove(endpointId)
                if (discoveredEndpointId == endpointId) {
                    val remaining = touchCandidates.entries.firstOrNull()
                    discoveredEndpointId = remaining?.key
                    discoveredEndpointName = remaining?.value
                }
                if (isRecentLocalImpact()) evaluateTouchPairing()
            }
        }, options)
            .addOnSuccessListener {
                touchDiscoveryReady = true
                markTouchPresenceReady()
            }
            .addOnFailureListener {
                touchStartFailed = true
                reportStartFailure("Nearby discovery", it)
            }

        val advertisingOptions = AdvertisingOptions.Builder().setStrategy(strategy).build()
        client.startAdvertising(endpointName, SERVICE_ID, lifecycleCallback, advertisingOptions)
            .addOnSuccessListener {
                touchAdvertisingReady = true
                markTouchPresenceReady()
            }
            .addOnFailureListener {
                touchStartFailed = true
                reportStartFailure("Nearby advertising", it)
            }
    }

    private fun markTouchPresenceReady() {
        if (touchStartFailed || !touchDiscoveryReady || !touchAdvertisingReady) return
        isRunning = true
        isActive = true
        getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit()
            .putBoolean("enabled", true).putBoolean("touch_mode", true).apply()
        updateNotification(localized(
            "GOLD DROP Touch is armed. Make a deliberate light contact between two nearby phones.",
            "حالت لمسی GOLD DROP فعال است. دو گوشی نزدیک را با یک تماس فیزیکی عمدی به هم برسانید."
        ))
    }

    private fun isRecentLocalImpact(): Boolean {
        val elapsed = SystemClock.elapsedRealtime() - lastImpactAt
        return touchMode && lastImpactAt > 0L && elapsed in 0..TOUCH_WINDOW_MS
    }

    /**
     * A device is selected automatically only when exactly one peer is visible.
     * Both phones must independently detect an impact in the pairing window.
     * A stable endpoint-name ordering elects exactly one connection initiator.
     */
    private fun evaluateTouchPairing() {
        if (!isRecentLocalImpact()) return
        when {
            touchCandidates.size > 1 -> updateNotification(localized(
                "Pairing paused: more than one GOLD DROP phone is nearby. Separate the other phones and try again.",
                "جفت‌سازی متوقف شد: بیش از یک گوشی GOLD DROP نزدیک است. گوشی‌های دیگر را دور کنید و دوباره تلاش کنید."
            ))
            touchCandidates.size == 1 -> {
                val candidate = touchCandidates.entries.first()
                if (endpointName > candidate.value) {
                    requestTouchConnection(candidate.key, candidate.value)
                } else {
                    updateNotification(localized(
                        "Touch detected. Waiting for the other phone to confirm the same touch.",
                        "تماس تشخیص داده شد. منتظر تأیید همان تماس از گوشی مقابل هستیم."
                    ))
                }
            }
            else -> updateNotification(localized(
                "Touch detected. Searching for the matching GOLD DROP phone…",
                "تماس تشخیص داده شد. در حال پیدا کردن گوشی متناظر GOLD DROP…"
            ))
        }
    }

    private fun requestTouchConnection(endpointId: String, name: String) {
        val now = SystemClock.elapsedRealtime()
        if (!isRecentLocalImpact() || touchCandidates.size != 1 ||
            touchCandidates[endpointId] != name ||
            now - lastConnectAttemptAt < CONNECT_COOLDOWN_MS ||
            outgoingEndpointId != null || connectedEndpointId != null) return
        lastConnectAttemptAt = now
        outgoingEndpointId = endpointId
        client.requestConnection(endpointName, endpointId, lifecycleCallback)
            .addOnSuccessListener {
                updateNotification("Both phones must detect the touch · connecting to " + name)
            }
            .addOnFailureListener { error ->
                outgoingEndpointId = null
                updateNotification("Could not connect after matched touch: " + (error.localizedMessage ?: "unknown error"))
            }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!touchMode || event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val magnitude = kotlin.math.sqrt(x * x + y * y + z * z)
        val impact = kotlin.math.abs(magnitude - SensorManager.GRAVITY_EARTH)
        val now = SystemClock.elapsedRealtime()
        if (impact >= IMPACT_THRESHOLD_G * SensorManager.GRAVITY_EARTH &&
            now - lastImpactAt > IMPACT_DEBOUNCE_MS) {
            lastImpactAt = now
            evaluateTouchPairing()
            updateNotification(localized(
                "Touch detected · waiting for the same gesture on the selected nearby phone",
                "تماس تشخیص داده شد · منتظر تشخیص همان حرکت در گوشی نزدیک هستیم"
            ))
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun reportStartFailure(operation: String, error: Exception) {
        client.stopAdvertising()
        client.stopDiscovery()
        sensorManager?.unregisterListener(this)
        sensorManager = null
        touchCandidates.clear()
        isRunning = false
        isActive = false
        val apiCode = (error as? ApiException)?.statusCode
        val detail = buildString {
            append(operation)
            append(" failed: ")
            if (apiCode != null) append("Google Play services status ").append(apiCode).append(" · ")
            append(error.localizedMessage ?: error.javaClass.simpleName)
        }.take(500)
        getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit()
            .putBoolean("enabled", false)
            .putString("last_error", detail)
            .apply()
        updateNotification(
            localized("GOLD DROP could not start: $detail", "شروع GOLD DROP ناموفق بود: $detail"),
            listOf(localized("Retry", "تلاش دوباره") to ACTION_RETRY)
        )
    }

    private fun localized(en: String, fa: String): String =
        if (getSharedPreferences("gold_share_settings", MODE_PRIVATE).getString("language", "en") == "fa") fa else en

    private fun finishFileIfReady(id: Long) {
        val payload = completedPayloads[id] ?: return
        val name = fileNames[id] ?: return
        val uri = payload.asFile()?.asUri() ?: return
        try {
            val source = contentResolver.openInputStream(uri) ?: error("Received file is unavailable")
            val folder = File(getExternalFilesDir(null), "Received").apply { mkdirs() }
            val safeName = name.substringAfterLast('/').substringAfterLast('\\')
                .replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120).ifBlank { "received_file" }
            var target = File(folder, safeName)
            var suffix = 1
            while (target.exists()) {
                val base = safeName.substringBeforeLast('.', safeName)
                val ext = safeName.substringAfterLast('.', "")
                target = File(folder, if (ext.isBlank()) "$base ($suffix)" else "$base ($suffix).$ext")
                suffix++
            }
            source.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_RECEIVE_BYTES) { "File exceeds the 250 MB background receive limit" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            contentResolver.delete(uri, null, null)
            completedPayloads.remove(id)
            filePayloads.remove(id)
            fileNames.remove(id)
            updateNotification("File received: ${target.name}. Stored in GOLD DROP private Received folder.")
        } catch (error: Exception) {
            updateNotification("Could not store received file: ${error.localizedMessage ?: "unknown error"}")
        }
    }

    private fun stopPresence(clearEnabled: Boolean = true) {
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        sensorManager?.unregisterListener(this)
        sensorManager = null
        touchDiscoveryReady = false
        touchAdvertisingReady = false
        touchStartFailed = false
        if (clearEnabled) {
            touchMode = false
            getSharedPreferences("gold_drop_background", MODE_PRIVATE)
                .edit().putBoolean("touch_mode", false).apply()
        }
        isRunning = false
        isActive = false
        pendingEndpointId = null
        connectedEndpointId = null
        outgoingEndpointId = null
        discoveredEndpointId = null
        discoveredEndpointName = null
        touchCandidates.clear()
        if (clearEnabled) {
            getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "GOLD DROP background connection", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Shows nearby connection requests and file transfer progress."
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            val touchChannel = NotificationChannel(TOUCH_CHANNEL_ID, "GOLD DROP connection events", NotificationManager.IMPORTANCE_HIGH)
            touchChannel.description = "Shows a heads-up alert when a touch connection is established."
            getSystemService(NotificationManager::class.java).createNotificationChannel(touchChannel)
        }
    }

    private fun showTouchConnectedNotification() {
        val openAnimation = PendingIntent.getActivity(
            this,
            4602,
            Intent(this, GoldDropTouchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, TOUCH_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("GOLD DROP · Connected")
            .setContentText("Tap to view the connection animation.")
            .setContentIntent(openAnimation)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .build()
        getSystemService(NotificationManager::class.java).notify(TOUCH_NOTIFICATION_ID, notification)
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, GoldDropPresenceService::class.java).setAction(action)
        pendingEndpointId?.let { intent.putExtra(EXTRA_ENDPOINT_ID, it) }
        if (action == ACTION_CONNECT) {
            discoveredEndpointId?.let { intent.putExtra(EXTRA_ENDPOINT_ID, it) }
            discoveredEndpointName?.let { intent.putExtra(EXTRA_ENDPOINT_NAME, it) }
        }
        return PendingIntent.getService(this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun buildNotification(message: String, actions: List<Pair<String, String>> = emptyList()): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 2, Intent(this, GoldDropPresenceService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("GOLD DROP is active")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        actions.forEachIndexed { index, item -> builder.addAction(0, item.first, actionIntent(item.second, 10 + index)) }
        builder.addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
        return builder.build()
    }

    private fun updateNotification(message: String, actions: List<Pair<String, String>> = emptyList()) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message, actions))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopPresence(clearEnabled = false)
        super.onDestroy()
    }

    companion object {
        @Volatile var isActive: Boolean = false
            private set

        const val ACTION_ADVERTISE = "com.golddrop.app.action.ADVERTISE"
        const val ACTION_TOUCH_MODE = "com.golddrop.app.action.TOUCH_MODE"
        private const val IMPACT_THRESHOLD_G = 0.85f
        private const val IMPACT_DEBOUNCE_MS = 550L
        private const val TOUCH_WINDOW_MS = 1_800L
        private const val TOUCH_PAIRING_SETTLE_MS = 350L
        private const val CONNECT_COOLDOWN_MS = 2_500L
        const val ACTION_DISCOVER = "com.golddrop.app.action.DISCOVER"
        const val ACTION_STOP = "com.golddrop.app.action.STOP"
        const val ACTION_RETRY = "com.golddrop.app.action.RETRY"
        const val ACTION_PAUSE_FOR_FOREGROUND = "com.golddrop.app.action.PAUSE_FOR_FOREGROUND"
        const val ACTION_ACCEPT = "com.golddrop.app.action.ACCEPT"
        const val ACTION_DECLINE = "com.golddrop.app.action.DECLINE"
        const val ACTION_CONNECT = "com.golddrop.app.action.CONNECT"
        private const val EXTRA_ENDPOINT_ID = "endpoint_id"
        private const val EXTRA_ENDPOINT_NAME = "endpoint_name"
    }
}
