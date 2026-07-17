package com.prismsoft.testtiles.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.service.quicksettings.Tile
import android.util.Log
import com.prismsoft.testtiles.R

class QuickSettingsSoundService : BaseTileService() {
    private val receiver by lazy { AudioObs { updateUi() } }

    override fun onStartListening() {
        Log.d(TAG, "onStartListening")
        applicationContext.registerReceiver(
            receiver,
            IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION)
        )
    }

    override fun onClick() {
        val am = getSystemService(AudioManager::class.java)

        // Setting the ringer mode directly from a TileService is silently
        // ignored by Android 17's background audio hardening, so hand the
        // change off to a short-lived foreground service.
        val targetMode = when (am.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> {
                if (hasPermissions()) AudioManager.RINGER_MODE_NORMAL else null
            }
            AudioManager.RINGER_MODE_VIBRATE -> {
                if (hasPermissions()) AudioManager.RINGER_MODE_SILENT
                else AudioManager.RINGER_MODE_NORMAL
            }
            else -> AudioManager.RINGER_MODE_VIBRATE
        }

        targetMode?.let { RingerModeService.start(this, it) }
    }

    override fun onStopListening() {
        applicationContext.unregisterReceiver(receiver)
        Log.d(TAG, "onStopListening")
    }

    override fun updateUi() {
        with(qsTile) {
            val am = getSystemService(AudioManager::class.java)
            label = "Volume"

            when (am.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> setVolumeOffTile(this)
                AudioManager.RINGER_MODE_VIBRATE -> setVibrateTile(this)
                else -> setVolumeOnTile(this)
            }

            updateTile()
        }
    }

    private fun hasPermissions() = getSystemService(NotificationManager::class.java)
        .isNotificationPolicyAccessGranted

    private fun setVolumeOnTile(tile: Tile) {
        val ic = Icon.createWithResource(applicationContext, R.drawable.ic_baseline_volume_up_24)
        tile.state = Tile.STATE_ACTIVE
        tile.icon = ic
        tile.subtitle = "On"
    }

    private fun setVolumeOffTile(tile: Tile) {
        val ic =
            Icon.createWithResource(applicationContext, R.drawable.ic_baseline_volume_off_24)
        tile.state = Tile.STATE_INACTIVE
        tile.icon = ic
        tile.subtitle = "Mute/DND"
    }

    private fun setVibrateTile(tile: Tile) {
        val ic = Icon.createWithResource(applicationContext, R.drawable.ic_baseline_vibration_24)
        tile.state = Tile.STATE_INACTIVE
        tile.icon = ic
        tile.subtitle = "Vibrate"
    }

    private class AudioObs(private val onChanged: () -> Unit) : BroadcastReceiver() {
        override fun onReceive(p0: Context?, p1: Intent?) { onChanged() }
    }
}