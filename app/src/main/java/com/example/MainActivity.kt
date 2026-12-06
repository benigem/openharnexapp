package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.domain.model.AppLanguage
import com.example.domain.model.EffortLevel
import com.example.domain.model.ThemeMode
import com.example.ui.i18n.stringsFor
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ModelsScreen
import com.example.ui.screens.ProvidersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.OpenHarnexTheme
import com.example.ui.viewmodel.MainViewModel

object Routes {
    const val CHAT = "chat"
    const val PROVIDERS = "providers"
    const val MODELS = "models"
    const val SETTINGS = "settings"
    const val ACCOUNT = "account"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OpenHarnexApp()
        }
    }
}

@Composable
fun OpenHarnexApp(vm: MainViewModel = viewModel()) {
    val user by vm.currentUser.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()
    val models by vm.models.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()

    val darkTheme = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val layoutDirection = if (settings.language == AppLanguage.FA) LayoutDirection.Rtl else LayoutDirection.Ltr
    val strings = stringsFor(settings.language)
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(uiState.bannerMessage) {
        val msg = uiState.bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearBanner()
        }
    }

    OpenHarnexTheme(darkTheme = darkTheme) {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (uiState.isInitializing) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else if (user == null) {
                    AuthScreen(
                        strings = strings,
                        currentLanguage = settings.language,
                        initialMode = settings.workspaceMode,
                        initialBackendUrl = settings.backendBaseUrl,
                        isBusy = uiState.isAuthBusy,
                        errorMessage = uiState.authError,
                        onToggleLanguage = vm::setLanguage,
                        onLogin = vm::login,
                        onRegister = vm::register
                    )
                } else {
                    val navController = rememberNavController()
                    NavHost(
                        navController = navController,
                        startDestination = Routes.CHAT,
                        enterTransition = { fadeIn() },
                        exitTransition = { fadeOut() }
                    ) {
                        composable(Routes.CHAT) {
                            ChatScreen(
                                strings = strings,
                                userDisplayName = user?.displayName.orEmpty(),
                                workspaceMode = settings.workspaceMode,
                                effortLevel = EffortLevel.fromTemperature(settings.temperature),
                                conversations = uiState.filteredConversations,
                                activeConversationId = uiState.activeConversationId,
                                searchQuery = uiState.conversationSearch,
                                messages = messages,
                                providers = providers,
                                models = models,
                                selectedProviderId = uiState.selectedProviderId,
                                selectedModelId = uiState.selectedModelId,
                                isStreaming = uiState.isStreaming,
                                pendingAttachments = uiState.pendingAttachments,
                                onSearchChange = vm::onSearchConversations,
                                onNewChat = vm::startNewChat,
                                onSelectConversation = vm::selectConversation,
                                onRenameConversation = vm::renameConversation,
                                onTogglePin = vm::togglePinConversation,
                                onDeleteConversation = vm::deleteConversation,
                                onSelectProvider = vm::selectProvider,
                                onSelectModel = vm::selectModel,
                                onSelectEffort = vm::setEffortLevel,
                                onAttachDocument = { uri -> vm.attachDocument(context, uri) },
                                onRemoveAttachment = vm::removeAttachment,
                                onSendMessage = vm::sendMessage,
                                onStopGeneration = vm::stopGeneration,
                                onRetryLast = vm::retryLastMessage,
                                onNavigateProviders = { navController.navigate(Routes.PROVIDERS) },
                                onNavigateModels = { navController.navigate(Routes.MODELS) },
                                onNavigateSettings = { navController.navigate(Routes.SETTINGS) },
                                onNavigateAccount = { navController.navigate(Routes.ACCOUNT) }
                            )
                        }
                        composable(Routes.PROVIDERS) {
                            ProvidersScreen(
                                strings = strings,
                                providers = providers,
                                busyProviderIds = uiState.busyProviderIds,
                                onBack = { navController.popBackStack() },
                                onSaveProvider = vm::saveProvider,
                                onToggleEnabled = vm::toggleProviderEnabled,
                                onTestConnection = vm::testProviderConnection,
                                onDiscoverModels = vm::discoverProviderModels,
                                onDeleteProvider = vm::deleteProvider
                            )
                        }
                        composable(Routes.MODELS) {
                            ModelsScreen(
                                strings = strings,
                                models = models,
                                providers = providers,
                                onBack = { navController.popBackStack() },
                                onSetDefault = vm::setDefaultModel,
                                onToggleEnabled = vm::setModelEnabled,
                                onAddManualModel = vm::addManualModel,
                                onDeleteModel = vm::deleteModel
                            )
                        }
                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                strings = strings,
                                settings = settings,
                                onBack = { navController.popBackStack() },
                                onNavigateAccount = { navController.navigate(Routes.ACCOUNT) },
                                onThemeChange = vm::setThemeMode,
                                onLanguageChange = vm::setLanguage,
                                onEffortChange = vm::setEffortLevel,
                                onUpdateSettings = vm::updateSettings,
                                onClearLocalHistory = vm::clearLocalHistory
                            )
                        }
                        composable(Routes.ACCOUNT) {
                            AccountScreen(
                                strings = strings,
                                user = user,
                                settings = settings,
                                sessions = sessions,
                                onBack = { navController.popBackStack() },
                                onRefreshSessions = vm::refreshSessions,
                                onUpdateDisplayName = vm::updateDisplayName,
                                onChangePassword = vm::changePassword,
                                onRevokeSession = vm::revokeSession,
                                onSignOut = vm::logout
                            )
                        }
                    }
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 12.dp)
                ) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}
