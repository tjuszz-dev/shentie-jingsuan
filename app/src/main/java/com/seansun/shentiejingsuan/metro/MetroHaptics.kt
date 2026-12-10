package com.seansun.shentiejingsuan.metro

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Android 13+ / 小米澎湃 OS 后台安全震动器：
 * 显式传入 VibrationAttributes.USAGE_ALARM，防止在大都会前台或熄屏时普通震动被系统静默拦截。
 */
internal object MetroHaptics {
    fun vibrateTicketReminder(context: Context) {
        vibrate(context, longArrayOf(0, 140, 80, 190))
    }

    fun vibrateWrongScanAlert(context: Context) {
        vibrate(context, longArrayOf(0, 220, 90, 220, 90, 320))
    }

    fun vibrateExitConfirmed(context: Context) {
        vibrate(context, longArrayOf(0, 90, 60, 120))
    }

    private fun vibrate(context: Context, timings: LongArray) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            val effect = VibrationEffect.createWaveform(timings, -1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vibrator.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, attrs)
            }
        }
    }
}
