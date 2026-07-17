package com.prismsoft.testtiles.service

import android.content.ContentResolver
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Build.VERSION_CODES
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.util.Log
import com.prismsoft.testtiles.R
import kotlin.math.roundToInt


class QuickSettingsBrightnessService : BaseTileService() {

    private val contentObserver by lazy {
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                updateUi()
            }
        }
    }

    private val canWriteSettings: Boolean
        get() = Settings.System.canWrite(applicationContext)

    private val resolver: ContentResolver
        get() = applicationContext.contentResolver

    override fun onClick() {
        if (canWriteSettings) {
            setBrightnessToggle(getBrightnessClass(getBrightnessPercentage()))
        }

        updateUi()
    }

    override fun onStartListening() {
        Log.d(TAG, "onStartListening")
        resolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
            false,
            contentObserver
        )

        updateUi()
        super.onStartListening()
    }

    override fun onStopListening() {
        resolver.unregisterContentObserver(contentObserver)
        super.onStopListening()
    }

    override fun updateUi() {
        with(qsTile) {
            setBrightnessTile(this, getBrightnessPercentage())
            updateTile()
        }
    }

    private fun getBrightnessPercentage(): Int {
        val rawBrightness = getCurrentBrightness()
        val gamma = BrightnessUtils.convertLinearToGamma(rawBrightness)
        val percentage = gamma.toPercentValue(BrightnessUtils.GAMMA_SPACE_MAX)
        Log.d(TAG, "rawBrightness: $rawBrightness | gamma: $gamma | percentage: $percentage%")

        return percentage
    }

    private fun setBrightnessTile(tile: Tile, percentage: Int) {
        val cls = getBrightnessClass(percentage)
        Log.d(TAG, "got class $cls - percentage: $percentage")
        val (state, ic) = when (cls) {
            BrightType.HIGH -> Tile.STATE_ACTIVE to getIcon(R.drawable.ic_baseline_brightness_full)
            BrightType.MED -> Tile.STATE_ACTIVE to getIcon(R.drawable.ic_baseline_brightness_half)
            else -> Tile.STATE_INACTIVE to getIcon(R.drawable.ic_baseline_brightness_empty)
        }

        tile.state = state
        tile.icon = if (canWriteSettings) {
            ic
        } else {
            getIcon(R.drawable.ic_baseline_settings_brightness)
        }
        tile.label = "Brightness"
        tile.subtitle = cls.desc
    }

    private fun getIcon(resId: Int) = Icon.createWithResource(applicationContext, resId)

    private fun setBrightnessToggle(brightClass: BrightType) {
        val mode = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
        if(mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
            Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
        }

        // cycle: current LOW -> med, MED -> high, HIGH -> back to low
        val newValue = when (brightClass) {
            BrightType.LOW -> BrightnessUtils.convertGammaToLinear(BrightnessUtils.GAMMA_SPACE_MAX / 2)
            BrightType.MED -> BrightnessUtils.convertGammaToLinear(BrightnessUtils.GAMMA_SPACE_MAX)
            BrightType.HIGH -> BrightnessUtils.convertGammaToLinear(BrightnessUtils.GAMMA_SPACE_MAX / 10)
        }.coerceAtLeast(1)

        Log.i(TAG, "class is $brightClass - setting new brightness to $newValue")

        Settings.System.putInt(
            resolver,
            Settings.System.SCREEN_BRIGHTNESS,
            newValue
        )
    }

    private fun getBrightnessClass(percentage: Int) = when (percentage) {
        in 0 .. 15  -> BrightType.LOW
        in 16..89 -> BrightType.MED
        else -> BrightType.HIGH
    }

    private enum class BrightType(val desc: String) { HIGH("High"), MED("Med"), LOW("Low") }

    fun <T: Number> T.toPercentValue(scale: T) = (this.toFloat() * 100 / scale.toFloat()).roundToInt()

    private fun getCurrentBrightness() = Settings.System.getFloat(
        resolver,
        Settings.System.SCREEN_BRIGHTNESS,
        128f
    )
}