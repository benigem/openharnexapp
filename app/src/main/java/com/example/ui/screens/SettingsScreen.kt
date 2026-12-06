package com.example.ui.screens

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AppLanguage
import com.example.domain.model.EffortLevel
import com.example.domain.model.ThemeMode
import com.example.domain.model.UserSettings
import com.example.domain.model.WorkspaceMode
import com.example.ui.components.OpenHarnexActionPill
import com.example.ui.components.OpenHarnexCustomModal
import com.example.ui.components.OpenHarnexInlineDropdown
import com.example.ui.components.OpenHarnexInputField
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.harnexColors

private enum class SettingsTab {
    GENERAL,
    DATA_PRIVACY
}

@Composable
fun SettingsScreen(
    strings: AppStrings,
    settings: UserSettings,
    onBack: () -> Unit,
    onNavigateAccount: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onEffortChange: (EffortLevel) -> Unit,
    onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    onClearLocalHistory: () -> Unit
) {
    var activeTab by remember { mutableStateOf(SettingsTab.GENERAL) }
    var systemPrompt by remember(settings.defaultSystemPrompt) { mutableStateOf(settings.defaultSystemPrompt) }
    var confirmClear by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.harnexColors.outerShell)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val isWide = maxWidth >= 700.dp

        if (isWide) {
            Row(modifier = Modifier.fillMaxSize()) {
                // Left Settings Category Rail (exact match to Screenshot 7)
                Column(
                    modifier = Modifier
                        .width(220.dp)
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onBack)
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("settings_back_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = strings.back,
                            modifier = Modifier.size(17.dp),
                            tint = MaterialTheme.harnexColors.textPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.back,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.harnexColors.textPrimary
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = strings.settings,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.harnexColors.textMuted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )

                    SettingsSidebarItem(
                        icon = Icons.Outlined.Settings,
                        label = strings.general,
                        selected = activeTab == SettingsTab.GENERAL,
                        onClick = { activeTab = SettingsTab.GENERAL }
                    )
                    SettingsSidebarItem(
                        icon = Icons.Outlined.PersonOutline,
                        label = strings.account,
                        selected = false,
                        onClick = onNavigateAccount
                    )
                    SettingsSidebarItem(
                        icon = Icons.Outlined.Storage,
                        label = strings.dataAndPrivacy,
                        selected = activeTab == SettingsTab.DATA_PRIVACY,
                        onClick = { activeTab = SettingsTab.DATA_PRIVACY }
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(top = 8.dp, end = 8.dp, bottom = 8.dp)
                ) {
                    SettingsMainFrame(
                        strings = strings,
                        isWide = true,
                        activeTab = activeTab,
                        settings = settings,
                        systemPrompt = systemPrompt,
                        onBack = onBack,
                        onSelectTab = { activeTab = it },
                        onNavigateAccount = onNavigateAccount,
                        onThemeChange = onThemeChange,
                        onLanguageChange = onLanguageChange,
                        onEffortChange = onEffortChange,
                        onSystemPromptChange = {
                            systemPrompt = it
                            onUpdateSettings { cur -> cur.copy(defaultSystemPrompt = it) }
                        },
                        onUpdateSettings = onUpdateSettings,
                        onRequestClearHistory = { confirmClear = true }
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                SettingsMainFrame(
                    strings = strings,
                    isWide = false,
                    activeTab = activeTab,
                    settings = settings,
                    systemPrompt = systemPrompt,
                    onBack = onBack,
                    onSelectTab = { activeTab = it },
                    onNavigateAccount = onNavigateAccount,
                    onThemeChange = onThemeChange,
                    onLanguageChange = onLanguageChange,
                    onEffortChange = onEffortChange,
                    onSystemPromptChange = {
                        systemPrompt = it
                        onUpdateSettings { cur -> cur.copy(defaultSystemPrompt = it) }
                    },
                    onUpdateSettings = onUpdateSettings,
                    onRequestClearHistory = { confirmClear = true }
                )
            }
        }
    }

    if (confirmClear) {
        OpenHarnexCustomModal(
            title = strings.clearLocalHistory,
            onDismiss = { confirmClear = false },
            actions = {
                OpenHarnexActionPill(label = strings.cancel, onClick = { confirmClear = false })
                Spacer(Modifier.width(8.dp))
                OpenHarnexActionPill(
                    label = strings.delete,
                    filled = true,
                    onClick = {
                        confirmClear = false
                        onClearLocalHistory()
                    }
                )
            }
        ) {
            Text(
                text = "Delete all local conversations and messages from this device?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.harnexColors.textPrimary
            )
        }
    }
}

