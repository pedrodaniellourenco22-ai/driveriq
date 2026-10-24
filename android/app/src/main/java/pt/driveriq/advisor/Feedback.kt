package pt.driveriq.advisor

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Tells the verdict without looking at the screen.
 * Vibration: green one short buzz, amber two, red one long.
 * Sound (synthesised, no files): green three quick rising notes, bright and cheerful; amber two
 * mid notes, softer; red two falling notes repeated, like a gentle alarm.
 * A big trip (above the amount set in the rules) opens with its own loud fanfare, then the verdict
 * sound follows, so the driver looks up and still knows the colour.
 */
object Feedback {
    private const val RATE = 22050

    /** A note: frequency in Hz (0 = silence), length in ms, volume 0–1. */
    data class Tone(val hz: Double, val ms: Int, val volume: Double)

    fun melody(light: String): List<Tone> = when (light) {
        // C6 – E6 – G6, short and bright
        "verde" -> listOf(Tone(1046.5, 90, 0.9), Tone(1318.5, 90, 0.9), Tone(1568.0, 180, 0.9))
        // A5, A5: two moderate notes
        "amarelo" -> listOf(Tone(880.0, 160, 0.55), Tone(0.0, 80, 0.0), Tone(880.0, 160, 0.55))
        // E5 → C5, twice: a soft alarm
        "vermelho" -> listOf(Tone(659.3, 220, 0.6), Tone(523.3, 260, 0.6), Tone(0.0, 120, 0.0), Tone(659.3, 220, 0.6), Tone(523.3, 260, 0.6))
        // D5 → A5, slow and soft: nothing like a verdict
        "mover" -> listOf(Tone(587.3, 200, 0.45), Tone(0.0, 60, 0.0), Tone(880.0, 320, 0.45))
        else -> emptyList()
    }

    /** The attention call for a big trip: two quick rising runs and a long high note, full volume. */
    fun bigTripCall(): List<Tone> = listOf(
        Tone(1046.5, 70, 1.0), Tone(1318.5, 70, 1.0), Tone(1568.0, 70, 1.0), Tone(2093.0, 90, 1.0), Tone(0.0, 50, 0.0),
        Tone(1046.5, 70, 1.0), Tone(1318.5, 70, 1.0), Tone(1568.0, 70, 1.0), Tone(2093.0, 400, 1.0), Tone(0.0, 220, 0.0),
    )

    /** What plays for an offer: the call for a big trip (if it is one), then the verdict melody. */
    fun sequence(light: String, big: Boolean): List<Tone> = (if (big) bigTripCall() else emptyList()) + melody(light)

    /** 16-bit PCM of the notes, each with a short fade in/out so it never clicks. */
    fun pcm(tones: List<Tone>): ShortArray {
        val out = ArrayList<Short>()
        for (t in tones) {
            val n = RATE * t.ms / 1000
            val fade = min(n / 4, RATE * 12 / 1000)
            for (i in 0 until n) {
                val env = when {
                    t.hz == 0.0 -> 0.0
                    i < fade -> i.toDouble() / fade
                    i > n - fade -> (n - i).toDouble() / fade
                    else -> 1.0
                }
                // A touch of the octave makes it brighter than a pure sine.
                val s = sin(2 * PI * t.hz * i / RATE) * 0.8 + sin(4 * PI * t.hz * i / RATE) * 0.2
                out += (s * env * t.volume * Short.MAX_VALUE * 0.8).toInt().toShort()
            }
        }
        return out.toShortArray()
    }

    private fun pattern(light: String, big: Boolean): LongArray = if (big) longArrayOf(0, 250, 80, 250, 80, 500) else when (light) {
        "verde" -> longArrayOf(0, 120)
        "amarelo" -> longArrayOf(0, 120, 120, 120)
        "vermelho" -> longArrayOf(0, 600)
        "mover" -> longArrayOf(0, 60, 90, 60, 90, 60)
        else -> longArrayOf()
    }

    fun signal(context: Context, light: String, vibrate: Boolean, sound: Boolean, big: Boolean = false) {
        if (vibrate) {
            val p = pattern(light, big)
            if (p.isNotEmpty()) runCatching {
                val v = if (Build.VERSION.SDK_INT >= 31) {
                    (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                v.vibrate(VibrationEffect.createWaveform(p, -1))
            }
        }
        if (sound) play(sequence(light, big))
    }

    /** Plays over music like navigation prompts do (the music dips for a moment). */
    private fun play(tones: List<Tone>) {
        if (tones.isEmpty()) return
        runCatching {
            val data = pcm(tones)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(data.size * 2)
                .build()
            track.write(data, 0, data.size)
            track.setNotificationMarkerPosition(data.size)
            track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(t: AudioTrack) = t.release()
                override fun onPeriodicNotification(t: AudioTrack) {}
            })
            track.play()
        }
    }
}
