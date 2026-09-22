package com.minimalist.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Log
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class AppIconCache(context: Context) {

    private val appContext = context.applicationContext

    // App-scoped: the cache outlives any single screen/ViewModel.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val memory = object : LruCache<String, Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = try {
            value.byteCount / 1024
        } catch (_: Exception) {
            1
        } catch (_: Error) {
            1
        }
    }

    // Coalesces concurrent loads for the same package: rapid scroll re-requests
    // share one PackageManager IPC + decode instead of fanning out N identical loads.
    private val inFlight = mutableMapOf<String, Deferred<Bitmap?>>()
    private val inFlightMutex = Mutex()

    // Last known disk/memory version per package. Stale cleanup runs only when
    // updateTime actually changed — not a snapshot()+listFiles() scan on every miss.
    private val knownVersion = mutableMapOf<String, Long>()
    private val versionMutex = Mutex()

    private val dir: File by lazy {
        File(appContext.filesDir, "app_icons").apply { mkdirs() }
    }

    // Package names are safe in practice, but sanitize anyway: an exotic name
    // (overlong, separators) must never break the cache dir or exceed NAME_MAX.
    private fun safeName(pkg: String): String {
        if (pkg.isEmpty()) return "unknown"
        val sb = StringBuilder(pkg.length)
        for (c in pkg) {
            sb.append(if (c.isLetterOrDigit() || c == '.' || c == '_' || c == '-') c else '_')
        }
        val s = sb.toString()
        return if (s.length > 120) s.take(120) + "_" + s.hashCode().toString(16) else s
    }

    private fun fileFor(pkg: String, updateTime: Long): File =
        File(dir, "${safeName(pkg)}_${updateTime}.png")

    private fun legacyFileFor(pkg: String, updateTime: Long): File =
        File(dir, "${pkg}_${updateTime}.png")

    private fun cacheKey(pkg: String, updateTime: Long): String = "$pkg@$updateTime"

    suspend fun loadIcon(pkg: String, updateTime: Long): Bitmap? {
        val key = cacheKey(pkg, updateTime)
        try {
            memory.get(key)?.let { return it }
        } catch (_: Exception) {
        } catch (_: Error) {
        }
        val deferred = inFlightMutex.withLock {
            inFlight[key]
                ?: scope.async { loadIconUncached(pkg, updateTime, key) }.also { inFlight[key] = it }
        }
        return try {
            deferred.await()
        } catch (_: Exception) {
            null
        } catch (_: Error) {
            null
        } finally {
            try {
                inFlightMutex.withLock {
                    if (inFlight[key] === deferred) inFlight.remove(key)
                }
            } catch (_: Exception) {
            } catch (_: Error) {
            }
        }
    }

    private suspend fun loadIconUncached(pkg: String, updateTime: Long, key: String): Bitmap? {
        return try {
            val file = fileFor(pkg, updateTime)
            if (!file.exists()) {
                // Backward compat: pick up icons cached under the legacy raw name.
                val legacy = legacyFileFor(pkg, updateTime)
                if (legacy.exists() && legacy.absolutePath != file.absolutePath) {
                    try {
                        if (legacy.renameTo(file)) {
                            // migrated
                        }
                    } catch (_: Exception) {
                    } catch (_: Error) {
                    }
                }
            }
            if (file.exists()) {
                try {
                    BitmapFactory.decodeFile(file.absolutePath)?.let { bmp ->
                        try {
                            memory.put(key, bmp)
                        } catch (_: Exception) {
                        } catch (_: Error) {
                        }
                        return bmp
                    }
                } catch (_: OutOfMemoryError) {
                    return null
                } catch (_: Exception) {
                } catch (_: Error) {
                }
            }
            // Stale eviction only when this package actually updated (rare path).
            val prev = versionMutex.withLock { knownVersion.put(pkg, updateTime) }
            if (prev != null && prev != updateTime) {
                try {
                    memory.remove(cacheKey(pkg, prev))
                } catch (_: Exception) {
                } catch (_: Error) {
                }
                fileFor(pkg, prev).delete()
                legacyFileFor(pkg, prev).delete()
            } else if (prev == null) {
                // knownVersion is in-memory only, so after a process restart nobody
                // remembers the previous updateTime — sweep the dir once per package
                // or stale copies accumulate for every app update.
                pruneStaleFiles(pkg, updateTime)
            }
            // Lazily create dir only on a real miss (avoids filesDir I/O on warm hits above).
            dir.mkdirs()

            val drawable = try {
                appContext.packageManager.getApplicationIcon(pkg)
            } catch (e: Exception) {
                return null
            } catch (e: Error) {
                return null
            }
            val bmp = drawableToBitmap(drawable, 144) ?: return null
            try {
                // Atomic write: tmp + rename so concurrent readers never see a partial file.
                val tmp = File(dir, "${safeName(pkg)}_${updateTime}.tmp")
                tmp.outputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                if (!tmp.renameTo(file)) {
                    tmp.delete()
                    file.outputStream().use { out ->
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
            } catch (e: Exception) {
                Log.w("MinimalistLauncher", "icon cache write failed: ${e.message}")
            } catch (e: Error) {
                Log.w("MinimalistLauncher", "icon cache write failed: ${e.message}")
            }
            try {
                memory.put(key, bmp)
            } catch (_: Exception) {
            } catch (_: Error) {
            }
            bmp
        } catch (e: Exception) {
            Log.w("MinimalistLauncher", "icon load failed for $pkg: ${e.message}")
            null
        } catch (e: Error) {
            Log.w("MinimalistLauncher", "icon load failed for $pkg: ${e.message}")
            null
        }
    }

    fun clearMemory() {
        memory.evictAll()
    }

    /**
     * Deletes cached PNGs/TMPs for [pkg] whose embedded updateTime differs from
     * [updateTime]. Matches both the sanitized and legacy raw-name schemes, and
     * requires the version suffix to parse as a Long so a package whose safe name
     * happens to prefix another's can never eat its files.
     */
    private fun pruneStaleFiles(pkg: String, updateTime: Long) {
        try {
            val safe = safeName(pkg)
            dir.listFiles()?.forEach { f ->
                val name = f.name
                if (!name.endsWith(".png") && !name.endsWith(".tmp")) return@forEach
                val base = name.substringBeforeLast('_')
                if (base != safe && base != pkg) return@forEach
                val version = name.substringAfterLast('_').substringBefore('.').toLongOrNull()
                    ?: return@forEach
                if (version == updateTime) return@forEach
                try {
                    f.delete()
                } catch (_: Exception) {
                } catch (_: Error) {
                }
            }
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap? {
        return try {
            if (drawable is BitmapDrawable) {
                try {
                    drawable.bitmap?.let { src ->
                        if (src.width == sizePx && src.height == sizePx) return src
                        if (!src.isRecycled) return Bitmap.createScaledBitmap(src, sizePx, sizePx, true)
                    }
                } catch (_: Exception) {
                } catch (_: Error) {
                }
            }
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            bmp
        } catch (e: Exception) {
            Log.w("MinimalistLauncher", "icon rasterize failed: ${e.message}")
            null
        } catch (e: Error) {
            Log.w("MinimalistLauncher", "icon rasterize failed: ${e.message}")
            null
        }
    }
}
