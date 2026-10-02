package com.minimalist.launcher.ui

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import com.minimalist.launcher.data.AppIconCache
import com.minimalist.launcher.data.HomePager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClockHeader(
    quote: String,
    onQuoteTap: () -> Unit,
    onQuoteShare: () -> Unit,
    onQuoteBack: () -> Unit,
    canGoBack: Boolean,
    timeBlock: String,
    visitsToday: Int,
    clock24h: Boolean
) {
    val now = rememberTimeMillis()
    val context = LocalContext.current
    val timeFormat = remember(clock24h) {
        SimpleDateFormat(if (clock24h) "HH:mm" else "h:mm", Locale.getDefault())
    }
    val dateFormat = remember { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()) }
    val hourFormat = remember { SimpleDateFormat("H", Locale.getDefault()) }

    // Rule 2: BatteryManager is binder IPC — load it in an effect (off the main
    // thread), keyed on the minute, never inline in composition.
    var batteryPct by remember { mutableStateOf(-1) }
    val batteryMinute = now / 60_000L
    LaunchedEffect(batteryMinute) {
        batteryPct = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            readBatteryPct(context)
        }
    }
    val greeting = remember(now / 3_600_000L) {
        greetingForHour(hourFormat.format(Date(now)).toIntOrNull() ?: 12)
    }
    val timeText = remember(now / 60_000L, clock24h) { timeFormat.format(Date(now)) }
    val dateText = remember(now / 3_600_000L) {
        dateFormat.format(Date(now)).uppercase(Locale.getDefault())
    }
    val batteryText = if (batteryPct in 0..100) "  ·  $batteryPct%" else ""
    val hour = remember(now / 3_600_000L) {
        hourFormat.format(Date(now)).toIntOrNull() ?: 12
    }
    val block = remember(hour, timeBlock) { timeBlock.ifBlank { timeBlockForHour(hour) } }

    // P1: batched typewriter — 3 chars per frame instead of 1, ~3x fewer recompositions
    var typedCount by remember(quote) { mutableStateOf(0) }
    LaunchedEffect(quote) {
        typedCount = 0
        val total = quote.length
        if (total > 120) {
            // long quotes: reveal instantly in chunks to avoid jank
            while (typedCount < total) {
                delay(24)
                typedCount = (typedCount + 4).coerceAtMost(total)
            }
        } else {
            while (typedCount < total) {
                delay(16)
                typedCount = (typedCount + 2).coerceAtMost(total)
            }
        }
    }
    val visibleQuote = remember(quote, typedCount) { quote.take(typedCount) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp, bottom = 8.dp)
    ) {
        Text(
            text = dateText,
            color = contrastColors().secondary,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = AppFontFamily,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClickLabel = "Open calendar",
                    onClick = { openCalendarApp(context) }
                )
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = timeText,
            color = contrastColors().primary,
            style = MaterialTheme.typography.displayLarge.copy(
                fontFamily = AppFontFamily,
                fontSize = 72.sp,
                lineHeight = 76.sp,
                letterSpacing = (-0.5).sp,
                fontWeight = FontWeight.Thin
            ),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClickLabel = "Open clock",
                    onClick = { openClockApp(context) }
                )
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "$greeting$batteryText",
            color = contrastColors().secondary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal,
            lineHeight = 20.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClickLabel = "New quote",
                    onLongClickLabel = "Share quote",
                    onClick = onQuoteTap,
                    onLongClick = onQuoteShare
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = "Inspirational quote. Activate for a new quote, long-press to share."
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = visibleQuote.ifBlank { "Tap for a thought…" },
                color = contrastColors().secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Light,
                lineHeight = 19.sp,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = block,
                color = contrastColors().tertiary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp),
                maxLines = 1
            )
            if (canGoBack) {
                TextButton(
                    onClick = onQuoteBack,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        "← PREV",
                        color = contrastColors().tertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp)
                    )
                }
            }
        }
        if (visitsToday >= 8) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "$visitsToday visits today — all good?",
                color = contrastColors().tertiary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// Home grid metrics. Row height and vertical spacing are single-sourced because
