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
 * Cute UI sounds ("earcons") — Mixkit royalty-free assets when present,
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
 * - tick: continuous-scroll granularity (grid rolling) — near-silent, so it
 *   can repeat at scroll cadence without ever becoming the main event.
 *
 * Playback is via [SoundPool] (right API for short UI sounds) with
 * `USAGE_MEDIA`, so it follows the music volume users actually turn up.
 * Multi-modal by design: sound always accompanies a haptic + visual, never
 * carries meaning alone. Skipped in silent/vibrate mode; never throws,
 * never blocks the UI thread.
 *
 * Mixkit Sound Effects License: free for commercial use, no attribution required.
 * Sources: "Cool interface click tone" (pop), "Relaxing bell chime" (chime),
 * "Click error" (thunk) — https://mixkit.co/license/#sfxFree
 */
object UiSounds {

    private const val TAG = "UiSounds"
    private const val SAMPLE_RATE = 22050
    private const val AMPLITUDE = 0.6

    private const val ASSET_POP = "pop"
    private const val ASSET_CHIME = "chime"
    private const val ASSET_THUNK = "thunk"
    private const val ASSET_TICK = "tick"

    /** Scroll ticks are beddable: they repeat, so they must sit well under the mix. */
    private const val VOLUME_TICK = 0.32f

    private val lock = Any()
    private var soundPool: SoundPool? = null
    private val sampleIds = mutableMapOf<String, Int>() // asset name -> sampleId (0 = missing)
    private val loadedSamples = mutableSetOf<Int>()

    // --- Synthesized fallback (used when an asset is missing/not yet loaded) ---

    private val synthPop: ShortArray by lazy {
        // Click transient + downward sweep = snappy tap.
        normalize(
            mix(
                noiseBurst(ms = 6, decay = 220.0),
                sweep(freqFromHz = 720.0, freqToHz = 520.0, ms = 90, decay = 30.0, harmonicGain = 0.25f),
                overlapMs = 6
            )
        )
    }
    private val synthChime: ShortArray by lazy {
        val e5 = bell(659.3, ms = 150, decay = 11.0)
        val g5 = bell(784.0, ms = 150, decay = 11.0)
        val c6 = bell(1046.5, ms = 260, decay = 7.0)
        normalize(mix(mix(e5, g5), c6))
    }
    private val synthThunk: ShortArray by lazy {
        val first = warmTone(329.6, 329.6, ms = 140, decay = 13.0)
        val second = warmTone(261.6, 240.0, ms = 220, decay = 11.0)
        normalize(mix(first, second))
    }
    private val synthTick: ShortArray by lazy {
        // Barely-there high click: tiny noise transient plus a fast tight sweep.
        normalize(
            mix(
                noiseBurst(ms = 2, decay = 700.0),
                sweep(freqFromHz = 2400.0, freqToHz = 1800.0, ms = 30, decay = 45.0, harmonicGain = 0.1f),
                overlapMs = 1
            ),
            peak = 0.5f
        )
    }

    fun pop(context: Context, enabled: Boolean) =
        play(context, enabled, ASSET_POP, synthPop, "pop")

    fun chime(context: Context, enabled: Boolean) =
        play(context, enabled, ASSET_CHIME, synthChime, "chime")

    fun thunk(context: Context, enabled: Boolean) =
        play(context, enabled, ASSET_THUNK, synthThunk, "thunk")

    /** Scroll cadence only. Callers must rate-limit this; it is not a tap sound. */
    fun tick(context: Context, enabled: Boolean) =
        play(context, enabled, ASSET_TICK, synthTick, "tick", volume = VOLUME_TICK)

    private fun play(
        context: Context,
        enabled: Boolean,
        assetName: String,
        synthPcm: ShortArray,
        name: String,
        volume: Float = 1f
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
        if (playAsset(appContext, assetName, name, volume)) return
        playSynth(synthPcm, name, volume)
    }

