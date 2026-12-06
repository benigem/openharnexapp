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
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiModel
import com.example.domain.model.ProviderConfig
import com.example.ui.components.HalftoneHeaderCanvas
import com.example.ui.components.OpenHarnexActionPill
import com.example.ui.components.OpenHarnexCustomModal
import com.example.ui.components.OpenHarnexInputField
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.harnexColors

@Composable
fun ModelsScreen(
    strings: AppStrings,
    models: List<AiModel>,
    providers: List<ProviderConfig>,
    onBack: () -> Unit,
    onSetDefault: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onAddManualModel: (providerId: String, modelId: String, displayName: String, setDefault: Boolean, onDone: () -> Unit) -> Unit,
    onDeleteModel: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(models, search) {
        if (search.isBlank()) models
        else models.filter {
            it.displayName.contains(search, ignoreCase = true) ||
                it.modelId.contains(search, ignoreCase = true) ||
                it.providerName.contains(search, ignoreCase = true)
        }
    }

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
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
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
                                .testTag("models_back_button"),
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
                            Icons.Outlined.Memory,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                            tint = MaterialTheme.harnexColors.textMuted
                        )
                        Text(
                            text = strings.models,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.harnexColors.textPrimary
                        )
                    }

                    if (providers.isNotEmpty()) {
                        OpenHarnexActionPill(
                            label = strings.addManualModel,
                            filled = true,
                            onClick = { showAddDialog = true },
                            icon = {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("add_model_fab")
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.harnexColors.hairline)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    item {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxWidth()
                        ) {
                            HalftoneHeaderCanvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(98.dp),
                                seedPhase = 2.4f
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 28.dp)
                            ) {
                                Text(
                                    text = strings.models,
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = MaterialTheme.harnexColors.textPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.modelsSubtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.harnexColors.textMuted
                                )
                            }
                        }
                    }

                    item {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxWidth()
                        ) {
                            OpenHarnexInputField(
                                value = search,
                                onValueChange = { search = it },
                                placeholder = strings.searchModels,
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.harnexColors.textMuted
                                    )
                                }
                            )
                        }
                    }

                    items(filtered, key = { it.id }) { model ->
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
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = model.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.harnexColors.textPrimary
                                            )
                                            if (model.isDefault) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(7.dp))
                                                        .background(MaterialTheme.colorScheme.primary)
                                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = strings.defaultBadge,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onPrimary
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = "${model.providerName} · ${model.modelId}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.harnexColors.textMuted
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onSetDefault(model.id) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (model.isDefault) Icons.Outlined.Star else Icons.Outlined.StarOutline,
                                            contentDescription = strings.setDefault,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.harnexColors.textPrimary
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Switch(
                                        checked = model.isEnabled,
                                        onCheckedChange = { onToggleEnabled(model.id, it) }
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onDeleteModel(model.id) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = strings.delete,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.harnexColors.statusErrorFg
                                        )
                                    }
                                }

                                Spacer(Modifier.height(10.dp))

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    if (model.supportsStreaming) CapabilityBadge("SSE")
                                    if (model.supportsVision) CapabilityBadge("Vision")
                                    if (model.supportsTools) CapabilityBadge("Tools")
                                    model.contextWindow?.let { CapabilityBadge("${it / 1000}k ctx") }
                                    CapabilityBadge(model.source)
                                }
                            }
                        }
                    }

                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }

    if (showAddDialog && providers.isNotEmpty()) {
        var selectedProviderId by remember { mutableStateOf(providers.first().id) }
        var modelId by remember { mutableStateOf("") }
        var displayName by remember { mutableStateOf("") }
        var setDefault by remember { mutableStateOf(false) }

        OpenHarnexCustomModal(
            title = strings.addManualModel,
            onDismiss = { showAddDialog = false },
            actions = {
                OpenHarnexActionPill(
                    label = strings.cancel,
                    onClick = { showAddDialog = false }
                )
                Spacer(Modifier.width(8.dp))
                OpenHarnexActionPill(
                    label = strings.save,
                    filled = true,
                    onClick = {
                        if (modelId.isNotBlank()) {
                            onAddManualModel(selectedProviderId, modelId, displayName, setDefault) {
                                showAddDialog = false
                            }
                        }
                    }
                )
            }
        ) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                providers.forEach { p ->
                    val selected = selectedProviderId == p.id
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
                            .clickable { selectedProviderId = p.id }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = p.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
                        )
                    }
                }
            }

            OpenHarnexInputField(
                value = modelId,
                onValueChange = { modelId = it },
                label = "Model ID",
                placeholder = "gpt-4o"
            )
            OpenHarnexInputField(
                value = displayName,
                onValueChange = { displayName = it },
                label = "Display Name (optional)",
                placeholder = "GPT-4o"
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = setDefault, onCheckedChange = { setDefault = it })
                Text(
                    strings.setDefault,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.harnexColors.textPrimary
                )
            }
        }
    }
}

@Composable
private fun CapabilityBadge(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(MaterialTheme.harnexColors.recessedTrack)
            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(7.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.harnexColors.textMuted
        )
    }
}