@Composable
private fun SettingsMainFrame(
    strings: AppStrings,
    isWide: Boolean,
    activeTab: SettingsTab,
    settings: UserSettings,
    systemPrompt: String,
    onBack: () -> Unit,
    onSelectTab: (SettingsTab) -> Unit,
    onNavigateAccount: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onEffortChange: (EffortLevel) -> Unit,
    onSystemPromptChange: (String) -> Unit,
    onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    onRequestClearHistory: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.harnexColors.mainFrame,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxSize()
            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar matching Screenshot 7
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isWide) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onBack)
                            .testTag("settings_back_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = strings.back,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.harnexColors.textPrimary
                        )
                    }
                }
                Icon(
                    Icons.Outlined.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                    tint = MaterialTheme.harnexColors.textMuted
                )
                Text(
                    text = strings.settings,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.harnexColors.textPrimary
                )
            }

            HorizontalDivider(color = MaterialTheme.harnexColors.hairline)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (!isWide) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TabChip(
                                label = strings.general,
                                selected = activeTab == SettingsTab.GENERAL,
                                onClick = { onSelectTab(SettingsTab.GENERAL) }
                            )
                            TabChip(
                                label = strings.account,
                                selected = false,
                                onClick = onNavigateAccount
                            )
                            TabChip(
                                label = strings.dataAndPrivacy,
                                selected = activeTab == SettingsTab.DATA_PRIVACY,
                                onClick = { onSelectTab(SettingsTab.DATA_PRIVACY) }
                            )
                        }
                    }

                    if (activeTab == SettingsTab.GENERAL) {
                        Column {
                            Text(
                                text = strings.general,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.harnexColors.textPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.preferences,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.harnexColors.textMuted
                            )
                        }

                        // Grouped rounded Settings card (exact match to Screenshot 7)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.harnexColors.cardSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(16.dp))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                val themeOptions = listOf(
                                    ThemeMode.DARK to strings.darkTheme,
                                    ThemeMode.LIGHT to strings.lightTheme,
                                    ThemeMode.SYSTEM to strings.systemTheme
                                )
                                val currentThemeLabel = themeOptions.firstOrNull { it.first == settings.themeMode }?.second
                                    ?: strings.darkTheme

                                SettingsRow(
                                    label = strings.themeMode
                                ) {
                                    OpenHarnexInlineDropdown(
                                        selectedLabel = currentThemeLabel,
                                        options = themeOptions,
                                        selectedValue = settings.themeMode,
                                        onSelect = onThemeChange,
                                        pillTestTag = "settings_theme_dropdown",
                                        optionTestTagPrefix = "theme_option"
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.harnexColors.hairline)

                                val langOptions = AppLanguage.entries.map { it to it.label }
                                SettingsRow(
                                    label = strings.language,
                                    subtitle = strings.languageHint
                                ) {
                                    OpenHarnexInlineDropdown(
                                        selectedLabel = settings.language.label,
                                        options = langOptions,
                                        selectedValue = settings.language,
                                        onSelect = onLanguageChange,
                                        pillTestTag = "settings_language_dropdown",
                                        optionTestTagPrefix = "lang_option"
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.harnexColors.hairline)

                                val currentEffort = EffortLevel.fromTemperature(settings.temperature)
                                SettingsRow(
                                    label = strings.effort
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.harnexColors.recessedTrack)
                                            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(10.dp))
                                            .padding(3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        EffortLevel.entries.forEach { lvl ->
                                            val active = currentEffort == lvl
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(
                                                        if (active) MaterialTheme.harnexColors.activePill
                                                        else Color.Transparent
                                                    )
                                                    .clickable { onEffortChange(lvl) }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = strings.effortLabel(lvl),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (active) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.harnexColors.hairline)

                                SettingsRow(
                                    label = strings.streamResponses
                                ) {
                                    Switch(
                                        checked = settings.streamResponses,
                                        onCheckedChange = { enabled ->
                                            onUpdateSettings { it.copy(streamResponses = enabled) }
                                        }
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.harnexColors.hairline)

                                SettingsRow(
                                    label = strings.maxContextMessages
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.harnexColors.recessedTrack)
                                            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(10.dp))
                                            .padding(horizontal = 4.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .clickable {
                                                    onUpdateSettings {
                                                        it.copy(maxContextMessages = (it.maxContextMessages - 4).coerceAtLeast(4))
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("-", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.harnexColors.textPrimary)
                                        }
                                        Text(
                                            text = "${settings.maxContextMessages}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.harnexColors.textPrimary
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(7.dp))
                                                .clickable {
                                                    onUpdateSettings {
                                                        it.copy(maxContextMessages = (it.maxContextMessages + 4).coerceAtMost(60))
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("+", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.harnexColors.textPrimary)
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.harnexColors.hairline)

                                Column(modifier = Modifier.padding(16.dp)) {
                                    OpenHarnexInputField(
                                        value = systemPrompt,
                                        onValueChange = onSystemPromptChange,
                                        label = strings.defaultSystemPrompt,
                                        placeholder = "Optional assistant instructions...",
                                        singleLine = false,
                                        minLines = 2,
                                        maxLines = 4
                                    )
                                }
                            }
                        }
                    } else {
                        Column {
                            Text(
                                text = strings.dataAndPrivacy,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.harnexColors.textPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (settings.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
                                    "Cloud sync & encrypted provider storage"
                                } else {
                                    "On-device Room database & Android Keystore encryption"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.harnexColors.textMuted
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.harnexColors.cardSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = if (settings.workspaceMode == WorkspaceMode.LOCAL_DIRECT) {
                                        "API keys are encrypted locally using AES-GCM backed by Android Keystore. Clearing history deletes all local conversations and messages."
                                    } else {
                                        "Synced with your OpenHarnex backend. Manage active sessions in Account."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.harnexColors.textMuted
                                )
                                if (settings.workspaceMode == WorkspaceMode.LOCAL_DIRECT) {
                                    OpenHarnexActionPill(
                                        label = strings.clearLocalHistory,
                                        onClick = onRequestClearHistory
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(
    label: String,
    subtitle: String? = null,
    control: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.harnexColors.textPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.harnexColors.textMuted
                )
            }
        }
        control()
    }
}

@Composable
private fun SettingsSidebarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.harnexColors.activePill else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(17.dp),
            tint = if (selected) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
        )
    }
}

@Composable
private fun TabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.harnexColors.activePill else MaterialTheme.harnexColors.cardSurface)
            .border(
                1.dp,
                if (selected) MaterialTheme.harnexColors.borderStrong else MaterialTheme.harnexColors.hairline,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
        )
    }
}
