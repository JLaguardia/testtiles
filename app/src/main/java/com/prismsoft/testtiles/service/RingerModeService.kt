package com.prismsoft.testtiles.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import com.prismsoft.testtiles.R

/**
 * Short-lived foreground service that applies a ringer mode change.
 *
 * Android 17's background audio hardening silently ignores setRingerMode (and
 * mutes playback) unless the app has a visible activity or a foreground
 * service, and a bound TileService counts as neither. Tile taps are allowed to
 * start a foreground service, so the tile delegates the actual change here.
 */
class RingerModeService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())

        val target = intent?.getIntExtra(EXTRA_TARGET_MODE, -1) ?: -1
        if (target != -1) {
            getSystemService(AudioManager::class.java).ringerMode = target
            when (target) {
                AudioManager.RINGER_MODE_NORMAL -> ding()
                AudioManager.RINGER_MODE_VIBRATE -> vibrate()
            }
        }

        // Keep foreground state briefly so the feedback sound isn't silenced
        Handler(Looper.getMainLooper()).postDelayed({
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }, STOP_DELAY_MS)

        return START_NOT_STICKY
    }

    private fun ding() {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        RingtoneManager.getRingtone(applicationContext, uri).play()
    }

    private fun vibrate() {
        val attrs = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_ALARM)
            .build()

        getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE), attrs)
    }

    private fun buildNotification(): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Ringer toggle", NotificationManager.IMPORTANCE_MIN)
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_baseline_volume_up_24)
            .setContentTitle("Changing ringer mode")
            .build()
    }

    companion object {
        private const val EXTRA_TARGET_MODE = "target_ringer_mode"
        private const val CHANNEL_ID = "ringer_toggle"
        private const val NOTIFICATION_ID = 1
        private const val STOP_DELAY_MS = 1500L

        fun start(context: Context, targetMode: Int) {
            val intent = Intent(context, RingerModeService::class.java)
                .putExtra(EXTRA_TARGET_MODE, targetMode)
            context.startForegroundService(intent)
        }
    }
}
