package com.minimalist.launcher.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.SoundPool
import android.os.Build
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Cute UI sounds ("earcons") — Pixabay royalty-free assets when present,
 * synthesized fallback otherwise.
 *
 * Asset files live in `app/src/main/res/raw/` as `pop.mp3`, `chime.mp3`,
 * `thunk.mp3` (mp3/wav/ogg all work; lowercase names required). They are
 * resolved with `getIdentifier`, so the app compiles and runs even before
 * the files are added — anything missing falls back to the built-in synth.
 *
 * Roles (per Material/Apple earcon research):
 * - pop: tap micro-interaction (short click).
 * - chime: success hero (focus complete, PIN set) — ascending, bright.
 * - thunk: error/blocked — descending, dull, always with on-screen text.
 *
 * Playback is via [SoundPool] (right API for short UI sounds) with
 * `USAGE_MEDIA`, so it follows the music volume users actually turn up.
 * Multi-modal by design: sound always accompanies a haptic + visual, never
 * carries meaning alone. Skipped in silent/vibrate mode; never throws,
 * never blocks the UI thread.
 *
 * Pixabay Content License: free for commercial use, no attribution required.
 */
object UiSounds {

    private const val TAG = "UiSounds"
    private const val SAMPLE_RATE = 22050
    private const val AMPLITUDE = 0.6

    private const val ASSET_POP = "pop"
    private const val ASSET_CHIME = "chime"
    private const val ASSET_THUNK = "thunk"

    private val lock = Any()
    private var soundPool: SoundPool? = null
    private val sampleIds = mutableMapOf<String, Int>() // asset name -> sampleId (0 = missing)
    private val loadedSamples = mutableSetOf<Int>()

    // --- Synthesized fallback (used when an asset is missing/not yet loaded) ---

    private val synthPop: ShortArray by lazy {
        sweep(freqFromHz = 720.0, freqToHz = 520.0, ms = 90, decay = 30.0, harmonicGain = 0.25f)
    }
    private val synthChime: ShortArray by lazy {
        val e5 = sweep(659.3, 659.3, ms = 140, decay = 12.0, harmonicGain = 0.2f)
        val g5 = sweep(784.0, 784.0, ms = 140, decay = 12.0, harmonicGain = 0.2f)
        val c6 = sweep(1046.5, 1046.5, ms = 220, decay = 8.0, harmonicGain = 0.2f)
        mix(mix(e5, g5), c6)
    }
    private val synthThunk: ShortArray by lazy {
        val first = sweep(329.6, 329.6, ms = 140, decay = 14.0, harmonicGain = 0.1f)
        val second = sweep(261.6, 246.0, ms = 200, decay = 12.0, harmonicGain = 0.1f)
        mix(first, second)
    }

    fun pop(context: Context, enabled: Boolean) =
        play(context, enabled, ASSET_POP, synthPop, "pop")

    fun chime(context: Context, enabled: Boolean) =
        play(context, enabled, ASSET_CHIME, synthChime, "chime")

    fun thunk(context: Context, enabled: Boolean) =
        play(context, enabled, ASSET_THUNK, synthThunk, "thunk")

    private fun play(
        context: Context,
        enabled: Boolean,
        assetName: String,
        synthPcm: ShortArray,
        name: String
    ) {
        if (!enabled) {
            android.util.Log.d(TAG, "$name skipped: toggle off")
            return
        }
        val appContext = try {
            context.applicationContext
        } catch (_: Exception) {
            null
        } catch (_: Error) {
            null
        } ?: return
        try {
            val audioManager =
                appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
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
        // Prefer the Pixabay asset; fall back to synth while it loads or if absent.
        if (playAsset(appContext, assetName, name)) return
        playSynth(synthPcm, name)
    }

    /** @return true if the asset played. */
    private fun playAsset(appContext: Context, assetName: String, name: String): Boolean {
        try {
            val pool = pool(appContext) ?: return false
            val sampleId = synchronized(lock) {
                sampleIds.getOrPut(assetName) {
                    val resId = try {
                        appContext.resources.getIdentifier(assetName, "raw", appContext.packageName)
                    } catch (_: Exception) { 0 } catch (_: Error) { 0 }
                    if (resId == 0) {
                        android.util.Log.d(TAG, "$name: no res/raw asset, using synth")
                        0
                    } else {
                        try {
                            pool.load(appContext, resId, 1)
                        } catch (_: Exception) { 0 } catch (_: Error) { 0 }
                    }
                }
            }
            if (sampleId == 0 || !synchronized(lock) { sampleId in loadedSamples }) return false
            val streamId = try {
                pool.play(sampleId, 1f, 1f, 1, 0, 1f)
            } catch (_: Exception) { 0 } catch (_: Error) { 0 }
            if (streamId == 0) return false
            android.util.Log.d(TAG, "$name playing asset")
            return true
        } catch (_: Exception) {
            return false
        } catch (_: Error) {
            return false
        }
    }

    private fun pool(appContext: Context): SoundPool? {
        synchronized(lock) {
            soundPool?.let { return it }
            return try {
                val attrs = AudioAttributes.Builder()
                    // MEDIA follows the music volume users actually turn up;
                    // SONIFICATION was whisper-quiet on some ROMs.
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                SoundPool.Builder()
                    .setMaxStreams(3)
                    .setAudioAttributes(attrs)
                    .build()
                    .also { pool ->
                        pool.setOnLoadCompleteListener { _, sampleId, status ->
                            synchronized(lock) {
                                if (status == 0) loadedSamples.add(sampleId)
                            }
                        }
                        soundPool = pool
                    }
            } catch (_: Exception) {
                null
            } catch (_: Error) {
                null
            }
        }
    }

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

    private fun playSynth(pcm: ShortArray, name: String) {
        if (pcm.isEmpty()) return
        Thread({
            try {
                val track = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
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
                    android.util.Log.d(TAG, "$name playing synth: frames=${pcm.size} written=$written")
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
