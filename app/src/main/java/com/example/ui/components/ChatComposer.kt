package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.domain.model.AiModel
import com.example.domain.model.EffortLevel
import com.example.domain.model.MessageAttachment
import com.example.domain.model.ProviderConfig
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.harnexColors

/**
 * Custom 2-layer stacked chatbox matching the reference screenshots:
 * - Upper context strip with Attach File & Provider selector + attachment chips
 * - Main elevated rounded card with BasicTextField, bottom-left '+' quick menu,
 *   bottom-right Model + Effort floating popover trigger, and circular Send/Stop button.
 */
@Composable
fun ChatComposer(
    strings: AppStrings,
    inputText: String,
    onInputChange: (String) -> Unit,
    isStreaming: Boolean,
    pendingAttachments: List<MessageAttachment>,
    providers: List<ProviderConfig>,
    models: List<AiModel>,
    selectedProviderId: String?,
    selectedModelId: String?,
    activeModel: AiModel?,
    effortLevel: EffortLevel,
    onAttachClick: () -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onNewChat: () -> Unit,
    onSelectProvider: (String) -> Unit,
    onSelectModel: (providerId: String, modelId: String) -> Unit,
    onSelectEffort: (EffortLevel) -> Unit,
    onManageProviders: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showPlusPopover by remember { mutableStateOf(false) }
    var showProviderPopover by remember { mutableStateOf(false) }
    var showModelPopover by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }

    val enabledProviders = remember(providers) { providers.filter { it.isEnabled } }
    val enabledModels = remember(models, enabledProviders) {
        val allowedIds = enabledProviders.map { it.id }.toSet()
        models.filter { it.isEnabled && allowedIds.contains(it.providerId) }
    }
    val activeProvider = remember(providers, selectedProviderId, activeModel) {
        providers.firstOrNull { it.id == (activeModel?.providerId ?: selectedProviderId) }
    }

    Column(
        modifier = modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Upper Context Strip (recessed dock behind top of composer card)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(MaterialTheme.harnexColors.composerDockStrip)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.harnexColors.hairline,
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                )
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            if (pendingAttachments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pendingAttachments.forEachIndexed { idx, att ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(MaterialTheme.harnexColors.cardSurface)
                                .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(9.dp))
                                .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = att.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.harnexColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 150.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .clickable { onRemoveAttachment(idx) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Remove attachment",
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.harnexColors.textMuted
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onAttachClick)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .testTag("chat_attach_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = strings.attachFile,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.harnexColors.textMuted
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = strings.attachFile,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.harnexColors.textMuted
                    )
                }

                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showProviderPopover = true }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .testTag("chat_provider_trigger"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Hub,
                            contentDescription = strings.chooseProvider,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.harnexColors.textMuted
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = activeProvider?.displayName ?: strings.chooseProvider,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (activeProvider != null) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OpenHarnexPopover(
                        expanded = showProviderPopover,
                        onDismiss = { showProviderPopover = false },
                        alignment = Alignment.TopStart,
                        offset = IntOffset(0, -12),
                        width = 230.dp
                    ) {
                        if (enabledProviders.isEmpty()) {
                            PopoverOptionItem(
                                label = strings.addProvider,
                                subtitle = strings.providersSubtitle,
                                onClick = {
                                    showProviderPopover = false
                                    onManageProviders()
                                }
                            )
                        } else {
                            enabledProviders.forEach { p ->
                                PopoverOptionItem(
                                    label = p.displayName,
                                    subtitle = p.providerType.apiValue,
                                    selected = p.id == (activeProvider?.id ?: selectedProviderId),
                                    onClick = {
                                        showProviderPopover = false
                                        onSelectProvider(p.id)
                                    }
                                )
                            }
                            HorizontalDivider(
                                color = MaterialTheme.harnexColors.hairline,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            PopoverOptionItem(
                                label = strings.providers,
                                onClick = {
                                    showProviderPopover = false
                                    onManageProviders()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Main Elevated Composer Card
        val cardBorder = if (isFocused) MaterialTheme.harnexColors.borderStrong else MaterialTheme.harnexColors.hairline
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.harnexColors.composerCard,
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = (-2).dp)
                .border(1.dp, cardBorder, RoundedCornerShape(22.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 38.dp, max = 140.dp)
                        .padding(horizontal = 2.dp)
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = strings.messagePlaceholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.harnexColors.textMuted
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = onInputChange,
                        maxLines = 6,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.harnexColors.textPrimary
                        ),
                        cursorBrush = SolidColor(MaterialTheme.harnexColors.textPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { isFocused = it.isFocused }
                            .testTag("chat_message_input")
                    )
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Bottom-left '+' quick actions button
                    Box {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.harnexColors.activePill)
                                .border(1.dp, MaterialTheme.harnexColors.borderStrong, CircleShape)
                                .clickable { showPlusPopover = true }
                                .testTag("chat_plus_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "More actions",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.harnexColors.textPrimary
                            )
                        }

                        OpenHarnexPopover(
                            expanded = showPlusPopover,
                            onDismiss = { showPlusPopover = false },
                            alignment = Alignment.TopStart,
                            offset = IntOffset(0, -10),
                            width = 210.dp
                        ) {
                            PopoverOptionItem(
                                label = strings.attachFile,
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.AttachFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.harnexColors.textMuted
                                    )
                                },
                                onClick = {
                                    showPlusPopover = false
                                    onAttachClick()
                                }
                            )
                            PopoverOptionItem(
                                label = strings.newChat,
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.EditNote,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.harnexColors.textMuted
                                    )
                                },
                                onClick = {
                                    showPlusPopover = false
                                    onNewChat()
                                }
                            )
                            PopoverOptionItem(
                                label = strings.providers,
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Hub,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.harnexColors.textMuted
                                    )
                                },
                                onClick = {
                                    showPlusPopover = false
                                    onManageProviders()
                                }
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    // Bottom-right Model + Effort Trigger with floating Compose popover
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showModelPopover = !showModelPopover }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("chat_model_selector"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = activeModel?.displayName ?: strings.noModelSelected,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.harnexColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 150.dp)
                            )
                            Text(
                                text = strings.effortLabel(effortLevel),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.harnexColors.textMuted,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = if (showModelPopover) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = strings.selectModel,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.harnexColors.textMuted
                            )
                        }

                        if (showModelPopover) {
                            ModelAndEffortPopover(
                                strings = strings,
                                models = enabledModels,
                                selectedProviderId = selectedProviderId,
                                selectedModelId = selectedModelId,
                                effortLevel = effortLevel,
                                onSelectModel = { pid, mid ->
                                    onSelectModel(pid, mid)
                                    showModelPopover = false
                                },
                                onSelectEffort = onSelectEffort,
                                onManageProviders = {
                                    showModelPopover = false
                                    onManageProviders()
                                },
                                onDismiss = { showModelPopover = false }
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    // Circular Send / Stop Button
                    if (isStreaming) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable(onClick = onStop)
                                .testTag("chat_stop_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Stop,
                                contentDescription = strings.stop,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    } else {
                        val canSend = inputText.isNotBlank() || pendingAttachments.isNotEmpty()
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (canSend) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.harnexColors.activePill
                                )
                                .clickable(enabled = canSend, onClick = onSend)
                                .testTag("chat_send_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowUpward,
                                contentDescription = strings.send,
                                modifier = Modifier.size(18.dp),
                                tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.harnexColors.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelAndEffortPopover(
    strings: AppStrings,
    models: List<AiModel>,
    selectedProviderId: String?,
    selectedModelId: String?,
    effortLevel: EffortLevel,
    onSelectModel: (String, String) -> Unit,
    onSelectEffort: (EffortLevel) -> Unit,
    onManageProviders: () -> Unit,
    onDismiss: () -> Unit
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    Popup(
        alignment = Alignment.TopEnd,
        offset = IntOffset(0, -14),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.94f, animationSpec = tween(160)),
            exit = fadeOut(tween(110)) + scaleOut(targetScale = 0.96f, animationSpec = tween(110))
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.harnexColors.popoverSurface,
                shadowElevation = 20.dp,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .width(276.dp)
                    .border(1.dp, MaterialTheme.harnexColors.borderStrong, RoundedCornerShape(18.dp))
                    .testTag("model_effort_popover")
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    if (models.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = strings.addProviderPrompt,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.harnexColors.textMuted
                            )
                            OpenHarnexActionPill(
                                label = strings.setupProvidersCta,
                                onClick = onManageProviders,
                                filled = true,
                                modifier = Modifier.fillMaxWidth().testTag("popover_setup_providers")
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            models.forEach { m ->
                                val selected = m.providerId == selectedProviderId && m.modelId == selectedModelId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) MaterialTheme.harnexColors.activePill else Color.Transparent
                                        )
                                        .clickable { onSelectModel(m.providerId, m.modelId) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("popover_model_${m.modelId}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = m.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = MaterialTheme.harnexColors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = m.providerName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.harnexColors.textMuted,
                                            maxLines = 1
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = "Selected",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.harnexColors.textPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.harnexColors.hairline,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.effort,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.harnexColors.textMuted
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.effortLabel(effortLevel),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.harnexColors.textPrimary
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    // Recessed 3-step Effort track matching Screenshot 6
                    EffortStepTrack(
                        effortLevel = effortLevel,
                        onSelect = onSelectEffort
                    )
                }
            }
        }
    }
}

@Composable
private fun EffortStepTrack(
    effortLevel: EffortLevel,
    onSelect: (EffortLevel) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.harnexColors.recessedTrack)
            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(10.dp))
            .padding(3.dp)
    ) {
        val segmentWidth = maxWidth / 3f
        val thumbOffset by animateDpAsState(
            targetValue = segmentWidth * effortLevel.index,
            animationSpec = tween(180, easing = FastOutSlowInEasing),
            label = "effort_thumb"
        )

        // Vertical tick marks in background
        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            EffortLevel.entries.forEachIndexed { idx, level ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(level) }
                        .testTag("effort_step_${level.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    if (idx != effortLevel.index) {
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .height(10.dp)
                                .background(MaterialTheme.harnexColors.hairline)
                        )
                    }
                }
            }
        }

        // Animated active thumb
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.harnexColors.recessedThumb)
                .border(1.dp, MaterialTheme.harnexColors.borderStrong, RoundedCornerShape(8.dp))
        )
    }
}
