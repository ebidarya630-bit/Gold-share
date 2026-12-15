package com.golddrop.app

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat

/**
 * Quick Settings switch for GOLD DROP touch mode.
 * First-time permissions are granted from the main app; after that this tile
 * starts and stops the user-visible foreground presence service.
 */
class GoldDropTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = getSharedPreferences("gold_drop_background", MODE_PRIVATE)
        val enabled = prefs.getBoolean("enabled", false) &&
            prefs.getBoolean("touch_mode", false)
        if (enabled) {
            startService(Intent(this, GoldDropPresenceService::class.java)
                .setAction(GoldDropPresenceService.ACTION_STOP))
            prefs.edit().putBoolean("enabled", false).putBoolean("touch_mode", false).apply()
        } else {
            val required = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(android.Manifest.permission.BLUETOOTH_SCAN)
                    add(android.Manifest.permission.BLUETOOTH_ADVERTISE)
                    add(android.Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(android.Manifest.permission.ACCESS_FINE_LOCATION)
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    add(android.Manifest.permission.NEARBY_WIFI_DEVICES)
                    add(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            val missing = required.any {
                checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (missing) {
                val launch = Intent(this, MainActivity::class.java)
                    .putExtra("enable_gold_drop_touch", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                startActivityAndCollapse(launch)
            } else {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, GoldDropPresenceService::class.java)
                        .setAction(GoldDropPresenceService.ACTION_TOUCH_MODE)
                )
            }
        }
        qsTile?.state = if (enabled) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        qsTile?.updateTile()
    }

    private fun syncTile() {
        val prefs = getSharedPreferences("gold_drop_background", MODE_PRIVATE)
        val enabled = prefs.getBoolean("enabled", false) &&
            prefs.getBoolean("touch_mode", false)
        qsTile?.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        qsTile?.label = "GOLD DROP"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            qsTile?.subtitle = if (enabled) "Touch mode on" else "Touch mode off"
        }
        qsTile?.updateTile()
    }
}
