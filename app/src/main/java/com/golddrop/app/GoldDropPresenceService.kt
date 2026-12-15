package com.golddrop.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Strategy

private const val CHANNEL_ID = "gold_drop_presence"
private const val NOTIFICATION_ID = 4601
private const val SERVICE_ID = "com.golddrop.app.nearby.v1"

/**
 * User-started foreground presence service.
 * It keeps Nearby advertising/discovery alive while the UI is not visible.
 * The persistent notification always exposes a Stop action.
 */
class GoldDropPresenceService : Service() {
    private val client by lazy { Nearby.getConnectionsClient(this) }
    private var mode: String = ACTION_ADVERTISE
    private var isRunning = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopPresence()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_DISCOVER -> mode = ACTION_DISCOVER
            ACTION_ADVERTISE -> mode = ACTION_ADVERTISE
            else -> if (!isRunning) mode = getSharedPreferences("gold_drop_background", MODE_PRIVATE)
                .getString("mode", ACTION_ADVERTISE) ?: ACTION_ADVERTISE
        }

        // Must be promoted immediately after a user-initiated start.
        startForeground(NOTIFICATION_ID, buildNotification("Preparing nearby presence…"))
        startPresence()
        return START_STICKY
    }

    private fun startPresence() {
        if (isRunning) stopPresence()
        val endpointName = Build.MODEL ?: "Android device"
        if (mode == ACTION_DISCOVER) {
            client.stopAdvertising()
            val options = DiscoveryOptions.Builder()
                .setStrategy(Strategy.P2P_POINT_TO_POINT)
                .build()
            client.startDiscovery(SERVICE_ID, object : EndpointDiscoveryCallback() {
                override fun onEndpointFound(endpointId: String, info: com.google.android.gms.nearby.connection.DiscoveredEndpointInfo) {
                    updateNotification("Found nearby: ${info.endpointName}. Open GOLD DROP to connect.")
                }
                override fun onEndpointLost(endpointId: String) {
                    updateNotification("Searching for nearby GOLD DROP devices…")
                }
            }, options)
                .addOnSuccessListener {
                    isRunning = true
                    updateNotification("Searching nearby · runs in background")
                }
                .addOnFailureListener {
                    updateNotification("Could not start search. Open GOLD DROP to retry.")
                    stopSelf()
                }
        } else {
            client.stopDiscovery()
            val options = AdvertisingOptions.Builder()
                .setStrategy(Strategy.P2P_POINT_TO_POINT)
                .build()
            client.startAdvertising(endpointName, SERVICE_ID, object : ConnectionLifecycleCallback() {
                override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
                    updateNotification("Connection request from ${info.endpointName}. Open GOLD DROP to review.")
                }
                override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
                    if (result.status.isSuccess) updateNotification("Connected · open GOLD DROP to manage sharing")
                    else updateNotification("Connection not completed · still available nearby")
                }
                override fun onDisconnected(endpointId: String) {
                    updateNotification("Available nearby · runs in background")
                }
            }, options)
                .addOnSuccessListener {
                    isRunning = true
                    updateNotification("Available to nearby devices · runs in background")
                }
                .addOnFailureListener {
                    updateNotification("Could not become discoverable. Open GOLD DROP to retry.")
                    stopSelf()
                }
        }
        getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putString("mode", mode).apply()
    }

    private fun stopPresence() {
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        isRunning = false
        getSharedPreferences("gold_drop_background", MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "GOLD DROP background connection", NotificationManager.IMPORTANCE_LOW)
            channel.description = "Shows when GOLD DROP is available or searching nearby."
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 2, Intent(this, GoldDropPresenceService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("GOLD DROP is active")
            .setContentText(message)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopPresence()
        super.onDestroy()
    }

    companion object {
        const val ACTION_ADVERTISE = "com.golddrop.app.action.ADVERTISE"
        const val ACTION_DISCOVER = "com.golddrop.app.action.DISCOVER"
        const val ACTION_STOP = "com.golddrop.app.action.STOP"
    }
}
