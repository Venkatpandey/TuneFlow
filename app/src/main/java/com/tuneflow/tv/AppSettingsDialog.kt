@file:Suppress("MatchingDeclarationName")

package com.tuneflow.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tuneflow.core.design.ThemePreviewColors
import com.tuneflow.core.design.TuneFlowActionSurface
import com.tuneflow.core.design.TuneFlowShapes
import com.tuneflow.core.design.TuneFlowThemeDefinition
import com.tuneflow.core.design.TuneFlowThemeId
import com.tuneflow.core.design.TuneFlowThemes
import com.tuneflow.core.network.HomeSectionId
import com.tuneflow.core.network.HomeSectionOrder
import com.tuneflow.core.network.MotionPreference
import com.tuneflow.core.network.ScreenScaleOption

@Composable
internal fun AppSettingsDialog(
    currentThemeId: String,
    onPreviewTheme: (String) -> Unit,
    onSaveTheme: (String) -> Unit,
    onCancelTheme: () -> Unit,
    currentScreenScale: ScreenScaleOption = ScreenScaleOption.Compact,
    onScreenScaleSelected: ((ScreenScaleOption) -> Unit)? = null,
    currentMotionPreference: MotionPreference = MotionPreference.System,
    onMotionPreferenceSelected: ((MotionPreference) -> Unit)? = null,
    currentHomeSectionOrder: List<HomeSectionId> = HomeSectionOrder.defaultOrder,
    onSaveHomeSectionOrder: ((List<HomeSectionId>) -> Unit)? = null,
) {
    val resolvedCurrentThemeId = remember(currentThemeId) { TuneFlowThemeId.fromId(currentThemeId).rawId }
    var selectedThemeId by rememberSaveable { mutableStateOf(resolvedCurrentThemeId) }
    var selectedScale by rememberSaveable { mutableStateOf(currentScreenScale) }
    var selectedMotion by rememberSaveable { mutableStateOf(currentMotionPreference) }
    var activeSectionOrder by remember(currentHomeSectionOrder) {
        mutableStateOf(HomeSectionOrder.normalize(currentHomeSectionOrder))
    }
    var showHomeOrderDialog by rememberSaveable { mutableStateOf(false) }
    val initialFocusRequester = remember { FocusRequester() }
    val initialIndex =
        remember {
            val idx = TuneFlowThemes.all.indexOfFirst { it.id.rawId.equals(resolvedCurrentThemeId, ignoreCase = true) }
            if (idx >= 0) idx else 0
        }
    var hasRequestedInitialFocus by rememberSaveable { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onCancelTheme,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f)),
            contentAlignment = Alignment.Center,
        ) {
            TuneFlowScaledContent(scaleFactor = ScreenScaleOption.Compact.factor) {
                Column(
                    modifier =
                        Modifier
                            .width(760.dp)
                            .clip(TuneFlowShapes.panel)
                            .background(MaterialTheme.colorScheme.surface)
                            .verticalScroll(rememberScrollState())
                            .padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    Text(
                        text = "Themes",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Navigate with cursor up/down to preview. Click a theme to check it, then press Save.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        TuneFlowThemes.all.forEachIndexed { index, theme ->
                            ThemeSelectionCard(
                                theme = theme,
                                isChecked = theme.id.rawId.equals(selectedThemeId, ignoreCase = true),
                                isApplied = theme.id.rawId.equals(resolvedCurrentThemeId, ignoreCase = true),
                                onClick = {
                                    selectedThemeId = theme.id.rawId
                                    onPreviewTheme(theme.id.rawId)
                                },
                                onFocus = {
                                    onPreviewTheme(theme.id.rawId)
                                },
                                modifier =
                                    if (index == initialIndex) {
                                        Modifier.focusRequester(initialFocusRequester)
                                    } else {
                                        Modifier
                                    },
                            )
                        }
                    }

                    if (onScreenScaleSelected != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Display Scale",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            ScreenScaleOption.entries.forEach { option ->
                                ScaleSelectionChip(
                                    option = option,
                                    isSelected = option == selectedScale,
                                    onSelect = {
                                        selectedScale = option
                                        onScreenScaleSelected(option)
                                    },
                                    onFocus = {
                                        onPreviewTheme(selectedThemeId)
                                    },
                                )
                            }
                        }
                    }

                    if (onMotionPreferenceSelected != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Motion",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            MotionPreference.entries.forEach { option ->
                                MotionSelectionChip(
                                    option = option,
                                    isSelected = option == selectedMotion,
                                    onSelect = {
                                        selectedMotion = option
                                        onMotionPreferenceSelected(option)
                                    },
                                    onFocus = {
                                        onPreviewTheme(selectedThemeId)
                                    },
                                )
                            }
                        }
                    }

                    if (onSaveHomeSectionOrder != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Home Screen Order",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        HomeSectionOrderSummaryRow(
                            sectionOrder = activeSectionOrder,
                            onCustomize = { showHomeOrderDialog = true },
                            onFocus = { onPreviewTheme(selectedThemeId) },
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TuneFlowActionSurface(
                            onClick = onCancelTheme,
                            shape = TuneFlowShapes.button,
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                            modifier =
                                Modifier
                                    .onFocusChanged { if (it.isFocused) onPreviewTheme(selectedThemeId) }
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = "Cancel and discard theme preview"
                                    },
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        TuneFlowActionSurface(
                            onClick = { onSaveTheme(selectedThemeId) },
                            accent = true,
                            shape = TuneFlowShapes.button,
                            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                            modifier =
                                Modifier
                                    .onFocusChanged { if (it.isFocused) onPreviewTheme(selectedThemeId) }
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = "Save and apply selected theme"
                                    },
                        ) {
                            Text(
                                text = "Save",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasRequestedInitialFocus) {
            hasRequestedInitialFocus = true
            initialFocusRequester.requestFocus()
        }
    }

    if (showHomeOrderDialog && onSaveHomeSectionOrder != null) {
        HomeSectionOrderDialog(
            initialOrder = activeSectionOrder,
            onSave = { updatedOrder ->
                activeSectionOrder = updatedOrder
                onSaveHomeSectionOrder(updatedOrder)
                showHomeOrderDialog = false
            },
            onDismiss = { showHomeOrderDialog = false },
        )
    }
}

