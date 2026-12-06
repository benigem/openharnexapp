package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiModel
import com.example.domain.model.ChatMessage
import com.example.domain.model.Conversation
import com.example.domain.model.EffortLevel
import com.example.domain.model.MessageAttachment
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import com.example.domain.model.ProviderConfig
import com.example.domain.model.WorkspaceMode
import com.example.ui.components.ChatComposer
import com.example.ui.components.CollapsedSidebarRail
import com.example.ui.components.HalftoneHeaderCanvas
import com.example.ui.components.OpenHarnexActionPill
import com.example.ui.components.OpenHarnexBrandLogo
import com.example.ui.components.SidebarContent
import com.example.ui.i18n.AppStrings
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.harnexColors

@Composable
fun ChatScreen(
    strings: AppStrings,
    userDisplayName: String,
    workspaceMode: WorkspaceMode,
    effortLevel: EffortLevel,
    conversations: List<Conversation>,
    activeConversationId: String?,
    searchQuery: String,
    messages: List<ChatMessage>,
    providers: List<ProviderConfig>,
    models: List<AiModel>,
    selectedProviderId: String?,
    selectedModelId: String?,
    isStreaming: Boolean,
    pendingAttachments: List<MessageAttachment>,
    onSearchChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onRenameConversation: (String, String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onSelectProvider: (String) -> Unit,
    onSelectModel: (String, String) -> Unit,
    onSelectEffort: (EffortLevel) -> Unit,
    onAttachDocument: (Uri) -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onRetryLast: () -> Unit,
    onNavigateProviders: () -> Unit,
    onNavigateModels: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateAccount: () -> Unit
) {
    var mobileDrawerOpen by remember { mutableStateOf(false) }
    var desktopSidebarExpanded by rememberSaveable { mutableStateOf(true) }

    val activeModel = remember(models, selectedProviderId, selectedModelId) {
        models.firstOrNull { it.providerId == selectedProviderId && it.modelId == selectedModelId }
    }
    val activeConversation = remember(conversations, activeConversationId) {
        conversations.firstOrNull { it.id == activeConversationId }
    }

    if (mobileDrawerOpen) {
        BackHandler { mobileDrawerOpen = false }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.harnexColors.outerShell)
    ) {
        val isWideScreen = maxWidth >= 840.dp

        if (isWideScreen) {
            val sidebarWidth by animateDpAsState(
                targetValue = if (desktopSidebarExpanded) 264.dp else 60.dp,
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                label = "sidebar_width"
            )
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.width(sidebarWidth).fillMaxHeight()) {
                    if (desktopSidebarExpanded) {
                        SidebarContent(
                            strings = strings,
                            conversations = conversations,
                            activeConversationId = activeConversationId,
                            searchQuery = searchQuery,
                            userDisplayName = userDisplayName,
                            workspaceMode = workspaceMode,
                            onSearchChange = onSearchChange,
                            onNewChat = onNewChat,
                            onSelectConversation = onSelectConversation,
                            onRenameConversation = onRenameConversation,
                            onTogglePin = onTogglePin,
                            onDeleteConversation = onDeleteConversation,
                            onNavigateProviders = onNavigateProviders,
                            onNavigateModels = onNavigateModels,
                            onNavigateSettings = onNavigateSettings,
                            onNavigateAccount = onNavigateAccount,
                            onToggleCollapse = { desktopSidebarExpanded = false },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        CollapsedSidebarRail(
                            strings = strings,
                            userDisplayName = userDisplayName,
                            onExpand = { desktopSidebarExpanded = true },
                            onNewChat = onNewChat,
                            onNavigateProviders = onNavigateProviders,
                            onNavigateModels = onNavigateModels,
                            onNavigateSettings = onNavigateSettings,
                            onNavigateAccount = onNavigateAccount
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 8.dp, end = 8.dp, bottom = 8.dp)
                ) {
                    ChatWorkspaceFrame(
                        strings = strings,
                        isWideScreen = true,
                        conversationTitle = activeConversation?.title,
                        messages = messages,
                        providers = providers,
                        models = models,
                        selectedProviderId = selectedProviderId,
                        selectedModelId = selectedModelId,
                        activeModel = activeModel,
                        effortLevel = effortLevel,
                        isStreaming = isStreaming,
                        pendingAttachments = pendingAttachments,
                        onOpenMenu = { desktopSidebarExpanded = !desktopSidebarExpanded },
                        onNewChat = onNewChat,
                        onSelectProvider = onSelectProvider,
                        onSelectModel = onSelectModel,
                        onSelectEffort = onSelectEffort,
                        onAttachDocument = onAttachDocument,
                        onRemoveAttachment = onRemoveAttachment,
                        onSendMessage = onSendMessage,
                        onStopGeneration = onStopGeneration,
                        onRetryLast = onRetryLast,
                        onNavigateProviders = onNavigateProviders,
                        onNavigateModels = onNavigateModels
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                ChatWorkspaceFrame(
                    strings = strings,
                    isWideScreen = false,
                    conversationTitle = activeConversation?.title,
                    messages = messages,
                    providers = providers,
                    models = models,
                    selectedProviderId = selectedProviderId,
                    selectedModelId = selectedModelId,
                    activeModel = activeModel,
                    effortLevel = effortLevel,
                    isStreaming = isStreaming,
                    pendingAttachments = pendingAttachments,
                    onOpenMenu = { mobileDrawerOpen = true },
                    onNewChat = onNewChat,
                    onSelectProvider = onSelectProvider,
                    onSelectModel = onSelectModel,
                    onSelectEffort = onSelectEffort,
                    onAttachDocument = onAttachDocument,
                    onRemoveAttachment = onRemoveAttachment,
                    onSendMessage = onSendMessage,
                    onStopGeneration = onStopGeneration,
                    onRetryLast = onRetryLast,
                    onNavigateProviders = onNavigateProviders,
                    onNavigateModels = onNavigateModels
                )
            }

            // Custom animated slide-over sidebar drawer (replaces stock Android ModalNavigationDrawer)
            AnimatedVisibility(
                visible = mobileDrawerOpen,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.56f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { mobileDrawerOpen = false }
                        )
                )
            }

            AnimatedVisibility(
                visible = mobileDrawerOpen,
                enter = slideInHorizontally(
                    initialOffsetX = { -it },
                    animationSpec = tween(220, easing = FastOutSlowInEasing)
                ),
                exit = slideOutHorizontally(
                    targetOffsetX = { -it },
                    animationSpec = tween(190, easing = FastOutSlowInEasing)
                )
            ) {
                Box(
                    modifier = Modifier
                        .width(288.dp)
                        .fillMaxHeight()
                        .border(1.dp, MaterialTheme.harnexColors.hairline)
                ) {
                    SidebarContent(
                        strings = strings,
                        conversations = conversations,
                        activeConversationId = activeConversationId,
                        searchQuery = searchQuery,
                        userDisplayName = userDisplayName,
                        workspaceMode = workspaceMode,
                        onSearchChange = onSearchChange,
                        onNewChat = {
                            onNewChat()
                            mobileDrawerOpen = false
                        },
                        onSelectConversation = { id ->
                            onSelectConversation(id)
                            mobileDrawerOpen = false
                        },
                        onRenameConversation = onRenameConversation,
                        onTogglePin = onTogglePin,
                        onDeleteConversation = onDeleteConversation,
                        onNavigateProviders = {
                            mobileDrawerOpen = false
                            onNavigateProviders()
                        },
                        onNavigateModels = {
                            mobileDrawerOpen = false
                            onNavigateModels()
                        },
                        onNavigateSettings = {
                            mobileDrawerOpen = false
                            onNavigateSettings()
                        },
                        onNavigateAccount = {
                            mobileDrawerOpen = false
                            onNavigateAccount()
                        },
                        onToggleCollapse = { mobileDrawerOpen = false },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatWorkspaceFrame(
    strings: AppStrings,
    isWideScreen: Boolean,
    conversationTitle: String?,
    messages: List<ChatMessage>,
    providers: List<ProviderConfig>,
    models: List<AiModel>,
    selectedProviderId: String?,
    selectedModelId: String?,
    activeModel: AiModel?,
    effortLevel: EffortLevel,
    isStreaming: Boolean,
    pendingAttachments: List<MessageAttachment>,
    onOpenMenu: () -> Unit,
    onNewChat: () -> Unit,
    onSelectProvider: (String) -> Unit,
    onSelectModel: (String, String) -> Unit,
    onSelectEffort: (EffortLevel) -> Unit,
    onAttachDocument: (Uri) -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onSendMessage: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onRetryLast: () -> Unit,
    onNavigateProviders: () -> Unit,
    onNavigateModels: () -> Unit
) {
    var inputText by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    var copiedMessageId by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) onAttachDocument(uri)
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.harnexColors.mainFrame,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxSize()
            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            // Minimal Top Bar inside framed container (50.dp + hairline divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (!isWideScreen) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenMenu)
                                .testTag("chat_menu_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Menu,
                                contentDescription = "Open sidebar",
                                modifier = Modifier.size(19.dp),
                                tint = MaterialTheme.harnexColors.textPrimary
                            )
                        }
                    }
                    Text(
                        text = conversationTitle ?: strings.appName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.harnexColors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Minimal monochrome top-right action links echoing reference screenshots
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onNavigateProviders)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("topbar_providers_link"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = strings.providers,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.harnexColors.textMuted
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.CallMade,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.harnexColors.textMuted
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onNavigateModels)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("topbar_models_link"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = strings.models,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.harnexColors.textMuted
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.CallMade,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.harnexColors.textMuted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .clickable(onClick = onNewChat)
                            .testTag("chat_new_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = strings.newChat,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.harnexColors.textPrimary
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.harnexColors.hairline)

            // Message Feed or Reference Halftone Empty Workspace
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (messages.isEmpty()) {
                    EmptyChatWorkspace(
                        strings = strings,
                        hasProviders = providers.any { it.isEnabled } && activeModel != null,
                        onConfigureProviders = onNavigateProviders,
                        onPrefillPrompt = { prompt -> inputText = prompt }
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        items(messages, key = { it.id }) { msg ->
                            MessageItem(
                                strings = strings,
                                message = msg,
                                isCopied = copiedMessageId == msg.id,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(msg.content))
                                    copiedMessageId = msg.id
                                },
                                onRetry = onRetryLast
                            )
                        }
                    }
                }
            }

            // Stacked Custom ChatComposer Docked cleanly at bottom
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                ChatComposer(
                    strings = strings,
                    inputText = inputText,
                    onInputChange = { inputText = it },
                    isStreaming = isStreaming,
                    pendingAttachments = pendingAttachments,
                    providers = providers,
                    models = models,
                    selectedProviderId = selectedProviderId,
                    selectedModelId = selectedModelId,
                    activeModel = activeModel,
                    effortLevel = effortLevel,
                    onAttachClick = {
                        filePicker.launch(
                            arrayOf(
                                "text/*",
                                "application/json",
                                "application/xml",
                                "application/javascript",
                                "application/octet-stream"
                            )
                        )
                    },
                    onRemoveAttachment = onRemoveAttachment,
                    onNewChat = onNewChat,
                    onSelectProvider = onSelectProvider,
                    onSelectModel = onSelectModel,
                    onSelectEffort = onSelectEffort,
                    onManageProviders = onNavigateProviders,
                    onSend = {
                        val toSend = inputText
                        if (toSend.isNotBlank() || pendingAttachments.isNotEmpty()) {
                            inputText = ""
                            onSendMessage(toSend)
                        }
                    },
                    onStop = onStopGeneration
                )
            }
        }
    }
}

