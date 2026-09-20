package com.minimalist.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@Composable
fun LauncherRoot(viewModel: LauncherViewModel) {
    val screen by viewModel.screen.collectAsState()
    val context = LocalContext.current

    // P0: torch survives navigation (was killed when leaving HomeScreen)
    var torchOn by remember { mutableStateOf(false) }
    DisposableEffect(torchOn) {
        onDispose {
            if (torchOn) {
                setTorchMode(context, false)
            }
        }
    }

    // P0: system back goes to HOME instead of exiting
    BackHandler(enabled = screen != LauncherScreen.HOME) {
        viewModel.openScreen(LauncherScreen.HOME)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        AnimatedContent(
            targetState = screen,
            transitionSpec = {
                val fwd = targetState.ordinal > initialState.ordinal
                (fadeIn(animationSpec = tween(250, easing = FastOutSlowInEasing)) +
                    slideInVertically(animationSpec = tween(300, easing = FastOutSlowInEasing)) {
                        if (fwd) it / 6 else -it / 6
                    }) togetherWith
                    (fadeOut(animationSpec = tween(200)) +
                        slideOutVertically(animationSpec = tween(300, easing = FastOutSlowInEasing)) {
                            if (fwd) -it / 6 else it / 6
                        })
            },
            label = "screen_transition"
        ) { target ->
            when (target) {
                LauncherScreen.HOME -> HomeScreen(
                    viewModel = viewModel,
                    torchOn = torchOn,
                    onTorchChange = { torchOn = it }
                )
                LauncherScreen.DRAWER -> DrawerScreen(viewModel)
                LauncherScreen.SETTINGS -> SettingsScreen(viewModel)
                LauncherScreen.FOCUS -> FocusScreen(viewModel)
            }
        }
    }
}
