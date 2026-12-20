package com.example.game

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural PCM synthesizer for instant crisp SFX with zero missing MP3 assets.
 */
class AudioFeedback(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    var soundEnabled: Boolean = true
    var hapticsEnabled: Boolean = true

    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Exception) {
        null
    }

    fun vibrate(durationMs: Long, amplitude: Int = 110) {
        if (!hapticsEnabled || vibrator == null || !vibrator.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        } catch (_: Exception) {
        }
    }

    fun playVaultSteal() {
        vibrate(55, 160)
        playToneSequence(listOf(660f to 65, 880f to 75, 1320f to 110), 0.24f)
    }

    fun playSwapSuccess() {
        vibrate(80, 180)
        playToneSequence(listOf(523f to 70, 659f to 70, 784f to 80, 1046f to 130), 0.26f)
    }

    fun playBlendToggle(active: Boolean) {
        vibrate(30, 90)
        val notes = if (active) listOf(420f to 60, 560f to 90) else listOf(520f to 60, 380f to 80)
        playToneSequence(notes, 0.16f)
    }

    fun playQuickChatPing() {
        vibrate(25, 80)
        playToneSequence(listOf(784f to 55, 1046f to 80), 0.18f)
    }

    fun playWrongArrestSiren() {
        vibrate(220, 230)
        playToneSequence(listOf(720f to 120, 480f to 120, 720f to 120, 480f to 160), 0.28f)
        playNoiseBurst(70, 0.14f)
    }

    fun playArrestCatch() {
        vibrate(140, 210)
        playToneSequence(listOf(340f to 70, 220f to 130), 0.28f)
    }

    fun playLockpickClick(hit: Boolean) {
        vibrate(if (hit) 45 else 110, if (hit) 160 else 220)
        if (hit) playToneSequence(listOf(1180f to 45, 1520f to 65), 0.2f)
        else playToneSequence(listOf(190f to 90, 150f to 90), 0.22f)
    }

    fun playJailbreakEscape() {
        vibrate(110, 200)
        playToneSequence(listOf(440f to 60, 587f to 60, 784f to 70, 1175f to 160), 0.26f)
    }

    fun playBrushTick() {
        vibrate(12, 45)
    }

    fun playVictory() {
        vibrate(150, 200)
        playToneSequence(listOf(523f to 90, 659f to 90, 784f to 90, 1046f to 180, 1318f to 220), 0.26f)
    }

    fun playDefeat() {
        vibrate(160, 180)
        playToneSequence(listOf(392f to 130, 349f to 130, 311f to 160, 261f to 260), 0.22f)
    }

    fun playShutterBurst() {
        playNoiseBurst(38, 0.14f)
    }

    private fun playToneSequence(notes: List<Pair<Float, Int>>, gain: Float) {
        if (!soundEnabled) return
        scope.launch {
            try {
                val sampleRate = 22050
                val totalSamples = notes.sumOf { (sampleRate * it.second) / 1000 }
                val pcm = ShortArray(totalSamples)
                var offset = 0
                for ((freq, ms) in notes) {
                    val count = (sampleRate * ms) / 1000
                    for (i in 0 until count) {
                        val env = when {
                            i < 120 -> i / 120f
                            i > count - 200 -> ((count - i).coerceAtLeast(0)) / 200f
                            else -> 1f
                        }
                        val sample = sin(2.0 * PI * freq * i / sampleRate).toFloat() * gain * env
                        pcm[offset + i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    offset += count
                }
                writePcm(pcm, sampleRate)
            } catch (_: Exception) {
            }
        }
    }

    private fun playNoiseBurst(durationMs: Int, gain: Float) {
        if (!soundEnabled) return
        scope.launch {
            try {
                val sampleRate = 22050
                val count = (sampleRate * durationMs) / 1000
                val pcm = ShortArray(count)
                for (i in 0 until count) {
                    val decay = 1f - (i.toFloat() / count)
                    val s = (Random.nextFloat() * 2f - 1f) * gain * decay
                    pcm[i] = (s * Short.MAX_VALUE).toInt().toShort()
                }
                writePcm(pcm, sampleRate)
            } catch (_: Exception) {
            }
        }
    }

    private fun writePcm(pcm: ShortArray, sampleRate: Int) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(pcm.size * 2)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(pcm, 0, pcm.size)
        track.play()
        Thread.sleep((pcm.size * 1000L / sampleRate) + 40L)
        track.release()
    }
}
