package pt.driveriq.advisor

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Tells the verdict without looking: green one short buzz, amber two, red one long; the same
 * pattern as beeps when sound is on.
 */
object Feedback {
    private fun pattern(light: String): LongArray = when (light) {
        "verde" -> longArrayOf(0, 120)
        "amarelo" -> longArrayOf(0, 120, 120, 120)
        "vermelho" -> longArrayOf(0, 600)
        else -> longArrayOf()
    }

    fun signal(context: Context, light: String, vibrate: Boolean, sound: Boolean) {
        val p = pattern(light)
        if (p.isEmpty()) return
        if (vibrate) {
            runCatching {
                val v = if (Build.VERSION.SDK_INT >= 31) {
                    (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                v.vibrate(VibrationEffect.createWaveform(p, -1))
            }
        }
        if (sound) {
            runCatching {
                val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
                when (light) {
                    "verde" -> tone.startTone(ToneGenerator.TONE_PROP_ACK, 150)
                    "amarelo" -> tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
                    else -> tone.startTone(ToneGenerator.TONE_PROP_NACK, 600)
                }
            }
        }
    }
}