// HomePager.rowsFor() derives the apps-per-page count from them: if either drifts
// from the LazyVerticalGrid below, pages silently hold a row too many or few.
private const val GRID_ROW_HEIGHT_DP = 68f
private const val GRID_V_SPACING_DP = 16f
private const val GRID_H_SPACING_DP = 12
private const val PAGE_DOTS_STRIP_DP = 20

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeAppIcon(
    app: DisplayApp,
    iconCache: AppIconCache,
    colorfulIcons: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    index: Int = 0,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(app.info.packageName, app.info.updateTime) {
        mutableStateOf<Bitmap?>(null)
    }
    LaunchedEffect(app.info.packageName, app.info.updateTime) {
        if (bitmap == null) {
            bitmap = try {
                iconCache.loadIcon(app.info.packageName, app.info.updateTime)
            } catch (_: Exception) {
                null
            } catch (_: Error) {
                null
            }
        }
    }

    val palette = contrastColors()
    val isLocked = app.isLocked
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // 1. Staggered playful pop-in entrance animation
    val entranceScale = remember { Animatable(0.4f) }
    val entranceAlpha = remember { Animatable(0f) }
    LaunchedEffect(app.info.packageName) {
        delay((index * 35L).coerceAtMost(350L))
        launch {
            entranceAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200)
            )
        }
        entranceScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.6f, // bouncy overshoot
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    // 2. Playful bouncy touch scale & dynamic tilt
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.84f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "pressScale"
    )

    val tiltDegrees = remember(app.info.packageName, index) {
        if (index % 2 == 0) -5f else 5f
    }
    val pressRotation by animateFloatAsState(
        targetValue = if (isPressed) tiltDegrees else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pressRotation"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = GRID_ROW_HEIGHT_DP.dp)
            .graphicsLayer {
                scaleX = entranceScale.value * pressScale
                scaleY = entranceScale.value * pressScale
                rotationZ = pressRotation
                alpha = entranceAlpha.value
            }
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onTap,
                onLongClick = onLongPress,
                onLongClickLabel = "More options"
            )
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append(app.displayName)
                    if (isLocked) append(", locked")
                }
                role = Role.Button
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    if (isPressed) androidx.compose.ui.graphics.Color(0x22FFFFFF)
                    else androidx.compose.ui.graphics.Color.Transparent
                ),
            contentAlignment = Alignment.Center
        ) {
            val b = bitmap
            if (b != null) {
                val imageBitmap = remember(b) {
                    try {
                        b.asImageBitmap()
                    } catch (_: Exception) {
                        null
                    } catch (_: Error) {
                        null
                    }
                }
                if (imageBitmap != null) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        colorFilter = if (colorfulIcons) null else MonoFilter
                    )
                } else {
                    PlaceholderIcon(app.displayName, palette.primary)
                }
            } else {
                PlaceholderIcon(app.displayName, palette.primary)
            }

            if (isLocked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(2.dp)
                        .size(16.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(androidx.compose.ui.graphics.Color(0xE6000000)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = palette.primary,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaceholderIcon(name: String, tint: androidx.compose.ui.graphics.Color) {
    val playfulColors = remember {
        listOf(
            androidx.compose.ui.graphics.Color(0xFF1E293B), // slate
            androidx.compose.ui.graphics.Color(0xFF311042), // deep violet
            androidx.compose.ui.graphics.Color(0xFF133E2B), // emerald
            androidx.compose.ui.graphics.Color(0xFF4A1525), // ruby wine
            androidx.compose.ui.graphics.Color(0xFF43200A), // warm amber
            androidx.compose.ui.graphics.Color(0xFF0F3942), // deep teal
            androidx.compose.ui.graphics.Color(0xFF1E2652), // indigo
            androidx.compose.ui.graphics.Color(0xFF3A1C3C)  // magenta night
        )
    }
    val bgColor = remember(name) {
        val hash = kotlin.math.abs(name.hashCode())
        playfulColors[hash % playfulColors.size]
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.firstOrNull()?.uppercase() ?: "",
            color = tint,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * The home app grid, paged horizontally.
 *
 * Pages are derived from the flat favourites list, so nothing new is persisted
 * and an app stays on its page until it is reordered or removed. A page is sized
 * to exactly what the measured grid height can show, which means the grid never
 * needs to scroll vertically — leaving swipe-up for app search free.
 */
@Composable
private fun PagedAppGrid(
    favorites: List<DisplayApp>,
    iconCache: AppIconCache,
    colorfulIcons: Boolean,
    hapticsOn: Boolean,
    onTap: (DisplayApp) -> Unit,
    onLongPress: (DisplayApp) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val density = LocalDensity.current
    // Measured, not BoxWithConstraints: the dot strip below needs the row count
    // in the *outer* Column scope, and onSizeChanged fires before the first draw,
    // so the pager never paints a page count derived from a 0dp height.
    var gridHeightDp by remember { mutableStateOf(0f) }
    val rows = HomePager.rowsFor(gridHeightDp, GRID_ROW_HEIGHT_DP, GRID_V_SPACING_DP)
    val perPage = HomePager.perPage(rows)
    val pageCount = HomePager.pageCount(favorites.size, perPage)
    val pagerState = rememberPagerState(initialPage = 0) { pageCount }

    // One tick per settled page (not per frame): emit only when the fling stops.
    var lastSettledPage by remember { mutableStateOf(0) }
    LaunchedEffect(pagerState) {
        snapshotFlow { if (pagerState.isScrollInProgress) -1 else pagerState.currentPage }
            .collect { page ->
                if (page >= 0 && page != lastSettledPage) {
                    lastSettledPage = page
                    Haptics.tick(view, hapticsOn)
                }
            }
    }

    Column(modifier = modifier) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .onSizeChanged { gridHeightDp = with(density) { it.height.toDp() }.value },
            pageSpacing = 8.dp
        ) { page ->
            LazyVerticalGrid(
                columns = GridCells.Fixed(HomePager.COLUMNS),
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(GRID_V_SPACING_DP.dp),
                horizontalArrangement = Arrangement.spacedBy(GRID_H_SPACING_DP.dp)
            ) {
                itemsIndexed(
                    HomePager.page(favorites, page, perPage),
                    key = { _, app -> app.info.packageName }
                ) { index, app ->
                    HomeAppIcon(
                        app = app,
                        iconCache = iconCache,
                        colorfulIcons = colorfulIcons,
                        index = index,
                        onTap = { onTap(app) },
                        onLongPress = { onLongPress(app) }
                    )
                }
            }
        }
        HomePageDots(
            pageCount = pageCount,
            currentPage = pagerState.currentPage,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

/**
 * Page indicator. The strip keeps its height even with a single page: letting it
 * collapse would shrink the grid by its own height, which can drop a row and
 * shove four apps onto the next page.
 */
@Composable
private fun HomePageDots(
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier
) {
    val active = contrastColors().primary
    val idle = contrastColors().tertiary.copy(alpha = 0.35f)
    Row(
        modifier = modifier.height(PAGE_DOTS_STRIP_DP.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (pageCount <= 1) return@Row
        repeat(pageCount) { index ->
            val width by animateDpAsState(
                targetValue = if (index == currentPage) 14.dp else 5.dp,
                label = "pageDotWidth"
            )
            Box(
                modifier = Modifier
                    .height(5.dp)
                    .width(width)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (index == currentPage) active else idle)
            )
        }
    }
}

@Composable
fun HomeScreen(
    viewModel: LauncherViewModel,
    torchOn: Boolean,
    onTorchChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val favorites by viewModel.favorites.collectAsState()
    val hiddenSet by viewModel.hiddenSet.collectAsState()
    val lockedSet by viewModel.lockedSet.collectAsState()
    val favoriteSet by viewModel.favoriteSet.collectAsState()
    val nameMap by viewModel.customNameMap.collectAsState()
    val pinHash by viewModel.pinHash.collectAsState()
    val showIcons by viewModel.showIcons.collectAsState()
    val colorfulIcons by viewModel.colourfulIcons.collectAsState()
    val quote by viewModel.quote.collectAsState()
    val canGoBack by viewModel.canGoBack.collectAsState()
    val opensToday by viewModel.opensToday.collectAsState()
    val modes by viewModel.modes.collectAsState()
    val suggested by viewModel.suggestedApps.collectAsState()
    val widgetId by viewModel.widgetId.collectAsState()
    val workHideSet by viewModel.workHide.collectAsState()
    val clock24h by viewModel.clock24h.collectAsState()
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val hapticsOn by viewModel.hapticsEnabled.collectAsState()
    val soundsOn by viewModel.soundsEnabled.collectAsState()

    var actionsTarget by remember { mutableStateOf<DisplayApp?>(null) }
    val authentication = rememberPinAuthentication(viewModel)

    fun launchApp(app: DisplayApp) {
        Haptics.tap(view, hapticsOn)
        UiSounds.pop(context, soundsOn)
        if (app.isLocked || app.info.packageName in viewModel.lockedSet.value) {
            authentication.request("Enter PIN for ${app.displayName}") {
                viewModel.launch(app.info.packageName)
            }
        } else viewModel.launch(app.info.packageName)
    }
    var renameTarget by remember { mutableStateOf<DisplayApp?>(null) }
    var showSetPin by remember(pinHash) { mutableStateOf(false) }

    fun toggleTorch() {
        if (torchOn) {
            setTorchMode(context, false)
            onTorchChange(false)
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                onTorchChange(setTorchMode(context, true))
            } else {
                // Relay: the Activity Result API's random codes crash FragmentActivity.
                try {
                    (context.findFragmentActivity() as? com.minimalist.launcher.MainActivity)
                        ?.requestAppPermission(android.Manifest.permission.CAMERA) { ok ->
                            if (ok) {
                                onTorchChange(setTorchMode(context, true))
                                Haptics.longPress(view, hapticsOn)
                            }
                        }
                } catch (_: Exception) {
                } catch (_: Error) {
                }
            }
        }
        Haptics.longPress(view, hapticsOn)
    }

    val density = LocalDensity.current
    val slopPx = remember(density) { with(density) { 48.dp.toPx() } }
    var homeWidthPx by remember { mutableStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .displayCutoutPadding()
            .onSizeChanged { homeWidthPx = it.width.toFloat() }
            // P0: single gesture block — drag + double-tap coexist
            .pointerInput(torchOn) {
                detectTapGestures(
                    onDoubleTap = { toggleTorch() }
                )
            }
            .pointerInput(slopPx, homeWidthPx, hapticsOn) {
                var dragTotal = 0f
                var dragStartX = -1f
                var fired = false
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        dragTotal = 0f
                        dragStartX = offset.x
                        fired = false
                    },
                    onVerticalDrag = { _, dragAmount ->
                        dragTotal += dragAmount
                        if (fired) return@detectVerticalDragGestures
                        if (dragTotal < -slopPx) {
                            dragTotal = 0f
                            fired = true
                            viewModel.openScreen(LauncherScreen.DRAWER)
                        } else if (dragTotal > slopPx) {
                            dragTotal = 0f
                            fired = true
                            // Split shade: left half = notifications, right half = quick settings.
                            // Falls back to notifications until first layout reports a width.
                            Haptics.tick(view, hapticsOn)
                            val half = homeWidthPx / 2f
                            if (homeWidthPx <= 0f || dragStartX < half) {
                                expandNotificationShade(context)
                            } else {
                                expandQuickSettings(context)
                            }
                        }
                    }
                )
            }
            .padding(horizontal = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ClockHeader(
                quote = quote,
                onQuoteTap = viewModel::shuffleQuote,
                onQuoteShare = { scope.launch { shareQuoteImage(context, quote) } },
                onQuoteBack = viewModel::prevQuote,
                canGoBack = canGoBack,
                timeBlock = if (modes.bedtimeActive) "NIGHT QUIET" else "",
                visitsToday = opensToday,
                clock24h = clock24h
            )

            if (widgetId >= 0) {
                androidx.compose.runtime.key(widgetId) {
                    WidgetSlot(viewModel = viewModel, widgetId = widgetId)
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (suggested.isNotEmpty()) {
                Text(
                    "SUGGESTED",
                    color = contrastColors().tertiary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    suggested.take(4).forEachIndexed { idx, app ->
                        HomeAppIcon(
                            app = app,
                            iconCache = viewModel.iconCache,
                            colorfulIcons = colorfulIcons,
                            index = idx,
                            onTap = { launchApp(app) },
                            onLongPress = {
                                Haptics.longPress(view, hapticsOn)
                                actionsTarget = app
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Search entry: tap to raise the keyboard and start writing letters.
            // The drawer auto-focuses its field on entry, and both screens share
            // the same query state, so results appear as soon as you type.
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(androidx.compose.ui.graphics.Color(0xFF0A0A0A))
                    .clickable {
                        Haptics.tap(view, hapticsOn)
                        UiSounds.pop(context, soundsOn)
                        viewModel.openScreen(LauncherScreen.DRAWER)
                    }
                    .padding(horizontal = 14.dp, vertical = 13.dp)
                    .semantics { contentDescription = "Search apps by typing" },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = contrastColors().tertiary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Search apps…",
                    color = contrastColors().tertiary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Light
                )
            }

            if (favorites.isEmpty()) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = "A calmer home screen.",
                    color = contrastColors().primary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Light,
                    lineHeight = 24.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Pin the few apps that matter.\nEverything else lives one swipe away.",
                    color = contrastColors().secondary,
                    fontSize = 14.sp,
                    lineHeight = 22.sp
                )
                Spacer(modifier = Modifier.height(24.dp))
                OutlinedButton(
                    onClick = { viewModel.openScreen(LauncherScreen.DRAWER) },
                    border = BorderStroke(1.dp, Hairline),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        "CHOOSE FAVORITES",
                        color = contrastColors().primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = contrastColors().primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
            } else {
                Spacer(modifier = Modifier.height(16.dp))
                PagedAppGrid(
                    favorites = favorites,
                    iconCache = viewModel.iconCache,
                    colorfulIcons = colorfulIcons,
                    hapticsOn = hapticsOn,
                    onTap = { app -> launchApp(app) },
                    onLongPress = { app ->
                        Haptics.longPress(view, hapticsOn)
                        actionsTarget = app
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = Hairline, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp, top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { viewModel.openScreen(LauncherScreen.DRAWER) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "Show all apps"
                        }
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = contrastColors().primary)
                    Spacer(modifier = Modifier.padding(4.dp))
                    Text(
                        "ALL APPS",
                        color = contrastColors().primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp)
                    )
                }
                TextButton(
                    onClick = { viewModel.openScreen(LauncherScreen.FOCUS) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        "FOCUS",
                        color = contrastColors().secondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp)
                    )
                }
                IconButton(
                    onClick = { viewModel.openScreen(LauncherScreen.SETTINGS) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = contrastColors().secondary)
                }
            }
        }
    }

    actionsTarget?.let { app ->
        val favIndex = favorites.indexOfFirst { it.info.packageName == app.info.packageName }
        // Shortcuts need a LauncherApps IPC: load in an effect on IO so opening
        // the dialog never janks (or ANRs on slow devices).
        val dialogShortcuts by produceState(
            initialValue = emptyList<com.minimalist.launcher.data.LauncherRepository.AppShortcut>(),
            key1 = app.info.packageName
        ) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    viewModel.getAppShortcuts(app.info.packageName)
                } catch (_: Exception) {
                    emptyList()
                } catch (_: Error) {
                    emptyList()
                }
            }
        }
        AppActionsDialog(
            app = app,
            onDismiss = { actionsTarget = null },
            onFavorite = {
                viewModel.toggleFavorite(app.info.packageName, favoriteSet)
                actionsTarget = null
            },
            onHide = {
                viewModel.toggleHidden(app.info.packageName, hiddenSet)
                actionsTarget = null
            },
            onLock = {
                if (viewModel.pinHash.value.isNullOrEmpty()) {
                    showSetPin = true
                } else {
                    actionsTarget = null
                    authentication.request("Enter PIN to change lock for ${app.displayName}") {
                        viewModel.toggleLocked(app.info.packageName, viewModel.lockedSet.value)
                    }
                }
            },
            onRename = {
                renameTarget = app
                actionsTarget = null
            },
            onAppInfo = {
                openAppInfo(context, app.info.packageName)
                actionsTarget = null
            },
            onUninstall = {
                uninstallApp(context, app.info.packageName)
                actionsTarget = null
            },
            onWorkHide = {
                viewModel.toggleWorkHide(app.info.packageName, workHideSet)
                actionsTarget = null
            },
            workHideLabel = if (workHideSet.contains(app.info.packageName)) "Show during work" else "Hide during work",
            onMoveUp = if (favIndex > 0) {
                { viewModel.moveFavorite(app.info.packageName, -1); actionsTarget = null }
            } else null,
            onMoveDown = if (favIndex in 0 until favorites.lastIndex) {
                { viewModel.moveFavorite(app.info.packageName, 1); actionsTarget = null }
            } else null,
            shortcuts = dialogShortcuts,
            hapticsOn = hapticsOn,
            onShortcutClick = { shortcut ->
                actionsTarget = null
                if (app.isLocked || app.info.packageName in viewModel.lockedSet.value) {
                    authentication.request("Enter PIN for ${app.displayName}") {
                        viewModel.launchShortcut(shortcut.packageName, shortcut.id)
                    }
                } else {
                    viewModel.launchShortcut(shortcut.packageName, shortcut.id)
                }
            }
        )
    }

    renameTarget?.let { app ->
        RenameDialog(
            initial = app.displayName,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                viewModel.rename(app.info.packageName, name, nameMap)
                renameTarget = null
            }
        )
    }

    if (showSetPin) {
        SetPinDialog(
            onDismiss = { showSetPin = false },
            onConfirm = { pin ->
                if (viewModel.pinHash.value.isNullOrEmpty()) viewModel.setPin(pin)
                showSetPin = false
            }
        )
    }
}

@Composable
fun WidgetSlot(viewModel: LauncherViewModel, widgetId: Int) {
    val context = LocalContext.current
    // Rule 2: getAppWidgetInfo is a binder call — produceState, off the main thread.
    var info by remember(widgetId) { mutableStateOf<android.appwidget.AppWidgetProviderInfo?>(null) }
    androidx.compose.runtime.produceState<android.appwidget.AppWidgetProviderInfo?>(initialValue = null, key1 = widgetId) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                (context.getSystemService(Context.APPWIDGET_SERVICE) as? AppWidgetManager)
                    ?.getAppWidgetInfo(widgetId)
            } catch (_: Exception) {
                null
            } catch (_: Error) {
                null
            }
        }
    }
    val widgetInfo = info ?: return
    AndroidView(
        factory = {
            try {
                (try {
                    viewModel.widgetHost.createView(context, widgetId, widgetInfo)
                } catch (_: Exception) {
                    null
                } catch (_: Error) {
                    null
                } ?: android.view.View(context)).apply {
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                }
            } catch (_: Exception) {
                android.view.View(context)
            } catch (_: Error) {
                android.view.View(context)
            }
        },
        update = { v ->
            try {
                v.requestLayout()
            } catch (_: Exception) {} catch (_: Error) {}
        },
        onRelease = { v ->
            try {
                (v.parent as? android.view.ViewGroup)?.removeView(v)
            } catch (_: Exception) {}
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp, max = 220.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(androidx.compose.ui.graphics.Color(0xFF0A0A0A))
    )
}