@Composable
@Suppress("CyclomaticComplexMethod")
private fun ThemeSelectionCard(
    theme: TuneFlowThemeDefinition,
    isChecked: Boolean,
    isApplied: Boolean,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(TuneFlowShapes.row)
                .background(
                    when {
                        focused -> MaterialTheme.colorScheme.surfaceVariant
                        isChecked -> MaterialTheme.colorScheme.surfaceContainerHigh
                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                    },
                )
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color =
                        when {
                            focused -> MaterialTheme.colorScheme.onSurface
                            isChecked -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                        },
                    shape = TuneFlowShapes.row,
                )
                .onFocusChanged { focusState ->
                    focused = focusState.isFocused
                    if (focusState.isFocused) {
                        onFocus()
                    }
                }
                .clickable(
                    role = Role.Checkbox,
                    onClick = onClick,
                )
                .semantics {
                    role = Role.Checkbox
                    selected = isChecked
                    contentDescription =
                        "${theme.displayName} theme. ${theme.description}. " +
                        (if (isChecked) "Checked. " else "Unchecked. ") +
                        (if (isApplied) "Currently applied." else "")
                }
                .focusable()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThemeCheckbox(isChecked = isChecked)

        ThemeColorSwatches(previewColors = theme.previewColors)

        Column(modifier = Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = theme.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                ThemeStatusBadge(isApplied = isApplied, isChecked = isChecked)
            }
            Text(
                text = theme.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ThemeCheckbox(
    isChecked: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    if (isChecked) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color.Transparent
                    },
                )
                .border(
                    width = 2.dp,
                    color =
                        if (isChecked) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                    shape = RoundedCornerShape(6.dp),
                ),
        contentAlignment = Alignment.Center,
    ) {
        if (isChecked) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun ThemeStatusBadge(
    isApplied: Boolean,
    isChecked: Boolean,
) {
    if (isApplied) {
        Box(
            modifier =
                Modifier
                    .clip(TuneFlowShapes.avatar)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                text = "Active",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Medium,
            )
        }
    } else if (isChecked) {
        Box(
            modifier =
                Modifier
                    .clip(TuneFlowShapes.avatar)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                text = "Checked",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ThemeColorSwatches(
    previewColors: ThemePreviewColors,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SwatchCircle(color = previewColors.background, label = "Background")
        SwatchCircle(color = previewColors.highlight, label = "Highlight")
        SwatchCircle(color = previewColors.text, label = "Text")
    }
}

@Composable
private fun SwatchCircle(
    color: Color,
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(color)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), CircleShape)
                .semantics { contentDescription = label },
    )
}