    /** @return true if the asset played. */
    private fun playAsset(appContext: Context, assetName: String, name: String, volume: Float): Boolean {
        try {
            val pool = pool(appContext) ?: return false
            val sampleId = synchronized(lock) {
                sampleIds[assetName] ?: run {
                    val resId = try {
                        appContext.resources.getIdentifier(assetName, "raw", appContext.packageName)
                    } catch (_: Exception) { 0 } catch (_: Error) { 0 }
                    if (resId == 0) {
                        android.util.Log.d(TAG, "$name: no res/raw asset, using synth")
                        sampleIds[assetName] = 0
                        0
                    } else {
                        val loaded = try {
                            pool.load(appContext, resId, 1)
                        } catch (_: Exception) { 0 } catch (_: Error) { 0 }
                        // Never cache a load() failure: that would pin this asset to
                        // permanent synth fallback even though the resource exists.
                        if (loaded != 0) sampleIds[assetName] = loaded
                        loaded
                    }
                }
            }
            if (sampleId == 0 || !synchronized(lock) { sampleId in loadedSamples }) return false
            val streamId = try {
                pool.play(sampleId, volume, volume, 1, 0, 1f)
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

    /**
     * Bell-like tone: fundamental plus inharmonic upper partials that decay
     * faster, which is what makes chimes shimmer instead of buzz.
     */
    private fun bell(freqHz: Double, ms: Int, decay: Double): ShortArray {
        val partials = listOf(
            Triple(1.0, 1.0f, 1.0),
            Triple(2.01, 0.35f, 1.7),
            Triple(2.74, 0.22f, 2.4),
            Triple(5.43, 0.1f, 3.2)
        )
        val n = (SAMPLE_RATE * ms / 1000).coerceAtLeast(1)
        return ShortArray(n) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val attack = 1.0 - exp(-140.0 * t)
            var sample = 0.0
            for ((ratio, gain, decayMul) in partials) {
                sample += sin(2.0 * PI * freqHz * ratio * t) * gain * exp(-decay * decayMul * t)
            }
            (sample * attack * AMPLITUDE * 0.5f * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /**
     * Warm low tone: fundamental plus a soft sub-octave. Dull and round,
     * never harsh — for error feedback.
     */
    private fun warmTone(freqFromHz: Double, freqToHz: Double, ms: Int, decay: Double): ShortArray {
        val n = (SAMPLE_RATE * ms / 1000).coerceAtLeast(1)
        val durationS = n.toDouble() / SAMPLE_RATE
        return ShortArray(n) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val phase = 2.0 * PI * (freqFromHz * t + (freqToHz - freqFromHz) * t * t / (2.0 * durationS))
            val env = exp(-decay * t) * (1.0 - exp(-80.0 * t))
            val sample = sin(phase) + sin(phase * 0.5) * 0.45f + sin(phase * 2.0) * 0.1f
            (sample * env * AMPLITUDE * 0.55f * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /** Millisecond noise click — the attack transient real taps have. */
    private fun noiseBurst(ms: Int, decay: Double): ShortArray {
        val n = (SAMPLE_RATE * ms / 1000).coerceAtLeast(1)
        val random = java.util.Random()
        return ShortArray(n) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            ((random.nextFloat() * 2f - 1f) * exp(-decay * t) * AMPLITUDE * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    /** Scale to a consistent peak so every earcon is equally audible. */
    private fun normalize(pcm: ShortArray, peak: Float = 0.89f): ShortArray {
        var max = 0
        for (s in pcm) {
            val abs = kotlin.math.abs(s.toInt())
            if (abs > max) max = abs
        }
        if (max == 0) return pcm
        val scale = peak * Short.MAX_VALUE / max
        return ShortArray(pcm.size) { i ->
            (pcm[i] * scale).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun playSynth(pcm: ShortArray, name: String, volume: Float) {
        if (pcm.isEmpty()) return
        // Scale once, up front: writing full-volume frames and hoping the mixer
        // behaves would make scroll ticks as loud as taps.
        val out = if (volume >= 0.999f) pcm else ShortArray(pcm.size) { i ->
            (pcm[i] * volume).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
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
                        .setBufferSizeInBytes(out.size * 2)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()
                } else {
                    @Suppress("DEPRECATION")
                    AudioTrack(
                        AudioManager.STREAM_SYSTEM,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        out.size * 2,
                        AudioTrack.MODE_STATIC
                    )
                }
                try {
                    if (track.state != AudioTrack.STATE_INITIALIZED) {
                        android.util.Log.w(TAG, "$name failed: track state ${track.state}")
                        return@Thread
                    }
                    track.play()
                    val written = track.write(out, 0, out.size)
                    android.util.Log.d(TAG, "$name playing synth: frames=${out.size} written=$written")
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
