package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.domain.model.AppLanguage
import com.example.domain.model.WorkspaceMode
import com.example.ui.components.HalftoneHeaderCanvas
import com.example.ui.components.OpenHarnexBrandLogo
import com.example.ui.components.OpenHarnexInputField
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.harnexColors

@Composable
fun AuthScreen(
    strings: AppStrings,
    currentLanguage: AppLanguage,
    initialMode: WorkspaceMode,
    initialBackendUrl: String,
    isBusy: Boolean,
    errorMessage: String?,
    onToggleLanguage: (AppLanguage) -> Unit,
    onLogin: (email: String, password: String, mode: WorkspaceMode, backendUrl: String) -> Unit,
    onRegister: (email: String, password: String, displayName: String, mode: WorkspaceMode, backendUrl: String) -> Unit
) {
    var isRegisterMode by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var workspaceMode by remember { mutableStateOf(initialMode) }
    var backendUrl by remember { mutableStateOf(initialBackendUrl.ifBlank { "http://10.0.2.2:8080" }) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.harnexColors.outerShell)
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.harnexColors.mainFrame,
            tonalElevation = 0.dp,
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.harnexColors.recessedTrack)
                            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(8.dp))
                            .clickable {
                                onToggleLanguage(if (currentLanguage == AppLanguage.EN) AppLanguage.FA else AppLanguage.EN)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("auth_language_toggle")
                    ) {
                        Text(
                            text = if (currentLanguage == AppLanguage.EN) "فارسی" else "English",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.harnexColors.textPrimary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    HalftoneHeaderCanvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(112.dp)
                            .align(Alignment.TopCenter),
                        seedPhase = 0.6f
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        OpenHarnexBrandLogo(size = 44.dp, withContainer = true)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = strings.appName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.harnexColors.textPrimary
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = strings.tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.harnexColors.textMuted,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(20.dp))

                // Mode selector pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.harnexColors.recessedTrack)
                        .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ModeTab(
                        label = strings.signIn,
                        selected = !isRegisterMode,
                        onClick = { isRegisterMode = false },
                        modifier = Modifier.weight(1f).testTag("auth_tab_signin")
                    )
                    ModeTab(
                        label = strings.createAccount,
                        selected = isRegisterMode,
                        onClick = { isRegisterMode = true },
                        modifier = Modifier.weight(1f).testTag("auth_tab_register")
                    )
                }

                Spacer(Modifier.height(16.dp))

                AnimatedVisibility(visible = isRegisterMode) {
                    Column {
                        OpenHarnexInputField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            label = strings.displayName,
                            placeholder = "Alex Mercer",
                            inputTestTag = "auth_display_name_input"
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }

                OpenHarnexInputField(
                    value = email,
                    onValueChange = { email = it },
                    label = strings.email,
                    placeholder = "name@example.com",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    inputTestTag = "auth_email_input"
                )

                Spacer(Modifier.height(12.dp))

                OpenHarnexInputField(
                    value = password,
                    onValueChange = { password = it },
                    label = strings.password,
                    placeholder = "••••••••",
                    isPassword = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    inputTestTag = "auth_password_input"
                )

                Spacer(Modifier.height(16.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.workspaceMode,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.harnexColors.textMuted
                    )
                    WorkspaceOptionCard(
                        title = strings.localWorkspace,
                        subtitle = strings.localWorkspaceDesc,
                        icon = Icons.Outlined.Lock,
                        selected = workspaceMode == WorkspaceMode.LOCAL_DIRECT,
                        onClick = { workspaceMode = WorkspaceMode.LOCAL_DIRECT },
                        testTag = "workspace_local_option"
                    )
                    WorkspaceOptionCard(
                        title = strings.cloudBackend,
                        subtitle = strings.cloudBackendDesc,
                        icon = Icons.Outlined.CloudQueue,
                        selected = workspaceMode == WorkspaceMode.CLOUD_BACKEND,
                        onClick = { workspaceMode = WorkspaceMode.CLOUD_BACKEND },
                        testTag = "workspace_cloud_option"
                    )
                }

                AnimatedVisibility(visible = workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
                    Column {
                        Spacer(Modifier.height(12.dp))
                        OpenHarnexInputField(
                            value = backendUrl,
                            onValueChange = { backendUrl = it },
                            label = strings.backendUrlLabel,
                            placeholder = "https://api.yourdomain.com",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            inputTestTag = "auth_backend_url_input"
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.harnexColors.statusErrorBg)
                            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.harnexColors.statusErrorFg
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = {
                        if (isRegisterMode) {
                            onRegister(email, password, displayName, workspaceMode, backendUrl)
                        } else {
                            onLogin(email, password, workspaceMode, backendUrl)
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("auth_submit_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(
                            text = if (isRegisterMode) strings.createAccount else strings.signIn,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) MaterialTheme.harnexColors.activePill else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
        )
    }
}

@Composable
private fun WorkspaceOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.harnexColors.cardSurface else MaterialTheme.harnexColors.recessedTrack,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.harnexColors.borderStrong else MaterialTheme.harnexColors.hairline,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                modifier = Modifier.size(19.dp),
                tint = if (selected) MaterialTheme.harnexColors.textPrimary else MaterialTheme.harnexColors.textMuted
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.harnexColors.textPrimary
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.harnexColors.textMuted
                )
            }
        }
    }
}