@Composable
private fun ScaleSelectionChip(
    option: ScreenScaleOption,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onFocus: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }

    Box(
        modifier =
            Modifier
                .clip(TuneFlowShapes.row)
                .background(
                    when {
                        focused -> MaterialTheme.colorScheme.surfaceVariant
                        isSelected -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                    },
                )
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color =
                        when {
                            focused -> MaterialTheme.colorScheme.onSurface
                            isSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                        },
                    shape = TuneFlowShapes.row,
                )
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) {
                        onFocus()
                    }
                }
                .clickable(role = Role.RadioButton, onClick = onSelect)
                .semantics {
                    role = Role.RadioButton
                    selected = isSelected
                    contentDescription = "Display scale ${option.name} ${option.percent}%. ${if (isSelected) "Selected." else ""}"
                }
                .focusable()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "${option.name} (${option.percent}%)",
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
        )
    }
}

@Composable
private fun MotionSelectionChip(
    option: MotionPreference,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onFocus: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val label =
        when (option) {
            MotionPreference.System -> "System Default"
            MotionPreference.Always -> "Reduced Motion (On)"
            MotionPreference.Never -> "Standard Motion (Off)"
        }

    Box(
        modifier =
            Modifier
                .clip(TuneFlowShapes.row)
                .background(
                    when {
                        focused -> MaterialTheme.colorScheme.surfaceVariant
                        isSelected -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerLow
                    },
                )
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color =
                        when {
                            focused -> MaterialTheme.colorScheme.onSurface
                            isSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                        },
                    shape = TuneFlowShapes.row,
                )
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) {
                        onFocus()
                    }
                }
                .clickable(role = Role.RadioButton, onClick = onSelect)
                .semantics {
                    role = Role.RadioButton
                    selected = isSelected
                    contentDescription = "$label. ${if (isSelected) "Selected." else ""}"
                }
                .focusable()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
        )
    }
}

