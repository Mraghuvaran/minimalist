package com.minimalist.launcher.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minimalist.launcher.data.AppIconCache

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AppRow(
    app: DisplayApp,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    number: Int? = null,
    showIcon: Boolean = false,
    iconBitmap: Bitmap? = null,
    colorful: Boolean = false,
    highlight: IntRange? = null
) {
    val palette = contrastColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = LocalIndication.current,
                // Feedback fires in the callers' Haptics.* calls (toggle-aware);
                // firing here too would double-tick and bypass the haptics setting.
                onClick = { onTap() },
                onLongClick = { onLongPress() },
                onLongClickLabel = "More options"
            )
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append(app.displayName)
                    if (app.isLocked) append(", locked")
                    if (app.isFavorite) append(", favorite")
                }
                role = Role.Button
            }
            .padding(vertical = 14.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showIcon) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    // Colourful mode keeps the icon's original palette; mono is a
                    // draw-time filter, so the cached bitmap stays colour-accurate.
                    colorFilter = if (colorful) null else MonoFilter
                )
            } else {
                Spacer(modifier = Modifier.size(24.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
        }
        if (number != null) {
            Text(
                text = remember(number) { "%02d".format(number) },
                color = palette.tertiary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.width(30.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = remember(app.displayName, highlight, palette.primary) {
                    val range = highlight
                    if (range == null || range.first < 0 || range.last >= app.displayName.length) {
                        AnnotatedString(app.displayName)
                    } else {
                        buildAnnotatedString {
                            append(app.displayName)
                            addStyle(
                                SpanStyle(
                                    color = palette.primary,
                                    fontWeight = FontWeight.Medium
                                ),
                                range.first,
                                range.last + 1
                            )
                        }
                    }
                },
                color = palette.primary,
                fontSize = if (number != null) 22.sp else 19.sp,
                fontWeight = FontWeight.Light,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = AppFontFamily, letterSpacing = 0.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            app.alias?.let { aliasName ->
                Text(
                    text = "also “$aliasName”",
                    color = palette.tertiary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Light,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (app.isLocked) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconAppRow(
    app: DisplayApp,
    showIcons: Boolean,
    iconCache: AppIconCache,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    number: Int? = null,
    colorfulIcons: Boolean = false,
    highlight: IntRange? = null,
    hapticsEnabled: Boolean = true,
    onSwipeFavorite: (() -> Unit)? = null,
    onSwipeInfo: (() -> Unit)? = null
) {
    var bitmap by remember(app.info.packageName, app.info.updateTime) {
        mutableStateOf<Bitmap?>(null)
    }
    LaunchedEffect(showIcons, app.info.packageName, app.info.updateTime) {
        if (showIcons && bitmap == null) {
            bitmap = iconCache.loadIcon(app.info.packageName, app.info.updateTime)
        }
        if (!showIcons && bitmap != null) bitmap = null
    }
    if (onSwipeFavorite == null && onSwipeInfo == null) {
        AppRow(
            app = app,
            onTap = onTap,
            onLongPress = onLongPress,
            number = number,
            showIcon = showIcons,
            iconBitmap = bitmap,
            colorful = colorfulIcons,
            highlight = highlight
        )
        return
    }
    val view = LocalView.current
    val palette = contrastColors()
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    Haptics.tap(view, hapticsEnabled)
                    onSwipeFavorite?.invoke()
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    Haptics.tap(view, hapticsEnabled)
                    onSwipeInfo?.invoke()
                }
                SwipeToDismissBoxValue.Settled -> {}
            }
            false
        }
    )
    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Only advertise the action that actually exists for this row —
                // a "PIN" hint over a row whose swipe is disabled lies to the user.
                if (onSwipeFavorite != null) {
                    Text(
                        if (app.isFavorite) "UNPIN" else "PIN",
                        color = palette.tertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                if (onSwipeInfo != null) {
                    Text(
                        "INFO",
                        color = palette.tertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        },
        content = {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AmoledBlack)
            ) {
                AppRow(
                    app = app,
                    onTap = onTap,
                    onLongPress = onLongPress,
                    number = number,
                    showIcon = showIcons,
                    iconBitmap = bitmap,
                    colorful = colorfulIcons,
                    highlight = highlight
                )
            }
        }
    )
}
