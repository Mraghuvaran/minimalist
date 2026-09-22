package com.minimalist.launcher.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.minimalist.launcher.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun shareQuoteImage(context: Context, quote: String) {
    if (quote.isBlank()) return
    try {
        val bmp = withContext(Dispatchers.IO) { renderQuoteBitmap(context, quote) } ?: return
        try {
            val uri = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                // prune old shares
                try {
                    dir.listFiles()?.sortedByDescending { it.lastModified() }
                        ?.drop(5)?.forEach { try { it.delete() } catch (_: Exception) {} }
                } catch (_: Exception) {}
                val file = File(dir, "quote-${System.currentTimeMillis()}.png")
                file.outputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, "Share thought").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    } catch (e: Exception) {
        Log.w("MinimalistLauncher", "share quote failed: ${e.message}")
    } catch (e: Error) {
        // Bitmap/IO paths throw Errors (OOM) — rule 1: always catch both.
        Log.w("MinimalistLauncher", "share quote failed: ${e.message}")
    }
}

private fun renderQuoteBitmap(context: Context, quote: String): Bitmap? {
    return try {
        val w = 1080
        val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFF000000.toInt())

        val quoteFont = try {
            ResourcesCompat.getFont(context, R.font.inter_light)
        } catch (_: Exception) {
            null
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 56f
            quoteFont?.let { typeface = it }
        }
        val layout = StaticLayout.Builder.obtain(quote, 0, quote.length, paint, w - 240)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(18f, 1f)
            .setIncludePad(false)
            .build()
        val totalH = layout.height + 220
        val top = ((h - totalH) / 2f).coerceAtLeast(80f)
        canvas.save()
        canvas.translate(120f, top)
        layout.draw(canvas)
        canvas.restore()

        val captionFont = try {
            ResourcesCompat.getFont(context, R.font.inter_medium)
        } catch (_: Exception) {
            null
        }
        val caption = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF8A8A8A.toInt()
            textSize = 30f
            textAlign = Paint.Align.CENTER
            captionFont?.let { typeface = it }
        }
        canvas.drawText("— M I N I M A L I S T", w / 2f, h - 140f, caption)
        bmp
    } catch (e: Exception) {
        Log.w("MinimalistLauncher", "render quote failed: ${e.message}")
        null
    } catch (e: Error) {
        // 1080x1350 ARGB_8888 ≈ 5.7 MB: OOM lands here, not in the Exception catch.
        Log.w("MinimalistLauncher", "render quote failed: ${e.message}")
        null
    }
}