@Composable
private fun HomeSectionOrderSummaryRow(
    sectionOrder: List<HomeSectionId>,
    onCustomize: () -> Unit,
    onFocus: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val normalized = remember(sectionOrder) { HomeSectionOrder.normalize(sectionOrder) }
    val previewSummary =
        remember(normalized) {
            if (normalized == HomeSectionOrder.defaultOrder) {
                "Default: ${normalized.take(3).joinToString(" → ") { it.displayName }} → …"
            } else {
                "Custom: ${normalized.take(3).joinToString(" → ") { it.displayName }} → …"
            }
        }

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(TuneFlowShapes.row)
                .background(
                    if (focused) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                )
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color =
                        if (focused) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                        },
                    shape = TuneFlowShapes.row,
                )
                .onFocusChanged { focusState ->
                    focused = focusState.isFocused
                    if (focusState.isFocused) {
                        onFocus()
                    }
                }
                .clickable(role = Role.Button, onClick = onCustomize)
                .semantics {
                    role = Role.Button
                    contentDescription = "Customize Home screen section order. $previewSummary"
                }
                .focusable()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Customize Home Layout",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = previewSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier =
                Modifier
                    .clip(TuneFlowShapes.button)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                text = "Reorder",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun HomeSectionOrderDialog(
    initialOrder: List<HomeSectionId>,
    onSave: (List<HomeSectionId>) -> Unit,
    onDismiss: () -> Unit,
) {
    var draftOrder by remember { mutableStateOf(HomeSectionOrder.normalize(initialOrder)) }
    val upRequesters = remember<Map<HomeSectionId, FocusRequester>> { buildSectionFocusRequesters() }
    val downRequesters = remember<Map<HomeSectionId, FocusRequester>> { buildSectionFocusRequesters() }
    var pendingFocus by remember { mutableStateOf<Pair<HomeSectionId, Boolean>?>(null) }

    LaunchedEffect(Unit) {
        val firstSection = draftOrder.firstOrNull() ?: return@LaunchedEffect
        runCatching { downRequesters[firstSection]?.requestFocus() }
    }

    LaunchedEffect(draftOrder, pendingFocus) {
        val target = pendingFocus ?: return@LaunchedEffect
        withFrameNanos { }
        val (section, preferUp) = target
        val requester = if (preferUp) upRequesters[section] else downRequesters[section]
        runCatching { requester?.requestFocus() }
        pendingFocus = null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f)),
            contentAlignment = Alignment.Center,
        ) {
            TuneFlowScaledContent(scaleFactor = ScreenScaleOption.Compact.factor) {
                Column(
                    modifier =
                        Modifier
                            .width(760.dp)
                            .clip(TuneFlowShapes.panel)
                            .background(MaterialTheme.colorScheme.surface)
                            .verticalScroll(rememberScrollState())
                            .padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Home Screen Order",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Use Move Up and Move Down to arrange sections on your Home screen.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        draftOrder.forEachIndexed { index, section ->
                            key(section.rawId) {
                                HomeSectionOrderRow(
                                    index = index,
                                    totalCount = draftOrder.size,
                                    section = section,
                                    upModifier = Modifier.focusRequester(upRequesters.getValue(section)),
                                    downModifier = Modifier.focusRequester(downRequesters.getValue(section)),
                                    onMoveUp = {
                                        val updated = HomeSectionOrder.moveUp(draftOrder, section)
                                        draftOrder = updated
                                        if (updated.indexOf(section) == 0) {
                                            pendingFocus = section to false
                                        }
                                    },
                                    onMoveDown = {
                                        val updated = HomeSectionOrder.moveDown(draftOrder, section)
                                        draftOrder = updated
                                        if (updated.indexOf(section) == updated.lastIndex) {
                                            pendingFocus = section to true
                                        }
                                    },
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TuneFlowActionSurface(
                            onClick = { draftOrder = HomeSectionOrder.defaultOrder },
                            enabled = draftOrder != HomeSectionOrder.defaultOrder,
                            shape = TuneFlowShapes.button,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                            modifier =
                                Modifier.semantics {
                                    role = Role.Button
                                    contentDescription = "Reset Home screen order to default"
                                },
                        ) {
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TuneFlowActionSurface(
                                onClick = onDismiss,
                                shape = TuneFlowShapes.button,
                                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                                modifier =
                                    Modifier.semantics {
                                        role = Role.Button
                                        contentDescription = "Cancel Home screen order changes"
                                    },
                            ) {
                                Text(
                                    text = "Cancel",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }

                            TuneFlowActionSurface(
                                onClick = { onSave(draftOrder) },
                                accent = true,
                                shape = TuneFlowShapes.button,
                                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                                modifier =
                                    Modifier.semantics {
                                        role = Role.Button
                                        contentDescription = "Save Home screen order"
                                    },
                            ) {
                                Text(
                                    text = "Save",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeSectionOrderRow(
    index: Int,
    totalCount: Int,
    section: HomeSectionId,
    upModifier: Modifier,
    downModifier: Modifier,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(TuneFlowShapes.row)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f),
                    shape = TuneFlowShapes.row,
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "${index + 1}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = section.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = section.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        TuneFlowActionSurface(
            onClick = onMoveUp,
            enabled = index > 0,
            shape = TuneFlowShapes.button,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier =
                upModifier.semantics {
                    role = Role.Button
                    contentDescription = "Move ${section.displayName} up"
                },
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }

        TuneFlowActionSurface(
            onClick = onMoveDown,
            enabled = index < totalCount - 1,
            shape = TuneFlowShapes.button,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier =
                downModifier.semantics {
                    role = Role.Button
                    contentDescription = "Move ${section.displayName} down"
                },
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun buildSectionFocusRequesters(): Map<HomeSectionId, FocusRequester> = HomeSectionId.entries.associateWith { FocusRequester() }
