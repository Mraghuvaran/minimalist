package com.minimalist.launcher.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AppActionsDialog(
    app: DisplayApp,
    onDismiss: () -> Unit,
    onFavorite: () -> Unit,
    onHide: () -> Unit,
    onLock: () -> Unit,
    onRename: () -> Unit,
    onAppInfo: () -> Unit,
    onUninstall: () -> Unit,
    onWorkHide: () -> Unit,
    workHideLabel: String,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    shortcuts: List<com.minimalist.launcher.data.LauncherRepository.AppShortcut> = emptyList(),
    onShortcutClick: ((com.minimalist.launcher.data.LauncherRepository.AppShortcut) -> Unit)? = null,
    hapticsOn: Boolean = true
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        containerColor = DialogSurface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.border(1.dp, Hairline, RoundedCornerShape(20.dp)),
        title = {
            Text(
                app.displayName,
                color = contrastColors().primary,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (shortcuts.isNotEmpty() && onShortcutClick != null) {
                    for (shortcut in shortcuts) {
                        DialogOption("↗  ${shortcut.label}", hapticsOn) {
                            onShortcutClick(shortcut)
                        }
                    }
                    HorizontalDivider(color = Hairline, modifier = Modifier.padding(vertical = 4.dp))
                }
                if (app.isFavorite) {
                    onMoveUp?.let { DialogOption("Move up", hapticsOn, it) }
                    onMoveDown?.let { DialogOption("Move down", hapticsOn, it) }
                }
                DialogOption(if (app.isFavorite) "Remove from favorites" else "Pin to home", hapticsOn, onFavorite)
                DialogOption(if (app.isHidden) "Unhide app" else "Hide app", hapticsOn, onHide)
                DialogOption(if (app.isLocked) "Remove lock" else "Lock with PIN", hapticsOn, onLock)
                DialogOption(workHideLabel, hapticsOn, onWorkHide)
                DialogOption("Rename", hapticsOn, onRename)
                DialogOption("App info", hapticsOn, onAppInfo)
                DialogOption("Uninstall", hapticsOn, onUninstall)
            }
        }
    )
}

