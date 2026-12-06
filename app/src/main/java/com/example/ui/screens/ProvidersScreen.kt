package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.BUILT_IN_PROVIDER_PRESETS
import com.example.domain.model.ProviderConfig
import com.example.domain.model.ProviderPreset
import com.example.domain.model.ProviderStatus
import com.example.domain.model.ProviderType
import com.example.ui.components.HalftoneHeaderCanvas
import com.example.ui.components.OpenHarnexActionPill
import com.example.ui.components.OpenHarnexCustomModal
import com.example.ui.components.OpenHarnexInputField
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.harnexColors

@Composable
fun ProvidersScreen(
    strings: AppStrings,
    providers: List<ProviderConfig>,
    busyProviderIds: Set<String>,
    onBack: () -> Unit,
    onSaveProvider: (
        existingId: String?,
        name: String,
        displayName: String,
        providerType: ProviderType,
        baseUrl: String,
        apiKey: String,
        initialModel: String,
        isEnabled: Boolean,
        onDone: () -> Unit
    ) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onTestConnection: (String) -> Unit,
    onDiscoverModels: (String) -> Unit,
    onDeleteProvider: (String) -> Unit
) {
    var editingProvider by remember { mutableStateOf<ProviderConfig?>(null) }
    var selectedPreset by remember { mutableStateOf<ProviderPreset?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.harnexColors.outerShell)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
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
                // Reference-inspired Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onBack)
                                .testTag("providers_back_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = strings.back,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.harnexColors.textPrimary
                            )
                        }
                        Icon(
                            Icons.Outlined.Hub,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = MaterialTheme.harnexColors.textMuted
                        )
                        Text(
                            text = strings.providers,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.harnexColors.textPrimary
                        )
                    }

                    OpenHarnexActionPill(
                        label = strings.addProvider,
                        filled = true,
                        onClick = {
                            editingProvider = null
                            selectedPreset = BUILT_IN_PROVIDER_PRESETS.first()
                            showEditor = true
                        },
                        icon = {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("add_provider_fab")
                    )
                }

                HorizontalDivider(color = MaterialTheme.harnexColors.hairline)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Editorial Halftone Header matching Image 3 & 4
                    item {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxWidth()
                                .padding(bottom = 4.dp)
                        ) {
                            HalftoneHeaderCanvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(108.dp),
                                seedPhase = 1.2f
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 34.dp)
                            ) {
                                Text(
                                    text = strings.providers,
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = MaterialTheme.harnexColors.textPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.providersSubtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.harnexColors.textMuted
                                )
                            }
                        }
                    }

                    // Quick Connect Presets strip
                    item {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Quick Connect",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.harnexColors.textMuted
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BUILT_IN_PROVIDER_PRESETS.forEach { preset ->
                                    Surface(
                                        onClick = {
                                            editingProvider = null
                                            selectedPreset = preset
                                            showEditor = true
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.harnexColors.cardSurface,
                                        modifier = Modifier
                                            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(12.dp))
                                            .testTag("preset_${preset.id}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = preset.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.harnexColors.textPrimary
                                            )
                                            Text(
                                                text = preset.defaultModels.firstOrNull() ?: "Custom URL",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = MaterialTheme.harnexColors.textMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (providers.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.harnexColors.cardSurface,
                                modifier = Modifier
                                    .widthIn(max = 760.dp)
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(16.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        strings.addProvider,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.harnexColors.textPrimary
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        strings.addProviderPrompt,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.harnexColors.textMuted
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    OpenHarnexActionPill(
                                        label = strings.addProvider,
                                        filled = true,
                                        onClick = {
                                            editingProvider = null
                                            selectedPreset = BUILT_IN_PROVIDER_PRESETS.first()
                                            showEditor = true
                                        },
                                        icon = {
                                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                    )
                                }
                            }
                        }
                    }

                    items(providers, key = { it.id }) { provider ->
                        val isBusy = busyProviderIds.contains(provider.id)
                        ProviderCard(
                            strings = strings,
                            provider = provider,
                            isBusy = isBusy,
                            onToggleEnabled = { onToggleEnabled(provider.id, it) },
                            onTest = { onTestConnection(provider.id) },
                            onDiscover = { onDiscoverModels(provider.id) },
                            onEdit = {
                                editingProvider = provider
                                selectedPreset = null
                                showEditor = true
                            },
                            onDelete = { onDeleteProvider(provider.id) }
                        )
                    }

                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }

    if (showEditor) {
        ProviderEditorModal(
            strings = strings,
            existing = editingProvider,
            initialPreset = selectedPreset,
            onDismiss = { showEditor = false },
            onSave = { name, displayName, type, baseUrl, apiKey, initialModel, enabled ->
                onSaveProvider(
                    editingProvider?.id,
                    name,
                    displayName,
                    type,
                    baseUrl,
                    apiKey,
                    initialModel,
                    enabled
                ) {
                    showEditor = false
                }
            }
        )
    }
}

@Composable
private fun ProviderCard(
    strings: AppStrings,
    provider: ProviderConfig,
    isBusy: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onTest: () -> Unit,
    onDiscover: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val (statusText, statusBg, statusFg) = when (provider.lastStatus) {
        ProviderStatus.CONNECTED -> Triple(
            strings.connected,
            MaterialTheme.harnexColors.statusConnectedBg,
            MaterialTheme.harnexColors.statusConnectedFg
        )
        ProviderStatus.ERROR -> Triple(
            strings.errorStatus,
            MaterialTheme.harnexColors.statusErrorBg,
            MaterialTheme.harnexColors.statusErrorFg
        )
        ProviderStatus.UNKNOWN -> Triple(
            strings.untested,
            MaterialTheme.harnexColors.recessedTrack,
            MaterialTheme.harnexColors.textMuted
        )
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.harnexColors.cardSurface,
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = provider.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.harnexColors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(statusBg)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusFg
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${provider.providerType.apiValue} · ${provider.apiKeyHint}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.harnexColors.textMuted
                    )
                    Text(
                        text = provider.baseUrl,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.harnexColors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = provider.isEnabled,
                    onCheckedChange = onToggleEnabled
                )
            }

            if (!provider.lastError.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.harnexColors.statusErrorBg)
                        .padding(10.dp)
                ) {
                    Text(
                        text = provider.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.harnexColors.statusErrorFg
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OpenHarnexActionPill(
                    label = strings.testConnection,
                    enabled = !isBusy,
                    onClick = onTest,
                    icon = {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                    },
                    modifier = Modifier.testTag("test_provider_${provider.id}")
                )
                OpenHarnexActionPill(
                    label = strings.discoverModels,
                    enabled = !isBusy,
                    onClick = onDiscover,
                    icon = {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    modifier = Modifier.testTag("discover_provider_${provider.id}")
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.harnexColors.recessedTrack)
                        .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(10.dp))
                        .clickable(onClick = onEdit),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = strings.editProvider,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.harnexColors.textPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.harnexColors.recessedTrack)
                        .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(10.dp))
                        .clickable { confirmDelete = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = strings.delete,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.harnexColors.statusErrorFg
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        OpenHarnexCustomModal(
            title = strings.delete,
            onDismiss = { confirmDelete = false },
            actions = {
                OpenHarnexActionPill(
                    label = strings.cancel,
                    onClick = { confirmDelete = false }
                )
                Spacer(Modifier.width(8.dp))
                OpenHarnexActionPill(
                    label = strings.delete,
                    filled = true,
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    }
                )
            }
        ) {
            Text(
                text = "${strings.delete} ${provider.displayName}?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.harnexColors.textPrimary
            )
        }
    }
}

