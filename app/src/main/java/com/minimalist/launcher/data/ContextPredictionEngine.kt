package com.minimalist.launcher.data

import com.minimalist.launcher.ui.DisplayApp

object ContextPredictionEngine {

    enum class TimeSlot {
        MORNING,     // 05:00 - 11:59
        AFTERNOON,   // 12:00 - 17:59
        EVENING,     // 18:00 - 22:59
        NIGHT        // 23:00 - 04:59
    }

    fun getTimeSlot(hourOfDay: Int): TimeSlot = when (hourOfDay) {
        in 5..11 -> TimeSlot.MORNING
        in 12..17 -> TimeSlot.AFTERNOON
        in 18..22 -> TimeSlot.EVENING
        else -> TimeSlot.NIGHT
    }

    /**
     * Scores candidate apps based on foreground usage, historical launches,
     * and time-slot context weights entirely on-device with zero network access.
     */
    fun rankPredictions(
        candidatePackages: List<String>,
        apps: List<AppInfo>,
        launchCounts: Map<String, Int>,
        hourOfDay: Int
    ): List<String> {
        val byPackage = apps.associateBy { it.packageName }
        val slot = getTimeSlot(hourOfDay)

        return candidatePackages.filter { it in byPackage }
            .map { pkg ->
                val app = byPackage[pkg]!!
                val launches = launchCounts[pkg] ?: 0
                var score = launches.coerceAtMost(100) * 2

                // Time-of-day category heuristic boost based on package keywords
                val lowerName = app.originalName.lowercase()
                val lowerPkg = pkg.lowercase()

                when (slot) {
                    TimeSlot.MORNING -> {
                        if (matchesKeywords(lowerName, lowerPkg, listOf("news", "calendar", "mail", "weather", "alarm", "clock", "transit", "bus", "train"))) {
                            score += 50
                        }
                    }
                    TimeSlot.AFTERNOON -> {
                        if (matchesKeywords(lowerName, lowerPkg, listOf("task", "work", "meet", "slack", "teams", "office", "notes", "calc", "docs"))) {
                            score += 50
                        }
                    }
                    TimeSlot.EVENING -> {
                        if (matchesKeywords(lowerName, lowerPkg, listOf("cook", "food", "health", "fitness", "run", "music", "podcast"))) {
                            score += 50
                        }
                    }
                    TimeSlot.NIGHT -> {
                        if (matchesKeywords(lowerName, lowerPkg, listOf("book", "read", "kindle", "sleep", "meditat", "zen", "alarm", "clock"))) {
                            score += 50
                        }
                    }
                }

                pkg to score
            }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
            .map { it.first }
    }

    private fun matchesKeywords(name: String, pkg: String, keywords: List<String>): Boolean =
        keywords.any { kw -> name.contains(kw) || pkg.contains(kw) }
}
