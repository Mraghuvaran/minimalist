package com.minimalist.launcher.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Cute synthesized UI sounds — zero assets, generated as tiny PCM sine bursts.
 *
 * - pop: app launch / dialog confirm (soft 70ms blip).
 * - chime: focus complete / PIN set (gentle two-note hello).
 * - thunk: wrong PIN / blocked action (soft low "uh-oh").
 *
 * Everything is best-effort: quiet, short, skipped in silent/vibrate mode,
 * never throws, never blocks the UI thread.
 */
object UiSounds {

    private const val SAMPLE_RATE = 22050
    private const val AMPLITUDE = 0.22 // subtle, not startling

    private val popPcm: ShortArray by lazy { tone(freqHz = 620.0, ms = 70, decay = 34.0) }
    private val chimePcm: ShortArray by lazy {
        // G5 -> D6, cross-faded for a "hello!" lilt.
        val first = tone(freqHz = 784.0, ms = 110, decay = 20.0)
        val second = tone(freqHz = 1174.7, ms = 160, decay = 14.0)
        val overlap = SAMPLE_RATE * 40 / 1000
        val out = ShortArray(first.size + second.size - overlap)
        first.copyInto(out, 0, 0, first.size)
        for (i in second.indices) {
            val idx = first.size - overlap + i
            if (idx in out.indices) {
                out[idx] = ((out[idx] + second[i]) / 2).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        out
    }
    private val thunkPcm: ShortArray by lazy {
        // Low sine + soft harmonic = wooden "tok".
        val base = tone(freqHz = 196.0, ms = 130, decay = 26.0)
        val harmonic = tone(freqHz = 392.0, ms = 130, decay = 30.0)
        ShortArray(base.size) { i ->
            ((base[i] * 0.7f + harmonic[i] * 0.3f)).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    fun pop(context: Context, enabled: Boolean) = play(context, enabled, popPcm)
    fun chime(context: Context, enabled: Boolean) = play(context, enabled, chimePcm)
    fun thunk(context: Context, enabled: Boolean) = play(context, enabled, thunkPcm)

    private fun tone(freqHz: Double, ms: Int, decay: Double): ShortArray {
        val n = (SAMPLE_RATE * ms / 1000).coerceAtLeast(1)
        return ShortArray(n) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-decay * t) * (1.0 - exp(-90.0 * t)) // click-free attack, soft decay
            (sin(2.0 * PI * freqHz * t) * env * AMPLITUDE * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun play(context: Context, enabled: Boolean, pcm: ShortArray) {
        if (!enabled || pcm.isEmpty()) return
        try {
            val audioManager =
                context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            // Respect silent/vibrate: cute sounds never interrupt quiet.
            if (audioManager != null && audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        } catch (_: Exception) {
            return
        } catch (_: Error) {
            return
        }
        Thread({
            try {
                val track = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(SAMPLE_RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(pcm.size * 2)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()
                } else {
                    @Suppress("DEPRECATION")
                    AudioTrack(
                        AudioManager.STREAM_SYSTEM,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        pcm.size * 2,
                        AudioTrack.MODE_STATIC
                    )
                }
                try {
                    if (track.state != AudioTrack.STATE_INITIALIZED) return@Thread
                    track.write(pcm, 0, pcm.size)
                    track.play()
                    // Block only this throwaway thread until the blip finishes.
                    Thread.sleep((pcm.size * 1000L / SAMPLE_RATE) + 30L)
                    track.stop()
                } finally {
                    try {
                        track.release()
                    } catch (_: Exception) {
                    } catch (_: Error) {
                    }
                }
            } catch (_: Exception) {
            } catch (_: Error) {
            }
        }, "UiSounds").apply { isDaemon = true }.start()
    }
}
