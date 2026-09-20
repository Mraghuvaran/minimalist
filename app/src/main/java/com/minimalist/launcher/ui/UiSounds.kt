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
 * Cute synthesized UI sounds ("earcons") — zero assets, generated PCM.
 *
 * Designed after Material Design sound guidance + Apple HIG + UX earcon
 * research (see AGENTS.md):
 * - pop: tap micro-interaction. Short downward pitch sweep (<100ms) reads as
 *   a crisp click; paired with a tap haptic at the call site.
 * - chime: success hero (focus complete, PIN set). Ascending *major*
 *   arpeggio with a decay tail — bright, reassuring, cuts through ambient
 *   noise without startling.
 * - thunk: error/blocked. Two *descending* notes, dull timbre — informative,
 *   never jarring. Always paired with on-screen text explaining the error.
 *
 * All three share one timbre (sine + soft 2nd harmonic) so they feel like a
 * family. Multi-modal by design: sound always accompanies a haptic + visual,
 * never carries meaning alone. Skipped in silent/vibrate mode; never throws,
 * never blocks the UI thread.
 */
object UiSounds {

    private const val TAG = "UiSounds"
    private const val SAMPLE_RATE = 22050
    private const val AMPLITUDE = 0.6 // clearly audible, still gentle

    // Tap: 720 -> 520 Hz pop, 90ms. Downward sweeps read as clicks/pops.
    private val popPcm: ShortArray by lazy {
        sweep(freqFromHz = 720.0, freqToHz = 520.0, ms = 90, decay = 30.0, harmonicGain = 0.25f)
    }
    // Success: E5 -> G5 -> C6 major arpeggio (~380ms hero with a soft tail).
    private val chimePcm: ShortArray by lazy {
        val e5 = sweep(659.3, 659.3, ms = 140, decay = 12.0, harmonicGain = 0.2f)
        val g5 = sweep(784.0, 784.0, ms = 140, decay = 12.0, harmonicGain = 0.2f)
        val c6 = sweep(1046.5, 1046.5, ms = 220, decay = 8.0, harmonicGain = 0.2f)
        mix(mix(e5, g5), c6)
    }
    // Error: gentle two-note descent, E4 -> C4 (major third down = "uh-oh").
    private val thunkPcm: ShortArray by lazy {
        val first = sweep(329.6, 329.6, ms = 140, decay = 14.0, harmonicGain = 0.1f)
        val second = sweep(261.6, 246.0, ms = 200, decay = 12.0, harmonicGain = 0.1f)
        mix(first, second)
    }

    fun pop(context: Context, enabled: Boolean) = play(context, enabled, popPcm, "pop")
    fun chime(context: Context, enabled: Boolean) = play(context, enabled, chimePcm, "chime")
    fun thunk(context: Context, enabled: Boolean) = play(context, enabled, thunkPcm, "thunk")

    /**
     * Sine with linear pitch sweep [freqFromHz] -> [freqToHz], click-free
     * attack, exponential decay, and a soft octave-up harmonic for cohesion.
     */
    private fun sweep(
        freqFromHz: Double,
        freqToHz: Double,
        ms: Int,
        decay: Double,
        harmonicGain: Float
    ): ShortArray {
        val n = (SAMPLE_RATE * ms / 1000).coerceAtLeast(1)
        val durationS = n.toDouble() / SAMPLE_RATE
        return ShortArray(n) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            // Phase-integrated sweep: f(t) = f0 + (f1 - f0) * t / T.
            val phase = 2.0 * PI * (freqFromHz * t + (freqToHz - freqFromHz) * t * t / (2.0 * durationS))
            val env = exp(-decay * t) * (1.0 - exp(-120.0 * t))
            val fundamental = sin(phase)
            val harmonic = sin(2.0 * phase) * harmonicGain
            ((fundamental + harmonic) * env * AMPLITUDE * 0.85f * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /** Append [next] onto [base] with a short crossfade so notes flow. */
    private fun mix(base: ShortArray, next: ShortArray, overlapMs: Int = 40): ShortArray {
        val overlap = (SAMPLE_RATE * overlapMs / 1000).coerceAtMost(base.size).coerceAtMost(next.size)
        val out = ShortArray(base.size + next.size - overlap)
        base.copyInto(out, 0, 0, base.size)
        for (i in next.indices) {
            val idx = base.size - overlap + i
            if (idx in out.indices) {
                val mixed = if (i < overlap) {
                    val k = i.toFloat() / overlap // linear crossfade
                    out[idx] * (1f - k) + next[i] * k
                } else {
                    next[i].toFloat()
                }
                out[idx] = mixed.toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        return out
    }

    private fun play(context: Context, enabled: Boolean, pcm: ShortArray, name: String) {
        if (!enabled) {
            android.util.Log.d(TAG, "$name skipped: toggle off")
            return
        }
        if (pcm.isEmpty()) return
        try {
            val audioManager =
                context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val ringer = try {
                audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
            } catch (_: Exception) { AudioManager.RINGER_MODE_NORMAL } catch (_: Error) { AudioManager.RINGER_MODE_NORMAL }
            // Respect silent/vibrate: cute sounds never interrupt quiet.
            if (ringer != AudioManager.RINGER_MODE_NORMAL) {
                android.util.Log.d(TAG, "$name skipped: ringer mode $ringer")
                return
            }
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
                                // MEDIA follows the music volume users actually turn up;
                                // SONIFICATION was whisper-quiet on some ROMs.
                                .setUsage(AudioAttributes.USAGE_MEDIA)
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
                        .setTransferMode(AudioTrack.MODE_STREAM)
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
                    if (track.state != AudioTrack.STATE_INITIALIZED) {
                        android.util.Log.w(TAG, "$name failed: track state ${track.state}")
                        return@Thread
                    }
                    track.play()
                    val written = track.write(pcm, 0, pcm.size)
                    android.util.Log.d(TAG, "$name playing: frames=${pcm.size} written=$written")
                    // Block only this throwaway thread until the blip finishes.
                    Thread.sleep((pcm.size * 1000L / SAMPLE_RATE) + 60L)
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
