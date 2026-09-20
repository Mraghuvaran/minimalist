package com.minimalist.launcher.ui

import androidx.compose.runtime.Immutable
import com.minimalist.launcher.data.AppInfo

@Immutable
data class DisplayApp(
    val info: AppInfo,
    val displayName: String,
    val isFavorite: Boolean,
    val isHidden: Boolean,
    val isLocked: Boolean,
    val lowerDisplay: String = "",
    val lowerOriginal: String = "",
    val alias: String? = null,
    val highlight: IntRange? = null
)
