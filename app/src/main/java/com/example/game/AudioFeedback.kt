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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Semaphore
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural PCM synthesizer for crisp SFX and optional background heist groove
 * with zero missing audio assets and strict AudioTrack resource cleanup.
 */
class AudioFeedback(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val trackSlots = Semaphore(6)

    @Volatile
    var soundEnabled: Boolean = true

    @Volatile
    var musicEnabled: Boolean = true
        set(value) {
            field = value
            if (value && !musicPaused && !released) {
                startBackgroundMusic()
            } else {
                stopBackgroundMusic()
            }
        }

    @Volatile
    var hapticsEnabled: Boolean = true

    @Volatile
    private var musicPaused: Boolean = false

    @Volatile
    private var released: Boolean = false

    private var musicJob: Job? = null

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

    fun startBackgroundMusic() {
        if (released || !musicEnabled || musicPaused) return
        if (musicJob?.isActive == true) return
        musicJob = scope.launch {
            val sampleRate = 22050
            val bpm = 112.0
            val stepSec = 60.0 / bpm / 2.0 // eighth-note groove
            val stepSamples = (sampleRate * stepSec).toInt()
            // Funky stealth bassline (Hz)
            val bassPattern = floatArrayOf(
                110.0f, 0f, 130.81f, 146.83f,
                110.0f, 0f, 164.81f, 146.83f,
                98.0f, 0f, 110.0f, 130.81f,
                146.83f, 0f, 130.81f, 110.0f
            )
            val padNotes = floatArrayOf(220f, 261.63f, 329.63f, 293.66f)
            var stepIndex = 0
            var track: AudioTrack? = null
            try {
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(stepSamples * 4)
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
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
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                track.play()

                val buf = ShortArray(stepSamples)
                while (isActive && musicEnabled && !musicPaused && !released) {
                    val bassFreq = bassPattern[stepIndex % bassPattern.size]
                    val padFreq = padNotes[(stepIndex / 4) % padNotes.size]
                    val hasHat = stepIndex % 2 == 1
                    for (i in 0 until stepSamples) {
                        val t = i.toDouble() / sampleRate
                        val env = (1.0 - (i.toDouble() / stepSamples)).toFloat()
                        var sample = 0f
                        if (bassFreq > 0f) {
                            val attack = (i / 140f).coerceAtMost(1f)
                            val wave = sin(2.0 * PI * bassFreq * t).toFloat() * 0.7f +
                                sin(4.0 * PI * bassFreq * t).toFloat() * 0.3f
                            sample += wave * 0.055f * env * attack
                        }
                        // Soft warm mall synth pad
                        sample += sin(2.0 * PI * padFreq * t).toFloat() * 0.018f
                        // Crisp quiet hi-hat tick
                        if (hasHat && i < 500) {
                            val hatEnv = 1f - (i / 500f)
                            sample += (Random.nextFloat() * 2f - 1f) * 0.018f * hatEnv
                        }
                        buf[i] = (sample * Short.MAX_VALUE)
                            .toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                    }
                    val written = track.write(buf, 0, buf.size)
                    if (written < 0) break
                    stepIndex = (stepIndex + 1) % 64
                }
            } catch (_: Throwable) {
                // Gracefully ignore on environments without audio hardware (e.g. unit tests)
            } finally {
                try {
                    track?.stop()
                } catch (_: Throwable) {
                }
                try {
                    track?.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun setPaused(paused: Boolean) {
        musicPaused = paused
        if (paused) {
            stopBackgroundMusic()
        } else if (musicEnabled && !released) {
            startBackgroundMusic()
        }
    }

    private fun stopBackgroundMusic() {
        musicJob?.cancel()
        musicJob = null
    }

    fun release() {
        released = true
        stopBackgroundMusic()
        scope.cancel()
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

    fun playJump() {
        vibrate(18, 70)
        playToneSequence(listOf(320f to 40, 520f to 55), 0.16f)
    }

    fun playLand() {
        vibrate(16, 65)
        playToneSequence(listOf(150f to 45), 0.14f)
    }

    fun playPowerUp() {
        vibrate(50, 150)
        playToneSequence(listOf(587f to 55, 880f to 60, 1175f to 95), 0.22f)
    }

    fun playComboUp(combo: Int) {
        val base = (520f + (combo.coerceAtMost(6) * 85f))
        playToneSequence(listOf(base to 50, base * 1.25f to 80), 0.20f)
    }

    fun playCopAlert() {
        vibrate(40, 140)
        playToneSequence(listOf(880f to 65, 660f to 75), 0.20f)
    }

    fun playSirenBoost() {
        vibrate(75, 175)
        playToneSequence(listOf(620f to 80, 920f to 90, 620f to 80, 960f to 110), 0.22f)
    }

    fun playCountdownTick(go: Boolean) {
        vibrate(if (go) 60 else 20, if (go) 160 else 80)
        if (go) {
            playToneSequence(listOf(880f to 70, 1318f to 140), 0.24f)
        } else {
            playToneSequence(listOf(523f to 75), 0.18f)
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
        if (!soundEnabled || released) return
        if (!trackSlots.tryAcquire()) return
        scope.launch {
            try {
                val sampleRate = 22050
                val totalSamples = notes.sumOf { (sampleRate * it.second) / 1000 }
                if (totalSamples <= 0) return@launch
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
                        pcm[offset + i] = (sample * Short.MAX_VALUE)
                            .toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                    }
                    offset += count
                }
                writePcm(pcm, sampleRate)
            } catch (_: Throwable) {
            } finally {
                trackSlots.release()
            }
        }
    }

    private fun playNoiseBurst(durationMs: Int, gain: Float) {
        if (!soundEnabled || released) return
        if (!trackSlots.tryAcquire()) return
        scope.launch {
            try {
                val sampleRate = 22050
                val count = (sampleRate * durationMs) / 1000
                if (count <= 0) return@launch
                val pcm = ShortArray(count)
                for (i in 0 until count) {
                    val decay = 1f - (i.toFloat() / count)
                    val s = (Random.nextFloat() * 2f - 1f) * gain * decay
                    pcm[i] = (s * Short.MAX_VALUE).toInt().toShort()
                }
                writePcm(pcm, sampleRate)
            } catch (_: Throwable) {
            } finally {
                trackSlots.release()
            }
        }
    }

    private suspend fun writePcm(pcm: ShortArray, sampleRate: Int) {
        var track: AudioTrack? = null
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(pcm.size * 2)
            track = AudioTrack.Builder()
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
            delay((pcm.size * 1000L / sampleRate) + 45L)
        } finally {
            try {
                track?.stop()
            } catch (_: Throwable) {
            }
            try {
                track?.release()
            } catch (_: Throwable) {
            }
        }
    }
}
