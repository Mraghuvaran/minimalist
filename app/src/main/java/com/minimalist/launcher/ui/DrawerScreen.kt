package com.minimalist.launcher.ui

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DrawerScreen(viewModel: LauncherViewModel) {
    val context = LocalContext.current
    val apps by viewModel.displayApps.collectAsState()
    val query by viewModel.query.collectAsState()
    val hiddenSet by viewModel.hiddenSet.collectAsState()
    val lockedSet by viewModel.lockedSet.collectAsState()
    val favoriteSet by viewModel.favoriteSet.collectAsState()
    val nameMap by viewModel.customNameMap.collectAsState()
    val pinHash by viewModel.pinHash.collectAsState()
    val showIcons by viewModel.showIcons.collectAsState()
    val colorfulIcons by viewModel.colourfulIcons.collectAsState()
    val showHidden by viewModel.showHidden.collectAsState()
    val modes by viewModel.modes.collectAsState()
    val workHideSet by viewModel.workHide.collectAsState()
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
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

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val searching = query.isNotBlank()

    fun startVoiceSearch() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Say an app name")
            }
            // Relay: the Activity Result API's random codes crash FragmentActivity.
            val activity = context.findFragmentActivity() as? com.minimalist.launcher.MainActivity
            if (activity != null) {
                activity.launchForResult(intent) { _, data ->
                    val spoken = data
                        ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                        ?.firstOrNull()
                    if (!spoken.isNullOrBlank()) {
                        viewModel.onQueryChange(spoken)
                    }
                }
            } else {
                context.startActivity(intent)
            }
        } catch (_: Exception) {
        } catch (_: Error) {
        }
    }

    LaunchedEffect(Unit) {
        delay(150)
        try {
            focusRequester.requestFocus()
        } catch (_: Exception) {
        }
    }

    // P1: only jump to top when entering/exiting search, not on every keystroke
    var wasSearching by remember { mutableStateOf(false) }
    LaunchedEffect(searching) {
        if (searching != wasSearching) {
            wasSearching = searching
            try { listState.scrollToItem(0) } catch (_: Exception) {}
        }
    }

    val sections = if (query.isBlank()) {
        remember(apps) {
            val grouped = apps.groupBy { sectionLetter(it.displayName) }.toSortedMap()
            val indexByLetter = mutableMapOf<Char, Int>()
            var flatIndex = 0
            for ((letter, items) in grouped) {
                indexByLetter[letter] = flatIndex
                flatIndex += 1 + items.size
            }
            grouped to indexByLetter
        }
    } else {
        remember { sortedMapOf<Char, List<DisplayApp>>() to emptyMap<Char, Int>() }
    }
    val (grouped, indexByLetter) = sections
    val letters = remember(indexByLetter) { indexByLetter.keys.toList() }

    val activeLetter by remember(indexByLetter, listState) {
        derivedStateOf {
            val firstVisible = listState.firstVisibleItemIndex
            var current: Char? = null
            for ((letter, index) in indexByLetter) {
                if (index <= firstVisible) current = letter else break
            }
            current
        }
    }

    val density = LocalDensity.current
    val slopPx = remember(density) { with(density) { 48.dp.toPx() } }
    var drawerDragTotal by remember { mutableStateOf(0f) }
    var railScrubAccum by remember { mutableStateOf(0f) }
    val railStepPx = remember(density) { with(density) { 32.dp.toPx() } }
    // Letter under the finger / last tapped — drives the big scrub bubble.
    var scrubLetter by remember { mutableStateOf<Char?>(null) }
    LaunchedEffect(scrubLetter) {
        if (scrubLetter != null) {
            delay(900)
            scrubLetter = null
        }
    }

    fun jumpToLetter(letter: Char) {
        indexByLetter[letter]?.let { flatIndex ->
            scope.launch { listState.animateScrollToItem(flatIndex) }
        }
    }

    // Home rail may ask for a letter before this index exists (apps still loading);
    // only consume the request once the jump actually happened.
    val pendingLetter by viewModel.pendingLetter.collectAsState()
    LaunchedEffect(pendingLetter, indexByLetter) {
        val letter = pendingLetter ?: return@LaunchedEffect
        if (indexByLetter.isEmpty()) return@LaunchedEffect
        jumpToLetter(letter)
        scrubLetter = letter
        Haptics.tick(view, hapticsOn)
        viewModel.consumeLetterJump()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
            .pointerInput(slopPx) {
                detectVerticalDragGestures(
                    onDragStart = { drawerDragTotal = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        drawerDragTotal += dragAmount
                        if (drawerDragTotal > slopPx) {
                            drawerDragTotal = 0f
                            viewModel.openScreen(LauncherScreen.HOME)
                        }
                    }
                )
            }
            .padding(horizontal = 24.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (searching) {
                val trimmed = query.trim()
                if (apps.isEmpty()) "NO RESULTS FOR “$trimmed”" else "${apps.size} RESULTS FOR “$trimmed”"
            } else {
                "${apps.size} APPS"
            },
            color = contrastColors().secondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (query.isBlank() && modes.bedtimeActive) {
            Text(
                "BEDTIME — ESSENTIALS ONLY",
                color = contrastColors().tertiary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else if (query.isBlank() && modes.workActive) {
            Text(
                "WORK HOURS — DISTRACTIONS HIDDEN",
                color = contrastColors().tertiary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = if (searching) 0.dp else 40.dp)
            ) {
                if (searching) {
                    items(apps, key = { it.info.packageName }) { app ->
                        IconAppRow(
                            app = app,
                            showIcons = showIcons,
                            colorfulIcons = colorfulIcons,
                            hapticsEnabled = hapticsOn,
                            iconCache = viewModel.iconCache,
                            highlight = app.highlight,
                            onTap = {
                                launchApp(app)
                            },
                            onLongPress = { Haptics.longPress(view, hapticsOn); actionsTarget = app },
                            onSwipeFavorite = {
                                // Pinned from a search → land on Home so the icon
                                // is where it now lives (browse the A-Z list and it
                                // just toggles in place).
                                if (searching) {
                                    viewModel.pinAndGoHome(app.info.packageName, favoriteSet)
                                } else {
                                    viewModel.toggleFavorite(app.info.packageName, favoriteSet)
                                }
                            },
                            onSwipeInfo = { openAppInfo(context, app.info.packageName) }
                        )
                    }
                } else {
                    for ((letter, letterApps) in grouped) {
                        stickyHeader(key = "header_$letter") {
                            Text(
                                text = letter.toString(),
                                color = contrastColors().secondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(AmoledBlack)
                                    .padding(vertical = 8.dp)
                            )
                        }
                        items(letterApps, key = { it.info.packageName }) { app ->
                            IconAppRow(
                                app = app,
                                showIcons = showIcons,
                                colorfulIcons = colorfulIcons,
                                hapticsEnabled = hapticsOn,
                                iconCache = viewModel.iconCache,
                                onTap = {
                                    launchApp(app)
                                },
                                onLongPress = { Haptics.longPress(view, hapticsOn); actionsTarget = app },
                                onSwipeFavorite = {
                                    viewModel.toggleFavorite(app.info.packageName, favoriteSet)
                                },
                                onSwipeInfo = { openAppInfo(context, app.info.packageName) }
                            )
                        }
                    }
                }
                if (apps.isEmpty()) {
                    item {
                        Column(modifier = Modifier.padding(vertical = 24.dp)) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null,
                                tint = contrastColors().tertiary,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                // With a blank query the list is empty because
                                // everything is hidden/filtered — not a bad search.
                                text = if (searching) "Nothing matches \"${query.trim()}\""
                                else "No apps to show right now",
                                color = contrastColors().secondary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Light,
                                lineHeight = 22.sp
                            )
                            if (!showHidden && hiddenSet.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Hidden apps aren't searched — reveal them in Settings.",
                                    color = contrastColors().tertiary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Light,
                                    lineHeight = 19.sp
                                )
                            }
                            if (searching) {
                                Spacer(modifier = Modifier.height(8.dp))
                                TextButton(
                                    onClick = { viewModel.onQueryChange("") },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(
                                        "CLEAR SEARCH",
                                        color = contrastColors().primary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (query.isBlank() && letters.size > 3) {
                // Height-aware scrub rail: each letter takes an equal slice of the
                // available height so the whole alphabet stays reachable — fixed
                // 40dp rows overflowed the screen once 15+ letters were present.
                var railHeightPx by remember { mutableStateOf(0f) }
                val stepPx = if (letters.isNotEmpty() && railHeightPx > 0f) {
                    railHeightPx / letters.size
                } else railStepPx
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(vertical = 12.dp)
                        .onSizeChanged { railHeightPx = it.height.toFloat() }
                        .pointerInput(indexByLetter, stepPx) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    railScrubAccum = 0f
                                    if (scrubLetter == null) {
                                        scrubLetter = activeLetter ?: letters.firstOrNull()
                                    }
                                },
                                onVerticalDrag = { _, dragAmount ->
                                    railScrubAccum += dragAmount
                                    val steps = (railScrubAccum / stepPx).toInt()
                                    if (steps != 0 && letters.isNotEmpty()) {
                                        railScrubAccum -= steps * stepPx
                                        val current =
                                            letters.indexOf(scrubLetter ?: activeLetter).coerceAtLeast(0)
                                        val next = (current + steps).coerceIn(0, letters.lastIndex)
                                        if (next != current) {
                                            Haptics.tick(view, hapticsOn)
                                            jumpToLetter(letters[next])
                                            scrubLetter = letters[next]
                                        }
                                    }
                                }
                            )
                        },
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    for (letter in letters) {
                        val isActive = letter == activeLetter
                        Text(
                            text = letter.toString(),
                            color = if (isActive) contrastColors().primary else contrastColors().secondary,
                            fontSize = 11.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier
                                .weight(1f)
                                .sizeIn(minWidth = 44.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = LocalIndication.current,
                                    role = Role.Button,
                                    onClickLabel = "Jump to letter $letter",
                                    onClick = {
                                        Haptics.tick(view, hapticsOn)
                                        scrubLetter = letter
                                        jumpToLetter(letter)
                                    }
                                )
                                .semantics {
                                    contentDescription = "Jump to letter $letter"
                                }
                                .padding(4.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Big letter bubble while scrubbing/tapping — makes the jump obvious.
            scrubLetter?.let { letter ->
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(112.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xF00F0F0FL)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = letter.toString(),
                        color = contrastColors().primary,
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Light
                    )
                }
            }
        }

        HorizontalDivider(color = Hairline, thickness = 1.dp)
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 16.dp)
                .focusRequester(focusRequester)
                .semantics { contentDescription = "Search apps" }
                .imePadding(),
            placeholder = {
                Text(
                    "Type to search…",
                    color = contrastColors().tertiary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Light,
                    maxLines = 1
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = contrastColors().secondary,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(
                        onClick = { viewModel.onQueryChange("") },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Clear,
                            contentDescription = "Clear search",
                            tint = contrastColors().primary
                        )
                    }
                } else {
                    TextButton(
                        onClick = { startVoiceSearch() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            "VOICE",
                            color = contrastColors().secondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = AppFontFamily, letterSpacing = 2.sp)
                        )
                    }
                }
            },
            textStyle = MaterialTheme.typography.titleLarge.copy(
                fontFamily = AppFontFamily,
                color = contrastColors().primary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 0.5.sp
            ),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF2A2A2A),
                unfocusedBorderColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                cursorColor = contrastColors().primary
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Search
            ),
            keyboardActions = KeyboardActions(
                onSearch = {
                    apps.firstOrNull()?.let(::launchApp)
                    focusManager.clearFocus()
                }
            )
        )
    }

    actionsTarget?.let { app ->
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
                if (searching) {
                    viewModel.pinAndGoHome(app.info.packageName, favoriteSet)
                } else {
                    viewModel.toggleFavorite(app.info.packageName, favoriteSet)
                }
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