@Composable
fun DialogOption(label: String, hapticsOn: Boolean = true, onClick: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    TextButton(
        onClick = {
            Haptics.tick(view, hapticsOn)
            onClick()
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
    ) {
        Text(
            label,
            color = contrastColors().primary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Light,
            lineHeight = 22.sp,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Start,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** A request is consumed before running its action; cancellation never grants access. */
internal class PinAuthentication {
    var pending by mutableStateOf<PendingPinAction?>(null)
        private set

    fun request(title: String, action: () -> Unit) {
        pending = PendingPinAction(title, action)
    }

    fun cancel() { pending = null }

    fun complete(request: PendingPinAction) {
        if (pending !== request) return
        pending = null
        request.action()
    }
}

internal class PendingPinAction(val title: String, val action: () -> Unit)

@Composable
internal fun rememberPinAuthentication(viewModel: LauncherViewModel): PinAuthentication {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pinView = androidx.compose.ui.platform.LocalView.current
    val biometricEnabled by viewModel.biometricEnabled.collectAsState()
    val hapticsOn by viewModel.hapticsEnabled.collectAsState()
    val soundsOn by viewModel.soundsEnabled.collectAsState()
    val authentication = remember(viewModel) { PinAuthentication() }

    authentication.pending?.let { request ->
        androidx.compose.runtime.key(request) {
            val activity = remember(context) { context.findFragmentActivity() }
            // Rule 2: the biometric/binder query loads in an effect (it used to run
            // inline in composition for every PIN request).
            var hasBiometrics by remember(request, context, biometricEnabled) { mutableStateOf(false) }
            LaunchedEffect(request, context, biometricEnabled) {
                hasBiometrics = biometricEnabled && activity != null &&
                    BiometricAuthHelper.isBiometricAvailable(context)
            }
            var biometricPromptShown by remember(request) { mutableStateOf(false) }

            LaunchedEffect(request, hasBiometrics) {
                if (hasBiometrics && !biometricPromptShown && activity != null) {
                    biometricPromptShown = true
                    BiometricAuthHelper.authenticate(
                        activity = activity,
                        title = request.title,
                        subtitle = "Unlock with fingerprint or face",
                        negativeButtonText = "Use PIN",
                        onSuccess = { authentication.complete(request) },
                        onFallbackToPin = { /* PinPromptDialog displays seamlessly */ }
                    )
                }
            }

            PinPromptDialog(
                title = request.title,
                onDismiss = authentication::cancel,
                onConfirm = { pin ->
                    // Read the current credential, not the one captured when the menu opened.
                    if (viewModel.checkPin(pin, viewModel.pinHash.value)) {
                        Haptics.confirm(pinView, hapticsOn)
                        UiSounds.chime(context, soundsOn)
                        authentication.complete(request)
                        true
                    } else {
                        Haptics.reject(pinView, hapticsOn)
                        UiSounds.thunk(context, soundsOn)
                        false
                    }
                }
            )
        }
    }
    return authentication
}

@Composable
fun PinPromptDialog(
    title: String,
    onDismiss: () -> Unit,
    /** Return true if PIN accepted (dialog closes), false to show error. */
    onConfirm: (String) -> Boolean
) {
    var pin by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogSurface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.border(1.dp, Hairline, RoundedCornerShape(20.dp)),
        title = {
            Text(
                title,
                color = contrastColors().primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Light,
                lineHeight = 22.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        if (it.length <= 8) {
                            pin = it.filter(Char::isDigit)
                            failed = false
                        }
                    },
                    placeholder = { Text("PIN", color = contrastColors().secondary) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        if (pin.length < 4) {
                            failed = true
                        } else if (!onConfirm(pin)) {
                            failed = true
                        }
                    }),
                    singleLine = true,
                    colors = dialogFieldColors()
                )
                if (failed) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Wrong PIN — try again.", color = Color(0xFFFF6B6B), fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (pin.length < 4) {
                    failed = true
                } else if (!onConfirm(pin)) {
                    failed = true
                }
            }) { Text("Unlock", color = contrastColors().primary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = contrastColors().secondary) }
        }
    )
}

@Composable
fun SetPinDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogSurface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.border(1.dp, Hairline, RoundedCornerShape(20.dp)),
        title = {
            Text(
                "Set a 4–8 digit PIN",
                color = contrastColors().primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Light,
                lineHeight = 22.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(8) },
                    placeholder = { Text("New PIN", color = contrastColors().secondary) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    colors = dialogFieldColors()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it.filter(Char::isDigit).take(8) },
                    placeholder = { Text("Confirm PIN", color = contrastColors().secondary) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    colors = dialogFieldColors()
                )
                error?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(it, color = Color(0xFFFF6B6B), fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    pin.length < 4 -> error = "PIN must be at least 4 digits."
                    pin != confirm -> error = "PINs do not match."
                    else -> onConfirm(pin)
                }
            }) { Text("Save", color = contrastColors().primary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = contrastColors().secondary) }
        }
    )
}

@Composable
fun RenameDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogSurface,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.border(1.dp, Hairline, RoundedCornerShape(20.dp)),
        title = {
            Text(
                "Rename app",
                color = contrastColors().primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Light,
                lineHeight = 22.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 30) name = it },
                placeholder = { Text("Custom name", color = contrastColors().secondary) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onConfirm(name) }),
                colors = dialogFieldColors()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }) { Text("Save", color = contrastColors().primary) }
        },
        dismissButton = {
            TextButton(onClick = { onConfirm("") }) { Text("Reset", color = contrastColors().secondary) }
        }
    )
}

@Composable
fun dialogFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Color(0xFF2A2A2A),
    unfocusedBorderColor = Hairline,
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    cursorColor = contrastColors().primary,
    focusedLabelColor = contrastColors().secondary
)
