package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.domain.model.Conversation
import com.example.domain.model.WorkspaceMode
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.harnexColors

@Composable
fun SidebarContent(
    strings: AppStrings,
    conversations: List<Conversation>,
    activeConversationId: String?,
    searchQuery: String,
    userDisplayName: String,
    workspaceMode: WorkspaceMode,
    onSearchChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onRenameConversation: (String, String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onNavigateProviders: () -> Unit,
    onNavigateModels: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateAccount: () -> Unit,
    onToggleCollapse: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var renameTarget by remember { mutableStateOf<Conversation?>(null) }
    var renameText by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(MaterialTheme.harnexColors.outerShell)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        // Top Brand Mark + Collapse Toggle (exact reference layout)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OpenHarnexBrandLogo(size = 24.dp, withContainer = true)
                Text(
                    text = strings.appName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.harnexColors.textPrimary
                )
            }
            if (onToggleCollapse != null) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleCollapse)
                        .testTag("sidebar_collapse_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ViewSidebar,
                        contentDescription = "Toggle sidebar",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.harnexColors.textMuted
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Primary Sidebar Nav Items (Home / New Chat, Providers, Models)
        SidebarNavPill(
            icon = Icons.Outlined.Home,
            label = strings.home,
            active = true,
            onClick = onNewChat,
            testTag = "sidebar_new_chat_button"
        )
        Spacer(Modifier.height(2.dp))
        SidebarNavPill(
            icon = Icons.Outlined.Hub,
            label = strings.providers,
            active = false,
            onClick = onNavigateProviders,
            testTag = "nav_providers"
        )
        Spacer(Modifier.height(2.dp))
        SidebarNavPill(
            icon = Icons.Outlined.Memory,
            label = strings.models,
            active = false,
            onClick = onNavigateModels,
            testTag = "nav_models"
        )

        Spacer(Modifier.height(12.dp))

        // Compact recessed Search field
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.harnexColors.recessedTrack)
                .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.harnexColors.textMuted
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = strings.searchChats,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.harnexColors.textMuted
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.harnexColors.textPrimary),
                    cursorBrush = SolidColor(MaterialTheme.harnexColors.textPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sidebar_search_input")
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        val pinned = remember(conversations) { conversations.filter { it.isPinned } }
        val recent = remember(conversations) { conversations.filter { !it.isPinned } }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (conversations.isEmpty()) {
                item {
                    Text(
                        text = strings.noConversations,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.harnexColors.textMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp)
                    )
                }
            }
            if (pinned.isNotEmpty()) {
                item {
                    Text(
                        text = strings.pinnedChats,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.harnexColors.textMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
                items(pinned, key = { "pin_${it.id}" }) { conv ->
                    ConversationRow(
                        strings = strings,
                        conversation = conv,
                        isSelected = conv.id == activeConversationId,
                        onSelect = { onSelectConversation(conv.id) },
                        onRename = {
                            renameTarget = conv
                            renameText = conv.title
                        },
                        onTogglePin = { onTogglePin(conv.id, !conv.isPinned) },
                        onDelete = { onDeleteConversation(conv.id) }
                    )
                }
            }
            if (recent.isNotEmpty()) {
                item {
                    Text(
                        text = strings.recentChats,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.harnexColors.textMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
                items(recent, key = { it.id }) { conv ->
                    ConversationRow(
                        strings = strings,
                        conversation = conv,
                        isSelected = conv.id == activeConversationId,
                        onSelect = { onSelectConversation(conv.id) },
                        onRename = {
                            renameTarget = conv
                            renameText = conv.title
                        },
                        onTogglePin = { onTogglePin(conv.id, !conv.isPinned) },
                        onDelete = { onDeleteConversation(conv.id) }
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.harnexColors.hairline)
        Spacer(Modifier.height(10.dp))

        // Bottom User Avatar + Name + Mode Subtitle + Settings Gear (exact reference footer)
        val initial = userDisplayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "U"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onNavigateAccount)
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .testTag("nav_account"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.harnexColors.activePill)
                        .border(1.dp, MaterialTheme.harnexColors.borderStrong, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.harnexColors.textPrimary
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = userDisplayName.ifBlank { strings.account },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.harnexColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (workspaceMode == WorkspaceMode.CLOUD_BACKEND) "Cloud Sync" else "Local Vault",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.harnexColors.textMuted,
                        maxLines = 1
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onNavigateSettings)
                    .testTag("nav_settings"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = strings.settings,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.harnexColors.textMuted
                )
            }
        }
    }

    renameTarget?.let { target ->
        OpenHarnexCustomModal(
            title = strings.renameChatTitle,
            onDismiss = { renameTarget = null },
            actions = {
                OpenHarnexActionPill(
                    label = strings.cancel,
                    onClick = { renameTarget = null }
                )
                Spacer(Modifier.width(8.dp))
                OpenHarnexActionPill(
                    label = strings.save,
                    filled = true,
                    onClick = {
                        onRenameConversation(target.id, renameText)
                        renameTarget = null
                    }
                )
            }
        ) {
            OpenHarnexInputField(
                value = renameText,
                onValueChange = { renameText = it },
                placeholder = strings.renameChatTitle,
                singleLine = true
            )
        }
    }
}

/**
 * Slim collapsed icon rail matching Screenshot 1 (60.dp width).
 */
@Composable
fun CollapsedSidebarRail(
    strings: AppStrings,
    userDisplayName: String,
    onExpand: () -> Unit,
    onNewChat: () -> Unit,
    onNavigateProviders: () -> Unit,
    onNavigateModels: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initial = userDisplayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "U"
    Column(
        modifier = modifier
            .width(60.dp)
            .fillMaxHeight()
            .background(MaterialTheme.harnexColors.outerShell)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onExpand)
                    .testTag("sidebar_expand_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ViewSidebar,
                    contentDescription = "Expand sidebar",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.harnexColors.textMuted
                )
            }

            RailIconButton(
                icon = Icons.Outlined.Home,
                contentDescription = strings.home,
                active = true,
                onClick = onNewChat,
                testTag = "rail_home_button"
            )
            RailIconButton(
                icon = Icons.Outlined.Hub,
                contentDescription = strings.providers,
                active = false,
                onClick = onNavigateProviders,
                testTag = "rail_providers_button"
            )
            RailIconButton(
                icon = Icons.Outlined.Memory,
                contentDescription = strings.models,
                active = false,
                onClick = onNavigateModels,
                testTag = "rail_models_button"
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RailIconButton(
                icon = Icons.Outlined.Settings,
                contentDescription = strings.settings,
                active = false,
                onClick = onNavigateSettings,
                testTag = "rail_settings_button"
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.harnexColors.activePill)
                    .border(1.dp, MaterialTheme.harnexColors.borderStrong, CircleShape)
                    .clickable(onClick = onNavigateAccount)
                    .testTag("rail_account_button"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.harnexColors.textPrimary
                )
            }
        }
    }
}

