package com.tuneflow.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuneflow.core.design.InitialFocusEffect
import com.tuneflow.core.design.TuneFlowActionSurface
import com.tuneflow.core.design.TuneFlowShapes
import com.tuneflow.core.network.HomeSectionId
import com.tuneflow.core.network.MotionPreference
import com.tuneflow.core.network.ScreenScaleOption

@Composable
internal fun SettingsScreen(
    username: String,
    serverUrl: String,
    streamModeLabel: String,
    onCycleStreamMode: () -> Unit,
    crossfadeLabel: String,
    onCycleCrossfade: () -> Unit,
    preferredVideoServiceUrl: String,
    onPreferredVideoServiceUrlChanged: (String) -> Unit,
    buildInfo: AppBuildInfo,
    updateCheckState: AppUpdateCheckUiState,
    appUpdateState: AppUpdateUiState,
    updatesEnabled: Boolean,
    onCheckForUpdates: () -> Unit,
    currentThemeId: String,
    onPreviewTheme: (String) -> Unit,
    onSaveTheme: (String) -> Unit,
    onCancelThemePreview: () -> Unit,
    screenScale: ScreenScaleOption,
    onScreenScaleSelected: (ScreenScaleOption) -> Unit,
    motionPreference: MotionPreference,
    onMotionPreferenceSelected: (MotionPreference) -> Unit,
    homeSectionOrder: List<HomeSectionId>,
    onSaveHomeSectionOrder: (List<HomeSectionId>) -> Unit,
    onLogout: () -> Unit,
) {
    val signOutFocusRequester = remember { FocusRequester() }
    val appearanceFocusRequester = remember { FocusRequester() }
    val videoServiceFocusRequester = remember { FocusRequester() }
    val aboutFocusRequester = remember { FocusRequester() }

    var showAppearanceDialog by rememberSaveable { mutableStateOf(false) }
    var showVideoServiceDialog by rememberSaveable { mutableStateOf(false) }
    var showAboutDialog by rememberSaveable { mutableStateOf(false) }
    var showLogoutConfirmation by rememberSaveable { mutableStateOf(false) }

    var restoreAppearanceFocus by remember { mutableStateOf(false) }
    var restoreVideoServiceFocus by remember { mutableStateOf(false) }
    var restoreAboutFocus by remember { mutableStateOf(false) }
    var restoreSignOutFocus by remember { mutableStateOf(false) }

    InitialFocusEffect(focusRequester = appearanceFocusRequester, targetAvailable = true)

    RestoreFocusAfterClose(restoreAppearanceFocus, appearanceFocusRequester) { restoreAppearanceFocus = false }
    RestoreFocusAfterClose(restoreVideoServiceFocus, videoServiceFocusRequester) { restoreVideoServiceFocus = false }
    RestoreFocusAfterClose(restoreAboutFocus, aboutFocusRequester) { restoreAboutFocus = false }
    RestoreFocusAfterClose(restoreSignOutFocus, signOutFocusRequester) { restoreSignOutFocus = false }

    LaunchedEffect(appUpdateState) {
        if (appUpdateState is AppUpdateUiState.Available) {
            if (showAppearanceDialog) onCancelThemePreview()
            showAppearanceDialog = false
            showVideoServiceDialog = false
            showAboutDialog = false
            showLogoutConfirmation = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "settings-title") {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        item(key = "account-heading") { SettingsSectionHeading("Account") }
        item(key = "account-username") {
            SettingsValueRow(label = "Signed in as", value = username.ifBlank { "Unknown" })
        }
        item(key = "account-server") {
            SettingsValueRow(label = "Server", value = safeServerHost(serverUrl).ifBlank { "Unknown" })
        }
        item(key = "account-sign-out") {
            SettingsActionRow(
                title = "Sign out",
                summary = "Stop playback and return to the sign-in screen.",
                onClick = { showLogoutConfirmation = true },
                modifier = Modifier.focusRequester(signOutFocusRequester),
            )
        }

        item(key = "playback-heading") { SettingsSectionHeading("Playback") }
        item(key = "playback-stream-mode") {
            SettingsActionRow(
                title = "Stream format",
                summary = streamModeLabel,
                onClick = onCycleStreamMode,
            )
        }
        item(key = "playback-crossfade") {
            SettingsActionRow(
                title = "Crossfade",
                summary = crossfadeLabel,
                onClick = onCycleCrossfade,
            )
        }

        item(key = "appearance-heading") { SettingsSectionHeading("Appearance & layout") }
        item(key = "appearance-row") {
            SettingsActionRow(
                title = "Appearance",
                summary = "Themes, screen scale, motion, Home order",
                onClick = { showAppearanceDialog = true },
                modifier = Modifier.focusRequester(appearanceFocusRequester),
            )
        }

        item(key = "video-service-heading") { SettingsSectionHeading("Video service") }
        item(key = "video-service-row") {
            SettingsActionRow(
                title = "Preferred video service",
                summary = if (preferredVideoServiceUrl.isBlank()) "Off" else preferredVideoServiceUrl,
                onClick = { showVideoServiceDialog = true },
                modifier = Modifier.focusRequester(videoServiceFocusRequester),
            )
        }

        item(key = "updates-heading") { SettingsSectionHeading("Updates") }
        item(key = "updates-channel") {
            SettingsValueRow(label = "Channel", value = buildInfo.channel)
        }
        item(key = "updates-version") {
            SettingsValueRow(label = "Version", value = "${buildInfo.versionName} (${buildInfo.versionCode})")
        }
        item(key = "updates-check") {
            SettingsActionRow(
                title = "Check for updates",
                summary = aboutUpdateStatus(updateCheckState, updatesEnabled),
                onClick = {
                    if (updateCheckState != AppUpdateCheckUiState.Checking) {
                        onCheckForUpdates()
                    }
                },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        item(key = "about-heading") { SettingsSectionHeading("About") }
        item(key = "about-row") {
            SettingsActionRow(
                title = "About TuneFlow",
                summary = "Package, version code, release notes",
                onClick = { showAboutDialog = true },
                modifier = Modifier.focusRequester(aboutFocusRequester),
            )
        }
    }

    if (showAppearanceDialog) {
        AppSettingsDialog(
            currentThemeId = currentThemeId,
            onPreviewTheme = onPreviewTheme,
            onSaveTheme = { themeId ->
                onSaveTheme(themeId)
                showAppearanceDialog = false
                restoreAppearanceFocus = true
            },
            onCancelTheme = {
                onCancelThemePreview()
                showAppearanceDialog = false
                restoreAppearanceFocus = true
            },
            currentScreenScale = screenScale,
            onScreenScaleSelected = onScreenScaleSelected,
            currentMotionPreference = motionPreference,
            onMotionPreferenceSelected = onMotionPreferenceSelected,
            currentHomeSectionOrder = homeSectionOrder,
            onSaveHomeSectionOrder = onSaveHomeSectionOrder,
        )
    }

    if (showVideoServiceDialog) {
        PreferredVideoServiceDialog(
            currentUrl = preferredVideoServiceUrl,
            onSave = onPreferredVideoServiceUrlChanged,
            onDismiss = {
                showVideoServiceDialog = false
                restoreVideoServiceFocus = true
            },
        )
    }

    if (showAboutDialog) {
        AppAboutDialog(
            buildInfo = buildInfo,
            updateCheckState = updateCheckState,
            onDismiss = {
                showAboutDialog = false
                restoreAboutFocus = true
            },
        )
    }

    if (showLogoutConfirmation) {
        LogoutConfirmationDialog(
            username = username,
            onCancel = {
                showLogoutConfirmation = false
                restoreSignOutFocus = true
            },
            onConfirm = onLogout,
        )
    }
}

@Composable
private fun RestoreFocusAfterClose(
    restore: Boolean,
    focusRequester: FocusRequester,
    onConsumed: () -> Unit,
) {
    LaunchedEffect(restore) {
        if (!restore) return@LaunchedEffect
        withFrameNanos { }
        runCatching { focusRequester.requestFocus() }
        onConsumed()
    }
}

@Composable
private fun SettingsSectionHeading(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun SettingsValueRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.width(SETTINGS_CONTROL_WIDTH),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(150.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    summary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TuneFlowActionSurface(
        onClick = onClick,
        enabled = enabled,
        shape = TuneFlowShapes.row,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        modifier =
            modifier
                .width(SETTINGS_CONTROL_WIDTH)
                .semantics {
                    role = Role.Button
                    contentDescription = "$title. $summary."
                },
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LogoutConfirmationDialog(
    username: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cancelFocusRequester = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier =
                    Modifier
                        .width(640.dp)
                        .clip(TuneFlowShapes.panel)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Log Out of TuneFlow?",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text =
                        if (username.isBlank()) {
                            "Are you sure you want to log out? Playback will stop and you will return to the sign-in screen."
                        } else {
                            "Are you sure you want to log out of $username? Playback will stop and you will return to the sign-in screen."
                        },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = TuneFlowShapes.row,
                        modifier = Modifier.focusRequester(cancelFocusRequester),
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = onConfirm,
                        shape = TuneFlowShapes.row,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                    ) {
                        Text("Log Out")
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        cancelFocusRequester.requestFocus()
    }
}

internal fun safeServerHost(serverUrl: String?): String {
    val trimmed = serverUrl?.trim()?.takeIf(String::isNotEmpty) ?: return ""
    val withScheme = if ("://" in trimmed) trimmed else "http://$trimmed"
    val afterScheme = withScheme.substringAfter("://", withScheme)
    val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    return authority.substringAfterLast('@').trim().takeIf(String::isNotBlank).orEmpty()
}

private val SETTINGS_CONTROL_WIDTH = 560.dp
