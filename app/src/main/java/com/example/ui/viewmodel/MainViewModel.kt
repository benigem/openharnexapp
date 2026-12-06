package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.ChatStreamUpdate
import com.example.data.repository.OpenHarnexRepository
import com.example.domain.model.AiModel
import com.example.domain.model.AppLanguage
import com.example.domain.model.ChatMessage
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.Conversation
import com.example.domain.model.EffortLevel
import com.example.domain.model.MessageAttachment
import com.example.domain.model.MessageRole
import com.example.domain.model.ProviderConfig
import com.example.domain.model.ProviderType
import com.example.domain.model.ThemeMode
import com.example.domain.model.UserAccount
import com.example.domain.model.UserSession
import com.example.domain.model.UserSettings
import com.example.domain.model.WorkspaceMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MainUiState(
    val isInitializing: Boolean = true,
    val isAuthBusy: Boolean = false,
    val authError: String? = null,
    val activeConversationId: String? = null,
    val selectedProviderId: String? = null,
    val selectedModelId: String? = null,
    val isStreaming: Boolean = false,
    val conversationSearch: String = "",
    val filteredConversations: List<Conversation> = emptyList(),
    val pendingAttachments: List<MessageAttachment> = emptyList(),
    val busyProviderIds: Set<String> = emptySet(),
    val lastTestResult: Pair<String, ConnectionTestResult>? = null,
    val bannerMessage: String? = null,
    val isErrorBanner: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = OpenHarnexRepository(application)

    val currentUser: StateFlow<UserAccount?> = repository.currentUser
    val providers: StateFlow<List<ProviderConfig>> = repository.providers
    val models: StateFlow<List<AiModel>> = repository.models
    val conversations: StateFlow<List<Conversation>> = repository.conversations
    val messages: StateFlow<List<ChatMessage>> = repository.messages
    val sessions: StateFlow<List<UserSession>> = repository.sessions
    val settings: StateFlow<UserSettings> = repository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserSettings()
    )

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var streamingJob: Job? = null

    init {
        viewModelScope.launch {
            val restored = repository.restoreSession()
            if (restored != null) {
                syncDefaultModelSelection()
                val firstConv = repository.conversations.value.firstOrNull()
                if (firstConv != null) {
                    selectConversation(firstConv.id)
                }
            }
            _uiState.value = _uiState.value.copy(
                isInitializing = false,
                filteredConversations = repository.conversations.value
            )
        }
        viewModelScope.launch {
            repository.conversations.collect { all ->
                val q = _uiState.value.conversationSearch
                if (q.isBlank()) {
                    _uiState.value = _uiState.value.copy(filteredConversations = all)
                } else {
                    _uiState.value = _uiState.value.copy(filteredConversations = repository.searchConversations(q))
                }
            }
        }
        viewModelScope.launch {
            repository.models.collect {
                syncDefaultModelSelection()
            }
        }
    }

    private fun syncDefaultModelSelection() {
        val currentProv = _uiState.value.selectedProviderId
        val currentModel = _uiState.value.selectedModelId
        val enabledModels = repository.models.value.filter { model ->
            model.isEnabled && repository.providers.value.any { p -> p.id == model.providerId && p.isEnabled }
        }
        val stillValid = enabledModels.any { it.providerId == currentProv && it.modelId == currentModel }
        if (!stillValid) {
            val preferred = enabledModels.firstOrNull { it.isDefault } ?: enabledModels.firstOrNull()
            _uiState.value = _uiState.value.copy(
                selectedProviderId = preferred?.providerId,
                selectedModelId = preferred?.modelId
            )
        }
    }

    fun clearBanner() {
        _uiState.value = _uiState.value.copy(bannerMessage = null, isErrorBanner = false)
    }

    private fun showBanner(message: String, isError: Boolean = false) {
        _uiState.value = _uiState.value.copy(bannerMessage = message, isErrorBanner = isError)
    }

    fun register(email: String, password: String, displayName: String, mode: WorkspaceMode, backendUrl: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAuthBusy = true, authError = null)
            runCatching {
                repository.register(email, password, displayName, mode, backendUrl)
            }.onSuccess {
                syncDefaultModelSelection()
                _uiState.value = _uiState.value.copy(isAuthBusy = false, authError = null)
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isAuthBusy = false,
                    authError = err.message ?: "Registration failed."
                )
            }
        }
    }

    fun login(email: String, password: String, mode: WorkspaceMode, backendUrl: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isAuthBusy = true, authError = null)
            runCatching {
                repository.login(email, password, mode, backendUrl)
            }.onSuccess {
                syncDefaultModelSelection()
                val first = repository.conversations.value.firstOrNull()
                if (first != null) selectConversation(first.id)
                _uiState.value = _uiState.value.copy(isAuthBusy = false, authError = null)
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(
                    isAuthBusy = false,
                    authError = err.message ?: "Sign in failed."
                )
            }
        }
    }

    fun logout() {
        stopGeneration()
        viewModelScope.launch {
            repository.logout()
            _uiState.value = MainUiState(isInitializing = false)
        }
    }

    fun selectModel(providerId: String, modelId: String) {
        _uiState.value = _uiState.value.copy(selectedProviderId = providerId, selectedModelId = modelId)
    }

    fun selectProvider(providerId: String) {
        val candidate = repository.models.value.firstOrNull {
            it.providerId == providerId && it.isEnabled && it.isDefault
        } ?: repository.models.value.firstOrNull { it.providerId == providerId && it.isEnabled }
        if (candidate != null) {
            _uiState.value = _uiState.value.copy(selectedProviderId = providerId, selectedModelId = candidate.modelId)
        } else {
            _uiState.value = _uiState.value.copy(selectedProviderId = providerId, selectedModelId = null)
        }
    }

    fun onSearchConversations(query: String) {
        _uiState.value = _uiState.value.copy(conversationSearch = query)
        viewModelScope.launch {
            val matches = repository.searchConversations(query)
            _uiState.value = _uiState.value.copy(filteredConversations = matches)
        }
    }

    fun selectConversation(conversationId: String) {
        if (_uiState.value.isStreaming) stopGeneration()
        _uiState.value = _uiState.value.copy(activeConversationId = conversationId)
        viewModelScope.launch {
            runCatching {
                repository.loadMessages(conversationId)
                val conv = repository.conversations.value.firstOrNull { it.id == conversationId }
                if (conv?.defaultProviderId != null && conv.defaultModelId != null) {
                    val modelExists = repository.models.value.any {
                        it.providerId == conv.defaultProviderId && it.modelId == conv.defaultModelId && it.isEnabled
                    }
                    if (modelExists) {
                        _uiState.value = _uiState.value.copy(
                            selectedProviderId = conv.defaultProviderId,
                            selectedModelId = conv.defaultModelId
                        )
                    }
                }
            }.onFailure {
                showBanner(it.message ?: "Failed to load conversation", isError = true)
            }
        }
    }

    fun startNewChat() {
        if (_uiState.value.isStreaming) stopGeneration()
        viewModelScope.launch {
            runCatching {
                val created = repository.createConversation(
                    _uiState.value.selectedProviderId,
                    _uiState.value.selectedModelId
                )
                _uiState.value = _uiState.value.copy(
                    activeConversationId = created.id,
                    pendingAttachments = emptyList()
                )
            }.onFailure {
                showBanner(it.message ?: "Could not create chat", isError = true)
            }
        }
    }

    fun renameConversation(conversationId: String, newTitle: String) {
        viewModelScope.launch {
            runCatching { repository.renameConversation(conversationId, newTitle) }
                .onFailure { showBanner(it.message ?: "Rename failed", isError = true) }
        }
    }

    fun togglePinConversation(conversationId: String, pinned: Boolean) {
        viewModelScope.launch {
            runCatching { repository.togglePinConversation(conversationId, pinned) }
                .onFailure { showBanner(it.message ?: "Pin failed", isError = true) }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            runCatching {
                repository.deleteConversation(conversationId)
                if (_uiState.value.activeConversationId == conversationId) {
                    val next = repository.conversations.value.firstOrNull()
                    _uiState.value = _uiState.value.copy(activeConversationId = next?.id)
                    if (next != null) repository.loadMessages(next.id)
                }
            }.onFailure { showBanner(it.message ?: "Delete failed", isError = true) }
        }
    }

    fun attachDocument(context: Context, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                val resolver = context.contentResolver
                var name = "attachment.txt"
                var size = 0L
                resolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                        if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                    }
                }
                val mime = resolver.getType(uri) ?: "text/plain"
                val maxChars = 40_000
                val text = resolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    val content = reader.readText()
                    if (content.length > maxChars) content.take(maxChars) + "\n... [truncated]" else content
                } ?: ""
                if (text.isBlank()) {
                    throw IllegalArgumentException("File is empty or binary content cannot be attached as text.")
                }
                val attachment = MessageAttachment(
                    name = name,
                    mimeType = mime,
                    textContent = text,
                    sizeBytes = size
                )
                _uiState.value = _uiState.value.copy(
                    pendingAttachments = _uiState.value.pendingAttachments + attachment
                )
            }.onFailure {
                showBanner(it.message ?: "Could not read attached file", isError = true)
            }
        }
    }

    fun removeAttachment(index: Int) {
        val list = _uiState.value.pendingAttachments.toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            _uiState.value = _uiState.value.copy(pendingAttachments = list)
        }
    }

    fun sendMessage(rawContent: String) {
        if (_uiState.value.isStreaming) return
        val content = rawContent.trim()
        val attachments = _uiState.value.pendingAttachments
        if (content.isEmpty() && attachments.isEmpty()) return

        val providerId = _uiState.value.selectedProviderId
        val modelId = _uiState.value.selectedModelId
        if (providerId == null || modelId == null) {
            showBanner("Please configure a Provider and select a Model first.", isError = true)
            return
        }

        _uiState.value = _uiState.value.copy(pendingAttachments = emptyList(), isStreaming = true)

        streamingJob = viewModelScope.launch {
            try {
                val convId = _uiState.value.activeConversationId ?: run {
                    val created = repository.createConversation(providerId, modelId)
                    _uiState.value = _uiState.value.copy(activeConversationId = created.id)
                    created.id
                }
                repository.sendMessageAndStream(convId, providerId, modelId, content, attachments)
                    .collect { update ->
                        when (update) {
                            is ChatStreamUpdate.MessagesUpdated -> Unit
                            is ChatStreamUpdate.Completed -> {
                                _uiState.value = _uiState.value.copy(isStreaming = false)
                            }
                            is ChatStreamUpdate.Stopped -> {
                                _uiState.value = _uiState.value.copy(isStreaming = false)
                            }
                            is ChatStreamUpdate.Error -> {
                                _uiState.value = _uiState.value.copy(isStreaming = false)
                                showBanner(update.errorMessage, isError = true)
                            }
                        }
                    }
            } catch (_: CancellationException) {
                _uiState.value = _uiState.value.copy(isStreaming = false)
            } catch (t: Throwable) {
                _uiState.value = _uiState.value.copy(isStreaming = false)
                showBanner(t.message ?: "Failed to send message", isError = true)
            } finally {
                _uiState.value = _uiState.value.copy(isStreaming = false)
            }
        }
    }

    fun retryLastMessage() {
        val lastUser = messages.value.lastOrNull { it.role == MessageRole.USER } ?: return
        if (lastUser.attachments.isNotEmpty()) {
            _uiState.value = _uiState.value.copy(pendingAttachments = lastUser.attachments)
        }
        sendMessage(lastUser.content)
    }

    fun stopGeneration() {
        streamingJob?.cancel()
        streamingJob = null
        _uiState.value = _uiState.value.copy(isStreaming = false)
    }

    fun saveProvider(
        existingId: String?,
        name: String,
        displayName: String,
        providerType: ProviderType,
        baseUrl: String,
        apiKey: String,
        initialModel: String,
        isEnabled: Boolean,
        onDone: () -> Unit
    ) {
        viewModelScope.launch {
            runCatching {
                repository.saveProvider(
                    existingId = existingId,
                    name = name,
                    displayName = displayName,
                    providerType = providerType,
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    customHeaders = emptyMap(),
                    initialModel = initialModel,
                    isEnabled = isEnabled
                )
            }.onSuccess { saved ->
                val savedModel = repository.models.value.firstOrNull {
                    it.providerId == saved.id && it.isEnabled
                }
                if (savedModel != null && (existingId == null || _uiState.value.selectedModelId == null)) {
                    _uiState.value = _uiState.value.copy(
                        selectedProviderId = saved.id,
                        selectedModelId = savedModel.modelId
                    )
                }
                showBanner("Provider saved")
                onDone()
                // Verify connection and fetch live models in background so status & full model list stay fresh
                if (existingId == null && isEnabled) {
                    viewModelScope.launch {
                        _uiState.value = _uiState.value.copy(busyProviderIds = _uiState.value.busyProviderIds + saved.id)
                        runCatching { repository.discoverProviderModels(saved.id) }
                            .onSuccess { list ->
                                if (list.isNotEmpty() && _uiState.value.selectedModelId == null) {
                                    _uiState.value = _uiState.value.copy(
                                        selectedProviderId = saved.id,
                                        selectedModelId = list.first().modelId
                                    )
                                }
                            }
                            .onFailure {
                                runCatching { repository.testProviderConnection(saved.id) }
                            }
                        _uiState.value = _uiState.value.copy(busyProviderIds = _uiState.value.busyProviderIds - saved.id)
                    }
                }
            }.onFailure {
                showBanner(it.message ?: "Could not save provider", isError = true)
            }
        }
    }

    fun toggleProviderEnabled(providerId: String, enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.toggleProviderEnabled(providerId, enabled) }
                .onFailure { showBanner(it.message ?: "Update failed", isError = true) }
        }
    }

    fun deleteProvider(providerId: String) {
        viewModelScope.launch {
            runCatching { repository.deleteProvider(providerId) }
                .onSuccess { showBanner("Provider deleted") }
                .onFailure { showBanner(it.message ?: "Delete failed", isError = true) }
        }
    }

    fun testProviderConnection(providerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(busyProviderIds = _uiState.value.busyProviderIds + providerId)
            runCatching { repository.testProviderConnection(providerId) }
                .onSuccess { res ->
                    _uiState.value = _uiState.value.copy(
                        busyProviderIds = _uiState.value.busyProviderIds - providerId,
                        lastTestResult = providerId to res
                    )
                    showBanner(
                        if (res.ok) "${res.message} (${res.latencyMs} ms)" else res.message,
                        isError = !res.ok
                    )
                }.onFailure {
                    _uiState.value = _uiState.value.copy(busyProviderIds = _uiState.value.busyProviderIds - providerId)
                    showBanner(it.message ?: "Test failed", isError = true)
                }
        }
    }

    fun discoverProviderModels(providerId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(busyProviderIds = _uiState.value.busyProviderIds + providerId)
            runCatching { repository.discoverProviderModels(providerId) }
                .onSuccess { list ->
                    _uiState.value = _uiState.value.copy(busyProviderIds = _uiState.value.busyProviderIds - providerId)
                    showBanner("Fetched ${list.size} models")
                }.onFailure {
                    _uiState.value = _uiState.value.copy(busyProviderIds = _uiState.value.busyProviderIds - providerId)
                    showBanner(it.message ?: "Model discovery failed", isError = true)
                }
        }
    }

    fun addManualModel(providerId: String, modelId: String, displayName: String, setDefault: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { repository.addManualModel(providerId, modelId, displayName, setDefault) }
                .onSuccess {
                    showBanner("Model added")
                    onDone()
                }.onFailure {
                    showBanner(it.message ?: "Failed to add model", isError = true)
                }
        }
    }

    fun setModelEnabled(modelDbId: String, enabled: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setModelEnabled(modelDbId, enabled) }
                .onFailure { showBanner(it.message ?: "Failed to update model", isError = true) }
        }
    }

    fun setDefaultModel(modelDbId: String) {
        viewModelScope.launch {
            runCatching {
                repository.setDefaultModel(modelDbId)
                val target = repository.models.value.firstOrNull { it.id == modelDbId }
                if (target != null) {
                    _uiState.value = _uiState.value.copy(
                        selectedProviderId = target.providerId,
                        selectedModelId = target.modelId
                    )
                }
            }.onFailure { showBanner(it.message ?: "Failed to set default model", isError = true) }
        }
    }

    fun deleteModel(modelDbId: String) {
        viewModelScope.launch {
            runCatching { repository.deleteModel(modelDbId) }
                .onFailure { showBanner(it.message ?: "Failed to delete model", isError = true) }
        }
    }

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch {
            val next = transform(settings.value)
            repository.updateSettings(next)
        }
    }

    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }
    fun setLanguage(language: AppLanguage) = updateSettings { it.copy(language = language) }
    fun setEffortLevel(effort: EffortLevel) = updateSettings { it.copy(temperature = effort.temperature) }

    fun updateDisplayName(displayName: String) {
        viewModelScope.launch {
            runCatching { repository.updateDisplayName(displayName) }
                .onSuccess { showBanner("Profile updated") }
                .onFailure { showBanner(it.message ?: "Update failed", isError = true) }
        }
    }

    fun changePassword(currentPassword: String, newPassword: String, onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { repository.changePassword(currentPassword, newPassword) }
                .onSuccess {
                    showBanner("Password changed")
                    onDone()
                }.onFailure {
                    showBanner(it.message ?: "Password change failed", isError = true)
                }
        }
    }

    fun refreshSessions() {
        viewModelScope.launch {
            runCatching { repository.refreshSessions() }
        }
    }

    fun revokeSession(sessionId: String) {
        viewModelScope.launch {
            runCatching { repository.revokeSession(sessionId) }
                .onSuccess { showBanner("Session revoked") }
                .onFailure { showBanner(it.message ?: "Revoke failed", isError = true) }
        }
    }

    fun clearLocalHistory() {
        viewModelScope.launch {
            runCatching {
                repository.clearLocalHistory()
                _uiState.value = _uiState.value.copy(activeConversationId = null)
                showBanner("Local history cleared")
            }
        }
    }
}