@Composable
private fun RailIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) MaterialTheme.harnexColors.activePill else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(18.dp),
            tint = if (active) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
        )
    }
}

@Composable
private fun ConversationRow(
    strings: AppStrings,
    conversation: Conversation,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.harnexColors.activePill else Color.Transparent,
        label = "conv_bg"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onSelect)
            .padding(start = 10.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (conversation.isPinned) {
            Icon(
                Icons.Outlined.PushPin,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.harnexColors.textMuted
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = conversation.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
            color = if (isSelected) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .clickable { menuExpanded = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.MoreHoriz,
                    contentDescription = "Conversation actions",
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.harnexColors.textMuted
                )
            }
            OpenHarnexPopover(
                expanded = menuExpanded,
                onDismiss = { menuExpanded = false },
                alignment = Alignment.TopEnd,
                offset = IntOffset(0, 26),
                width = 175.dp
            ) {
                PopoverOptionItem(
                    label = strings.rename,
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.harnexColors.textMuted
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onRename()
                    }
                )
                PopoverOptionItem(
                    label = if (conversation.isPinned) strings.unpin else strings.pin,
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.PushPin,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.harnexColors.textMuted
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onTogglePin()
                    }
                )
                PopoverOptionItem(
                    label = strings.delete,
                    leadingIcon = {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.harnexColors.statusErrorFg
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    }
                )
            }
        }
    }
}

@Composable
private fun SidebarNavPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) MaterialTheme.harnexColors.activePill else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(17.dp),
            tint = if (active) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            color = if (active) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