@Composable
private fun EmptyChatWorkspace(
    strings: AppStrings,
    hasProviders: Boolean,
    onConfigureProviders: () -> Unit,
    onPrefillPrompt: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            HalftoneHeaderCanvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .align(Alignment.TopCenter)
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                OpenHarnexBrandLogo(size = 38.dp, withContainer = true)
                Spacer(Modifier.height(14.dp))
                Text(
                    text = strings.emptyChatTitle,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.harnexColors.textPrimary,
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = if (hasProviders) strings.emptyChatSubtitle else strings.addProviderPrompt,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.harnexColors.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 440.dp)
        )

        Spacer(Modifier.height(22.dp))

        if (!hasProviders) {
            OpenHarnexActionPill(
                label = strings.setupProvidersCta,
                onClick = onConfigureProviders,
                filled = true,
                icon = {
                    Icon(
                        Icons.Outlined.Hub,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.testTag("empty_setup_providers_button")
            )
        } else {
            val quickStarters = listOf(
                "Writing & Editing" to "Help me draft a concise, structured technical specification for ",
                "Code Architecture" to "Review this architecture and suggest cleaner abstractions for ",
                "Data & Reasoning" to "Analyze the trade-offs between these approaches step by step: "
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
            ) {
                quickStarters.forEach { (title, template) ->
                    Surface(
                        onClick = { onPrefillPrompt(template) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.harnexColors.cardSurface,
                        modifier = Modifier
                            .width(172.dp)
                            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(14.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.harnexColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = template,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.harnexColors.textMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageItem(
    strings: AppStrings,
    message: ChatMessage,
    isCopied: Boolean,
    onCopy: () -> Unit,
    onRetry: () -> Unit
) {
    val isUser = message.role == MessageRole.USER
    val infinite = rememberInfiniteTransition(label = "stream_pulse")
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "pulse"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        if (isUser) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.harnexColors.composerCard,
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .border(1.dp, MaterialTheme.harnexColors.borderStrong, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (message.attachments.isNotEmpty()) {
                        Row(
                            modifier = Modifier.padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            message.attachments.forEach { att ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.harnexColors.recessedTrack
                                ) {
                                    Text(
                                        text = att.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.harnexColors.textMuted,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                    SelectionContainer {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.harnexColors.textPrimary
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OpenHarnexBrandLogo(size = 20.dp, withContainer = true)
                    Text(
                        text = message.modelId ?: strings.appName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.harnexColors.textMuted
                    )
                    if (message.status == MessageStatus.STREAMING) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .alpha(pulseAlpha)
                                .clip(CircleShape)
                                .background(MaterialTheme.harnexColors.textPrimary)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                if (message.content.isNotEmpty()) {
                    FormattedAssistantContent(content = message.content)
                } else if (message.status == MessageStatus.STREAMING) {
                    Text(
                        text = strings.generating,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.harnexColors.textMuted
                    )
                }

                if (message.status == MessageStatus.ERROR && !message.errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.harnexColors.statusErrorBg)
                            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = message.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.harnexColors.statusErrorFg,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OpenHarnexActionPill(
                            label = strings.retry,
                            onClick = onRetry,
                            icon = {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        )
                    }
                }

                AnimatedVisibility(
                    visible = message.status != MessageStatus.STREAMING,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(
                        modifier = Modifier.padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (message.content.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onCopy)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Outlined.ContentCopy,
                                    contentDescription = strings.copy,
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.harnexColors.textMuted
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isCopied) strings.copied else strings.copy,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.harnexColors.textMuted
                                )
                            }
                        }
                        if (message.status == MessageStatus.STOPPED) {
                            Text(
                                text = strings.stoppedLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.harnexColors.textMuted
                            )
                        }
                        val meta = buildList {
                            message.totalTokens?.let { add("$it tok") }
                            message.latencyMs?.let { add("${it} ms") }
                        }.joinToString(" · ")
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.harnexColors.textMuted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormattedAssistantContent(content: String) {
    val segments = remember(content) {
        val parts = mutableListOf<Pair<Boolean, String>>()
        val regex = Regex("```[a-zA-Z0-9_-]*\\n?([\\s\\S]*?)```")
        var lastIndex = 0
        for (match in regex.findAll(content)) {
            if (match.range.first > lastIndex) {
                parts.add(false to content.substring(lastIndex, match.range.first))
            }
            parts.add(true to match.groupValues[1].trimEnd())
            lastIndex = match.range.last + 1
        }
        if (lastIndex < content.length) {
            parts.add(false to content.substring(lastIndex))
        }
        parts
    }

    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            segments.forEach { (isCode, text) ->
                if (isCode) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.harnexColors.recessedTrack,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.harnexColors.hairline, RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            text = text,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.harnexColors.textPrimary,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        )
                    }
                } else if (text.isNotBlank()) {
                    Text(
                        text = text.trim(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.harnexColors.textPrimary
                    )
                }
            }
        }
    }
}