@Composable
private fun ProviderEditorModal(
    strings: AppStrings,
    existing: ProviderConfig?,
    initialPreset: ProviderPreset?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        displayName: String,
        type: ProviderType,
        baseUrl: String,
        apiKey: String,
        initialModel: String,
        enabled: Boolean
    ) -> Unit
) {
    val startPreset = initialPreset ?: BUILT_IN_PROVIDER_PRESETS.first()
    var name by remember { mutableStateOf(existing?.name ?: startPreset.name) }
    var displayName by remember { mutableStateOf(existing?.displayName ?: startPreset.displayName) }
    var providerType by remember { mutableStateOf(existing?.providerType ?: startPreset.providerType) }
    var baseUrl by remember { mutableStateOf(existing?.baseUrl ?: startPreset.defaultBaseUrl) }
    var apiKey by remember { mutableStateOf("") }
    var initialModel by remember {
        mutableStateOf(if (existing == null) startPreset.defaultModelHint else "")
    }

    OpenHarnexCustomModal(
        title = if (existing == null) strings.addProvider else strings.editProvider,
        subtitle = strings.providersSubtitle,
        onDismiss = onDismiss,
        maxWidth = 520.dp,
        actions = {
            OpenHarnexActionPill(
                label = strings.cancel,
                onClick = onDismiss
            )
            Spacer(Modifier.width(8.dp))
            OpenHarnexActionPill(
                label = strings.save,
                filled = true,
                onClick = {
                    onSave(name, displayName, providerType, baseUrl, apiKey, initialModel, existing?.isEnabled ?: true)
                },
                modifier = Modifier.testTag("provider_save_button")
            )
        }
    ) {
        if (existing == null) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BUILT_IN_PROVIDER_PRESETS.forEach { preset ->
                    val selected = name == preset.name
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                if (selected) MaterialTheme.harnexColors.activePill
                                else MaterialTheme.harnexColors.recessedTrack
                            )
                            .border(
                                1.dp,
                                if (selected) MaterialTheme.harnexColors.borderStrong else MaterialTheme.harnexColors.hairline,
                                RoundedCornerShape(9.dp)
                            )
                            .clickable {
                                name = preset.name
                                displayName = preset.displayName
                                providerType = preset.providerType
                                baseUrl = preset.defaultBaseUrl
                                initialModel = preset.defaultModelHint
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = preset.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
                        )
                    }
                }
            }
        }

        OpenHarnexInputField(
            value = displayName,
            onValueChange = { displayName = it },
            label = "Display Name",
            placeholder = "OpenAI",
            inputTestTag = "provider_display_name_input"
        )
        OpenHarnexInputField(
            value = name,
            onValueChange = { name = it },
            label = "Provider ID / Name",
            placeholder = "OpenAI"
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Protocol",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.harnexColors.textMuted
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ProviderType.entries.forEach { t ->
                    val selected = providerType == t
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                if (selected) MaterialTheme.harnexColors.activePill
                                else MaterialTheme.harnexColors.recessedTrack
                            )
                            .border(
                                1.dp,
                                if (selected) MaterialTheme.harnexColors.borderStrong else MaterialTheme.harnexColors.hairline,
                                RoundedCornerShape(9.dp)
                            )
                            .clickable { providerType = t }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = t.apiValue,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
                        )
                    }
                }
            }
        }

        OpenHarnexInputField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = "Base URL",
            placeholder = "https://api.openai.com/v1",
            inputTestTag = "provider_base_url_input"
        )

        OpenHarnexInputField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = if (existing == null) "API Key" else "API Key (leave blank to keep ${existing.apiKeyHint})",
            placeholder = "sk-...",
            isPassword = true,
            inputTestTag = "provider_api_key_input"
        )

        if (existing == null) {
            OpenHarnexInputField(
                value = initialModel,
                onValueChange = { initialModel = it },
                label = "Initial Model(s) (comma-separated)",
                placeholder = "gpt-4o-mini, gpt-4o",
                inputTestTag = "provider_initial_model_input"
            )
        }
    }
}
