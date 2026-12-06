package com.example.ui.screens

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.UserAccount
import com.example.domain.model.UserSession
import com.example.domain.model.UserSettings
import com.example.ui.components.OpenHarnexActionPill
import com.example.ui.components.OpenHarnexCustomModal
import com.example.ui.components.OpenHarnexInputField
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.harnexColors

@Composable
fun AccountScreen(
    strings: AppStrings,
    user: UserAccount?,
    settings: UserSettings,
    sessions: List<UserSession>,
    onBack: () -> Unit,
    onRefreshSessions: () -> Unit,
    onUpdateDisplayName: (String) -> Unit,
    onChangePassword: (currentPassword: String, newPassword: String, onDone: () -> Unit) -> Unit,
    onRevokeSession: (String) -> Unit,
    onSignOut: () -> Unit
) {
    var displayName by remember(user?.displayName) { mutableStateOf(user?.displayName.orEmpty()) }
    var showPasswordDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshSessions()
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
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onBack)
                            .testTag("account_back_button"),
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
                        Icons.Outlined.PersonOutline,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.harnexColors.textMuted
                    )
                    Text(
                        text = strings.account,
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
                        Column {
                            Text(
                                text = strings.account,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.harnexColors.textPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${user?.email.orEmpty()} · ${settings.workspaceMode.name}",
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
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OpenHarnexInputField(
                                    value = displayName,
                                    onValueChange = { displayName = it },
                                    label = strings.displayName,
                                    singleLine = true
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OpenHarnexActionPill(
                                        label = strings.saveChanges,
                                        filled = true,
                                        onClick = { onUpdateDisplayName(displayName) }
                                    )
                                    OpenHarnexActionPill(
                                        label = strings.changePassword,
                                        onClick = { showPasswordDialog = true }
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.harnexColors.cardSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = strings.activeSessions,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.harnexColors.textPrimary
                                )
                                sessions.forEach { session ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.harnexColors.recessedTrack)
                                            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(10.dp))
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (session.isCurrent) "${session.deviceName} (Current)" else session.deviceName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.harnexColors.textPrimary
                                            )
                                            Text(
                                                text = session.ipAddress,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.harnexColors.textMuted
                                            )
                                        }
                                        if (!session.isCurrent) {
                                            OpenHarnexActionPill(
                                                label = strings.revoke,
                                                onClick = { onRevokeSession(session.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        OpenHarnexActionPill(
                            label = strings.signOut,
                            onClick = onSignOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_sign_out_button")
                        )
                    }
                }
            }
        }
    }

    if (showPasswordDialog) {
        var currentPw by remember { mutableStateOf("") }
        var newPw by remember { mutableStateOf("") }

        OpenHarnexCustomModal(
            title = strings.changePassword,
            onDismiss = { showPasswordDialog = false },
            actions = {
                OpenHarnexActionPill(label = strings.cancel, onClick = { showPasswordDialog = false })
                Spacer(Modifier.width(8.dp))
                OpenHarnexActionPill(
                    label = strings.save,
                    filled = true,
                    onClick = { onChangePassword(currentPw, newPw) { showPasswordDialog = false } }
                )
            }
        ) {
            OpenHarnexInputField(
                value = currentPw,
                onValueChange = { currentPw = it },
                label = strings.currentPassword,
                isPassword = true
            )
            OpenHarnexInputField(
                value = newPw,
                onValueChange = { newPw = it },
                label = strings.newPassword,
                isPassword = true
            )
        }
    }
}
