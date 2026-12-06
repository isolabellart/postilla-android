package com.darkwisp.app.ui.component

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

object HapticHelper {
    private var vibrator: Vibrator? = null
    private var appContext: Context? = null
    @Volatile private var enabled: Boolean = true

    fun init(context: Context) {
        appContext = context.applicationContext
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            manager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    fun setEnabled(value: Boolean) {
        enabled = value
    }

    /** Lets platform-haptic gesture callbacks obey Postilla's opt-out setting. */
    fun isFeedbackEnabled(): Boolean = canVibrate()

    private fun canVibrate(): Boolean {
        if (!enabled) return false
        val v = vibrator ?: return false
        val ctx = appContext ?: return false
        if (!v.hasVibrator()) return false
        return try {
            Settings.System.getInt(
                ctx.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1
            ) == 1
        } catch (_: Exception) {
            true
        }
    }

    /** Very light response for navigation and ordinary taps. */
    fun tap() {
        val v = vibrator ?: return
        if (canVibrate()) v.vibrate(VibrationEffect.createOneShot(10, 42))
    }

    fun blip() {
        val v = vibrator ?: return
        if (canVibrate()) v.vibrate(VibrationEffect.createOneShot(30, 80))
    }

    fun pulse() {
        val v = vibrator ?: return
        if (canVibrate()) v.vibrate(VibrationEffect.createOneShot(80, 150))
    }

    fun zapBuzz() {
        val v = vibrator ?: return
        if (canVibrate()) {
            v.vibrate(
                VibrationEffect.createWaveform(
                    longArrayOf(0, 60, 40, 100),
                    intArrayOf(0, 200, 0, 255),
                    -1
                )
            )
        }
    }
}
