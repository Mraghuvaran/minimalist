package com.minimalist.launcher.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

class QuotesRepository(private val context: Context) {

    @Volatile
    private var cached: List<String>? = null

    suspend fun loadQuotes(): List<String> {
        cached?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val lines = context.assets.open("quotes.txt")
                    .bufferedReader()
                    .readLines()
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                cached = lines
                lines
            } catch (e: Exception) {
                Log.e("MinimalistLauncher", "quotes load failed: ${e.message}")
                cached = emptyList()
                emptyList()
            }
        }
    }

    fun randomQuote(exclude: String? = null): String? {
        val lines = cached ?: return null
        if (lines.isEmpty()) return null
        if (lines.size == 1) return lines[0]
        var pick = lines[Random.nextInt(lines.size)]
        var guard = 0
        while (pick == exclude && guard++ < 5) {
            pick = lines[Random.nextInt(lines.size)]
        }
        return pick
    }
}
