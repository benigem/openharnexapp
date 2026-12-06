package com.example.data.repository

import android.content.Context
import com.example.data.local.AiModelEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ConversationEntity
import com.example.data.local.LocalUserEntity
import com.example.data.local.OpenHarnexDatabase
import com.example.data.local.ProviderEntity
import com.example.data.local.SettingsDataStore
import com.example.data.remote.ApiHttpException
import com.example.data.remote.BackendApiClient
import com.example.data.remote.BackendChatSseEvent
import com.example.data.remote.DirectLlmClient
import com.example.data.remote.DirectProviderRequest
import com.example.data.remote.LlmStreamEvent
import com.example.data.security.AndroidCryptoVault
import com.example.domain.model.AiModel
import com.example.domain.model.ChatMessage
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.Conversation
import com.example.domain.model.MessageAttachment
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import com.example.domain.model.ProviderConfig
import com.example.domain.model.ProviderStatus
import com.example.domain.model.ProviderType
import com.example.domain.model.UserAccount
import com.example.domain.model.UserSession
import com.example.domain.model.UserSettings
import com.example.domain.model.WorkspaceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

sealed class ChatStreamUpdate {
    data class MessagesUpdated(val messages: List<ChatMessage>) : ChatStreamUpdate()
    data class Completed(val conversationTitleUpdated: Boolean) : ChatStreamUpdate()
    data class Stopped(val partialContent: String) : ChatStreamUpdate()
    data class Error(val errorMessage: String) : ChatStreamUpdate()
}

class OpenHarnexRepository(
    context: Context,
    private val db: OpenHarnexDatabase = OpenHarnexDatabase.getInstance(context),
    val settingsStore: SettingsDataStore = SettingsDataStore(context),
    private val vault: AndroidCryptoVault = AndroidCryptoVault(context),
    private val directClient: DirectLlmClient = DirectLlmClient(),
    private val backendClient: BackendApiClient = BackendApiClient()
) {
    private val _currentUser = MutableStateFlow<UserAccount?>(null)
    val currentUser: StateFlow<UserAccount?> = _currentUser.asStateFlow()

    private val _providers = MutableStateFlow<List<ProviderConfig>>(emptyList())
    val providers: StateFlow<List<ProviderConfig>> = _providers.asStateFlow()

    private val _models = MutableStateFlow<List<AiModel>>(emptyList())
    val models: StateFlow<List<AiModel>> = _models.asStateFlow()

    private val _conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val conversations: StateFlow<List<Conversation>> = _conversations.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _sessions = MutableStateFlow<List<UserSession>>(emptyList())
    val sessions: StateFlow<List<UserSession>> = _sessions.asStateFlow()

    val settingsFlow: Flow<UserSettings> = settingsStore.settingsFlow

    suspend fun restoreSession(): UserAccount? {
        val prefs = settingsStore.getAuthPrefs()
        val uid = prefs.userId ?: return null
        return if (prefs.workspaceMode == WorkspaceMode.LOCAL_DIRECT) {
            val user = db.userDao().findById(uid) ?: return null
            val account = UserAccount(user.id, user.email, user.displayName, user.createdAt)
            _currentUser.value = account
            refreshLocalData(account.id)
            account
        } else {
            val token = prefs.accessToken ?: return null
            val baseUrl = prefs.backendBaseUrl
            if (baseUrl.isBlank()) return null
            runCatching {
                val account = executeWithRefresh(baseUrl) { freshToken ->
                    backendClient.getAccount(baseUrl, freshToken)
                }
                _currentUser.value = account
                refreshCloudData()
                account
            }.getOrNull() ?: run {
                // Keep cached display user if temporarily offline
                if (!prefs.email.isNullOrBlank()) {
                    UserAccount(uid, prefs.email, prefs.displayName ?: prefs.email, prefs.createdAt.orEmpty())
                        .also { _currentUser.value = it }
                } else {
                    null
                }
            }
        }
    }

    suspend fun register(
        email: String,
        password: String,
        displayName: String,
        mode: WorkspaceMode,
        backendBaseUrl: String
    ): UserAccount {
        val cleanEmail = email.trim().lowercase()
        val cleanName = displayName.trim().ifBlank { cleanEmail.substringBefore('@') }
        if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(cleanEmail)) {
            throw IllegalArgumentException("Please enter a valid email address.")
        }
        if (password.length < 8) {
            throw IllegalArgumentException("Password must be at least 8 characters.")
        }

        return if (mode == WorkspaceMode.LOCAL_DIRECT) {
            if (db.userDao().findByEmail(cleanEmail) != null) {
                throw IllegalStateException("An account with this email already exists on this device.")
            }
            val now = Instant.now().toString()
            val entity = LocalUserEntity(
                id = UUID.randomUUID().toString(),
                email = cleanEmail,
                passwordHash = vault.hashPassword(password),
                displayName = cleanName,
                createdAt = now
            )
            db.userDao().insert(entity)
            val account = UserAccount(entity.id, entity.email, entity.displayName, entity.createdAt)
            settingsStore.saveAuthSession(
                userId = account.id,
                email = account.email,
                displayName = account.displayName,
                createdAt = account.createdAt,
                workspaceMode = WorkspaceMode.LOCAL_DIRECT,
                backendBaseUrl = backendBaseUrl.trim(),
                accessToken = null,
                refreshToken = null
            )
            val curSettings = settingsStore.getSettings()
            settingsStore.updateSettings(curSettings.copy(workspaceMode = WorkspaceMode.LOCAL_DIRECT, backendBaseUrl = backendBaseUrl.trim()))
            _currentUser.value = account
            refreshLocalData(account.id)
            account
        } else {
            val cleanUrl = backendBaseUrl.trim().trimEnd('/')
            if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
                throw IllegalArgumentException("Backend Server URL must start with http:// or https://")
            }
            val auth = backendClient.register(cleanUrl, cleanEmail, password, cleanName)
            settingsStore.saveAuthSession(
                userId = auth.user.id,
                email = auth.user.email,
                displayName = auth.user.displayName,
                createdAt = auth.user.createdAt,
                workspaceMode = WorkspaceMode.CLOUD_BACKEND,
                backendBaseUrl = cleanUrl,
                accessToken = auth.accessToken,
                refreshToken = auth.refreshToken
            )
            val curSettings = settingsStore.getSettings()
            settingsStore.updateSettings(curSettings.copy(workspaceMode = WorkspaceMode.CLOUD_BACKEND, backendBaseUrl = cleanUrl))
            _currentUser.value = auth.user
            refreshCloudData()
            auth.user
        }
    }

    suspend fun login(
        email: String,
        password: String,
        mode: WorkspaceMode,
        backendBaseUrl: String
    ): UserAccount {
        val cleanEmail = email.trim().lowercase()
        return if (mode == WorkspaceMode.LOCAL_DIRECT) {
            val user = db.userDao().findByEmail(cleanEmail)
                ?: throw IllegalArgumentException("Account not found on this device. Register first.")
            if (!vault.verifyPassword(password, user.passwordHash)) {
                throw IllegalArgumentException("Invalid email or password.")
            }
            val account = UserAccount(user.id, user.email, user.displayName, user.createdAt)
            settingsStore.saveAuthSession(
                userId = account.id,
                email = account.email,
                displayName = account.displayName,
                createdAt = account.createdAt,
                workspaceMode = WorkspaceMode.LOCAL_DIRECT,
                backendBaseUrl = backendBaseUrl.trim(),
                accessToken = null,
                refreshToken = null
            )
            val curSettings = settingsStore.getSettings()
            settingsStore.updateSettings(curSettings.copy(workspaceMode = WorkspaceMode.LOCAL_DIRECT, backendBaseUrl = backendBaseUrl.trim()))
            _currentUser.value = account
            refreshLocalData(account.id)
            account
        } else {
            val cleanUrl = backendBaseUrl.trim().trimEnd('/')
            if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
                throw IllegalArgumentException("Backend Server URL must start with http:// or https://")
            }
            val auth = backendClient.login(cleanUrl, cleanEmail, password)
            settingsStore.saveAuthSession(
                userId = auth.user.id,
                email = auth.user.email,
                displayName = auth.user.displayName,
                createdAt = auth.user.createdAt,
                workspaceMode = WorkspaceMode.CLOUD_BACKEND,
                backendBaseUrl = cleanUrl,
                accessToken = auth.accessToken,
                refreshToken = auth.refreshToken
            )
            val curSettings = settingsStore.getSettings()
            settingsStore.updateSettings(curSettings.copy(workspaceMode = WorkspaceMode.CLOUD_BACKEND, backendBaseUrl = cleanUrl))
            _currentUser.value = auth.user
            refreshCloudData()
            auth.user
        }
    }

    suspend fun logout() {
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND && !prefs.accessToken.isNullOrBlank() && prefs.backendBaseUrl.isNotBlank()) {
            backendClient.logout(prefs.backendBaseUrl, prefs.accessToken)
        }
        settingsStore.clearAuthSession()
        _currentUser.value = null
        _providers.value = emptyList()
        _models.value = emptyList()
        _conversations.value = emptyList()
        _messages.value = emptyList()
        _sessions.value = emptyList()
    }

    suspend fun updateDisplayName(displayName: String): UserAccount {
        val user = _currentUser.value ?: throw IllegalStateException("Not signed in")
        val clean = displayName.trim()
        require(clean.isNotEmpty()) { "Display name cannot be empty." }
        val prefs = settingsStore.getAuthPrefs()
        val updated = if (prefs.workspaceMode == WorkspaceMode.LOCAL_DIRECT) {
            db.userDao().updateDisplayName(user.id, clean)
            user.copy(displayName = clean)
        } else {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.updateDisplayName(prefs.backendBaseUrl, token, clean)
            }
        }
        settingsStore.updateDisplayName(updated.displayName)
        _currentUser.value = updated
        return updated
    }

    suspend fun changePassword(currentPassword: String, newPassword: String) {
        val user = _currentUser.value ?: throw IllegalStateException("Not signed in")
        require(newPassword.length >= 8) { "Password must be at least 8 characters." }
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.LOCAL_DIRECT) {
            val entity = db.userDao().findById(user.id) ?: throw IllegalStateException("User not found")
            if (!vault.verifyPassword(currentPassword, entity.passwordHash)) {
                throw IllegalArgumentException("Current password is incorrect.")
            }
            db.userDao().updatePassword(user.id, vault.hashPassword(newPassword))
        } else {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.changePassword(prefs.backendBaseUrl, token, currentPassword, newPassword)
            }
        }
    }

    suspend fun refreshSessions() {
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND && prefs.backendBaseUrl.isNotBlank()) {
            _sessions.value = executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.listSessions(prefs.backendBaseUrl, token)
            }
        } else {
            val user = _currentUser.value
            _sessions.value = if (user != null) {
                listOf(
                    UserSession(
                        id = "local-device-session",
                        deviceName = "This Device (Local Vault)",
                        ipAddress = "127.0.0.1",
                        createdAt = user.createdAt,
                        lastActiveAt = Instant.now().toString(),
                        expiresAt = "Never",
                        isCurrent = true
                    )
                )
            } else {
                emptyList()
            }
        }
    }

    suspend fun revokeSession(sessionId: String) {
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.revokeSession(prefs.backendBaseUrl, token, sessionId)
            }
            refreshSessions()
        }
    }

    suspend fun updateSettings(settings: UserSettings) {
        settingsStore.updateSettings(settings)
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND && prefs.backendBaseUrl.isNotBlank() && !prefs.accessToken.isNullOrBlank()) {
            runCatching {
                executeWithRefresh(prefs.backendBaseUrl) { token ->
                    backendClient.updateSettings(prefs.backendBaseUrl, token, settings)
                }
            }
        }
    }

    suspend fun saveProvider(
        existingId: String?,
        name: String,
        displayName: String,
        providerType: ProviderType,
        baseUrl: String,
        apiKey: String,
        customHeaders: Map<String, String>,
        initialModel: String,
        isEnabled: Boolean
    ): ProviderConfig {
        val user = _currentUser.value ?: throw IllegalStateException("Not signed in")
        val cleanBaseUrl = baseUrl.trim().trimEnd('/')
        require(name.isNotBlank()) { "Provider name is required." }
        require(cleanBaseUrl.startsWith("http://") || cleanBaseUrl.startsWith("https://")) {
            "Base URL must start with http:// or https://"
        }

        val resolvedInitialModels = initialModel.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty {
                if (existingId == null) {
                    com.example.domain.model.BUILT_IN_PROVIDER_PRESETS
                        .firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
                        ?.defaultModels
                        ?: emptyList()
                } else {
                    emptyList()
                }
            }

        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            val saved = if (existingId == null) {
                require(apiKey.isNotBlank()) { "API key is required." }
                backendClient.createProvider(
                    prefs.backendBaseUrl,
                    requireToken(),
                    name.trim(),
                    displayName.trim().ifBlank { name.trim() },
                    providerType,
                    cleanBaseUrl,
                    apiKey.trim(),
                    resolvedInitialModels,
                    isEnabled
                )
            } else {
                backendClient.updateProvider(
                    prefs.backendBaseUrl,
                    requireToken(),
                    existingId,
                    name.trim(),
                    displayName.trim().ifBlank { name.trim() },
                    providerType,
                    cleanBaseUrl,
                    apiKey.trim().takeIf { it.isNotEmpty() },
                    isEnabled
                )
            }
            refreshCloudData()
            return saved
        }

        val now = Instant.now().toString()
        val existing = existingId?.let { db.providerDao().getById(user.id, it) }
        val (ciphertext, iv, hint) = if (apiKey.isNotBlank()) {
            val enc = vault.encrypt(apiKey.trim())
            Triple(enc.ciphertextBase64, enc.ivBase64, enc.hint)
        } else if (existing != null) {
            Triple(existing.apiKeyCiphertext, existing.apiKeyIv, existing.apiKeyHint)
        } else {
            throw IllegalArgumentException("API key is required.")
        }

        val entity = ProviderEntity(
            id = existing?.id ?: UUID.randomUUID().toString(),
            userId = user.id,
            name = name.trim(),
            displayName = displayName.trim().ifBlank { name.trim() },
            providerType = providerType.apiValue,
            baseUrl = cleanBaseUrl,
            apiKeyCiphertext = ciphertext,
            apiKeyIv = iv,
            apiKeyHint = hint,
            customHeadersJson = JSONObject(customHeaders).toString(),
            defaultParamsJson = existing?.defaultParamsJson ?: "{}",
            isEnabled = isEnabled,
            lastStatus = existing?.lastStatus ?: ProviderStatus.UNKNOWN.apiValue,
            lastError = existing?.lastError,
            lastTestedAt = existing?.lastTestedAt,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )
        db.providerDao().upsert(entity)

        if (resolvedInitialModels.isNotEmpty()) {
            val hasDefault = db.modelDao().listAll(user.id).any { it.isDefault }
            resolvedInitialModels.forEachIndexed { idx, mId ->
                if (db.modelDao().findByProviderAndModel(user.id, entity.id, mId) == null) {
                    db.modelDao().upsert(
                        AiModelEntity(
                            id = UUID.randomUUID().toString(),
                            userId = user.id,
                            providerId = entity.id,
                            modelId = mId,
                            displayName = mId,
                            isEnabled = true,
                            isDefault = !hasDefault && idx == 0,
                            supportsStreaming = true,
                            supportsVision = false,
                            supportsTools = true,
                            contextWindow = null,
                            maxOutputTokens = null,
                            source = "MANUAL",
                            updatedAt = now
                        )
                    )
                }
            }
        }

        refreshLocalData(user.id)
        return entity.toDomain()
    }

    suspend fun toggleProviderEnabled(providerId: String, enabled: Boolean) {
        val user = _currentUser.value ?: return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.updateProvider(prefs.backendBaseUrl, token, providerId, null, null, null, null, null, enabled)
            }
            refreshCloudData()
        } else {
            val entity = db.providerDao().getById(user.id, providerId) ?: return
            db.providerDao().upsert(entity.copy(isEnabled = enabled, updatedAt = Instant.now().toString()))
            refreshLocalData(user.id)
        }
    }

    suspend fun deleteProvider(providerId: String) {
        val user = _currentUser.value ?: return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.deleteProvider(prefs.backendBaseUrl, token, providerId)
            }
            refreshCloudData()
        } else {
            db.providerDao().delete(user.id, providerId)
            refreshLocalData(user.id)
        }
    }

    suspend fun testProviderConnection(providerId: String): ConnectionTestResult {
        val user = _currentUser.value ?: throw IllegalStateException("Not signed in")
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            val result = executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.testProvider(prefs.backendBaseUrl, token, providerId)
            }
            refreshCloudData()
            return result
        }

        val entity = db.providerDao().getById(user.id, providerId)
            ?: throw IllegalArgumentException("Provider not found.")
        val apiKey = vault.decrypt(entity.apiKeyCiphertext, entity.apiKeyIv)
        val result = directClient.testConnection(
            DirectProviderRequest(
                providerType = ProviderType.fromApi(entity.providerType),
                baseUrl = entity.baseUrl,
                apiKey = apiKey,
                customHeaders = parseJsonMap(entity.customHeadersJson)
            )
        )
        db.providerDao().updateStatus(
            user.id,
            providerId,
            if (result.ok) ProviderStatus.CONNECTED.apiValue else ProviderStatus.ERROR.apiValue,
            if (result.ok) null else result.message,
            Instant.now().toString()
        )
        refreshLocalData(user.id)
        return result
    }

    suspend fun discoverProviderModels(providerId: String): List<AiModel> {
        val user = _currentUser.value ?: throw IllegalStateException("Not signed in")
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            val discovered = executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.discoverModels(prefs.backendBaseUrl, token, providerId)
            }
            refreshCloudData()
            return discovered
        }

        val entity = db.providerDao().getById(user.id, providerId)
            ?: throw IllegalArgumentException("Provider not found.")
        val apiKey = vault.decrypt(entity.apiKeyCiphertext, entity.apiKeyIv)
        val req = DirectProviderRequest(
            providerType = ProviderType.fromApi(entity.providerType),
            baseUrl = entity.baseUrl,
            apiKey = apiKey,
            customHeaders = parseJsonMap(entity.customHeadersJson)
        )
        try {
            val discovered = directClient.discoverModels(req)
            val now = Instant.now().toString()
            val hasDefault = db.modelDao().listAll(user.id).any { it.isDefault }
            discovered.forEachIndexed { idx, d ->
                val existing = db.modelDao().findByProviderAndModel(user.id, providerId, d.modelId)
                db.modelDao().upsert(
                    AiModelEntity(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        userId = user.id,
                        providerId = providerId,
                        modelId = d.modelId,
                        displayName = d.displayName,
                        isEnabled = existing?.isEnabled ?: true,
                        isDefault = existing?.isDefault ?: (!hasDefault && idx == 0),
                        supportsStreaming = d.supportsStreaming,
                        supportsVision = d.supportsVision,
                        supportsTools = d.supportsTools,
                        contextWindow = d.contextWindow,
                        maxOutputTokens = d.maxOutputTokens,
                        source = "DISCOVERED",
                        updatedAt = now
                    )
                )
            }
            db.providerDao().updateStatus(user.id, providerId, ProviderStatus.CONNECTED.apiValue, null, now)
            refreshLocalData(user.id)
            return _models.value.filter { it.providerId == providerId }
        } catch (t: Throwable) {
            val msg = AndroidCryptoVault.redactSecrets(t.message ?: "Model discovery failed", listOf(apiKey))
            db.providerDao().updateStatus(user.id, providerId, ProviderStatus.ERROR.apiValue, msg, Instant.now().toString())
            refreshLocalData(user.id)
            throw IllegalStateException(msg)
        }
    }

    suspend fun addManualModel(providerId: String, modelId: String, displayName: String, setDefault: Boolean) {
        val user = _currentUser.value ?: return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.addManualModel(
                    prefs.backendBaseUrl,
                    token,
                    providerId,
                    modelId.trim(),
                    displayName.trim().ifBlank { modelId.trim() },
                    setDefault
                )
            }
            refreshCloudData()
            return
        }

        val now = Instant.now().toString()
        if (setDefault) db.modelDao().clearDefaults(user.id)
        val existing = db.modelDao().findByProviderAndModel(user.id, providerId, modelId.trim())
        db.modelDao().upsert(
            AiModelEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                userId = user.id,
                providerId = providerId,
                modelId = modelId.trim(),
                displayName = displayName.trim().ifBlank { modelId.trim() },
                isEnabled = true,
                isDefault = setDefault || existing?.isDefault == true,
                supportsStreaming = true,
                supportsVision = false,
                supportsTools = true,
                contextWindow = existing?.contextWindow,
                maxOutputTokens = existing?.maxOutputTokens,
                source = "MANUAL",
                updatedAt = now
            )
        )
        refreshLocalData(user.id)
    }

    suspend fun setModelEnabled(modelDbId: String, enabled: Boolean) {
        val user = _currentUser.value ?: return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.updateModel(prefs.backendBaseUrl, token, modelDbId, isEnabled = enabled, isDefault = null)
            }
            refreshCloudData()
        } else {
            db.modelDao().setEnabled(user.id, modelDbId, enabled, Instant.now().toString())
            refreshLocalData(user.id)
        }
    }

    suspend fun setDefaultModel(modelDbId: String) {
        val user = _currentUser.value ?: return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.updateModel(prefs.backendBaseUrl, token, modelDbId, isEnabled = true, isDefault = true)
            }
            refreshCloudData()
        } else {
            db.modelDao().clearDefaults(user.id)
            db.modelDao().setDefault(user.id, modelDbId)
            db.modelDao().setEnabled(user.id, modelDbId, true, Instant.now().toString())
            refreshLocalData(user.id)
        }
    }

    suspend fun deleteModel(modelDbId: String) {
        val user = _currentUser.value ?: return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.deleteModel(prefs.backendBaseUrl, token, modelDbId)
            }
            refreshCloudData()
        } else {
            db.modelDao().delete(user.id, modelDbId)
            refreshLocalData(user.id)
        }
    }

    suspend fun searchConversations(query: String): List<Conversation> {
        val user = _currentUser.value ?: return emptyList()
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            val list = executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.listConversations(prefs.backendBaseUrl, token, query.takeIf { it.isNotBlank() })
            }
            if (query.isBlank()) _conversations.value = list
            return list
        }
        val all = db.conversationDao().observeAll(user.id).first().map { it.toDomain() }
        if (query.isBlank()) return all
        val msgMatches = db.messageDao().searchConversationIds(user.id, query).toSet()
        return all.filter {
            it.title.contains(query, ignoreCase = true) || msgMatches.contains(it.id)
        }
    }

    suspend fun createConversation(providerId: String?, modelId: String?): Conversation {
        val user = _currentUser.value ?: throw IllegalStateException("Not signed in")
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            val created = executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.createConversation(prefs.backendBaseUrl, token, "New Chat", providerId, modelId)
            }
            _conversations.value = listOf(created) + _conversations.value
            _messages.value = emptyList()
            return created
        }
        val now = Instant.now().toString()
        val entity = ConversationEntity(
            id = UUID.randomUUID().toString(),
            userId = user.id,
            title = "New Chat",
            isPinned = false,
            defaultProviderId = providerId,
            defaultModelId = modelId,
            systemPrompt = null,
            createdAt = now,
            updatedAt = now
        )
        db.conversationDao().upsert(entity)
        refreshLocalData(user.id)
        _messages.value = emptyList()
        return entity.toDomain()
    }

    suspend fun loadMessages(conversationId: String) {
        val user = _currentUser.value ?: return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            _messages.value = executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.listMessages(prefs.backendBaseUrl, token, conversationId)
            }
        } else {
            _messages.value = db.messageDao().listForConversation(user.id, conversationId).map { it.toDomain() }
        }
    }

    suspend fun renameConversation(conversationId: String, newTitle: String) {
        val user = _currentUser.value ?: return
        val clean = newTitle.trim().take(120)
        if (clean.isEmpty()) return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.updateConversation(prefs.backendBaseUrl, token, conversationId, title = clean)
            }
            refreshCloudData()
        } else {
            db.conversationDao().rename(user.id, conversationId, clean, Instant.now().toString())
            refreshLocalData(user.id)
        }
    }

    suspend fun togglePinConversation(conversationId: String, pinned: Boolean) {
        val user = _currentUser.value ?: return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.updateConversation(prefs.backendBaseUrl, token, conversationId, isPinned = pinned)
            }
            refreshCloudData()
        } else {
            db.conversationDao().setPinned(user.id, conversationId, pinned, Instant.now().toString())
            refreshLocalData(user.id)
        }
    }

    suspend fun deleteConversation(conversationId: String) {
        val user = _currentUser.value ?: return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            executeWithRefresh(prefs.backendBaseUrl) { token ->
                backendClient.deleteConversation(prefs.backendBaseUrl, token, conversationId)
            }
            refreshCloudData()
        } else {
            db.conversationDao().delete(user.id, conversationId)
            refreshLocalData(user.id)
        }
    }

    fun sendMessageAndStream(
        conversationId: String,
        providerId: String,
        modelId: String,
        content: String,
        attachments: List<MessageAttachment>
    ): Flow<ChatStreamUpdate> = channelFlow {
        val user = _currentUser.value ?: run {
            send(ChatStreamUpdate.Error("Please sign in first."))
            return@channelFlow
        }
        val prefs = settingsStore.getAuthPrefs()
        val settings = settingsStore.getSettings()

        if (prefs.workspaceMode == WorkspaceMode.CLOUD_BACKEND) {
            val token = requireToken()
            var streamingMsgId = ""
            var accumulated = ""
            backendClient.streamChat(
                baseUrl = prefs.backendBaseUrl,
                token = token,
                conversationId = conversationId,
                providerId = providerId,
                modelId = modelId,
                content = content,
                attachments = attachments,
                temperature = settings.temperature,
                stream = settings.streamResponses
            ).collect { ev ->
                when (ev) {
                    is BackendChatSseEvent.Started -> {
                        streamingMsgId = ev.assistantMessageId
                        val placeholder = ChatMessage(
                            id = streamingMsgId,
                            conversationId = conversationId,
                            role = MessageRole.ASSISTANT,
                            content = "",
                            providerId = providerId,
                            modelId = modelId,
                            status = MessageStatus.STREAMING
                        )
                        val updated = _messages.value + ev.userMessage + placeholder
                        _messages.value = updated
                        send(ChatStreamUpdate.MessagesUpdated(updated))
                    }
                    is BackendChatSseEvent.Delta -> {
                        accumulated += ev.text
                        val updated = _messages.value.map {
                            if (it.id == streamingMsgId) it.copy(content = accumulated) else it
                        }
                        _messages.value = updated
                        send(ChatStreamUpdate.MessagesUpdated(updated))
                    }
                    is BackendChatSseEvent.Done -> {
                        val updated = _messages.value.map {
                            if (it.id == ev.message.id || it.id == streamingMsgId) ev.message else it
                        }
                        _messages.value = updated
                        refreshCloudData()
                        send(ChatStreamUpdate.MessagesUpdated(updated))
                        send(ChatStreamUpdate.Completed(true))
                    }
                    is BackendChatSseEvent.Stopped -> {
                        val finalMsg = ev.message
                        val updated = if (finalMsg != null) {
                            _messages.value.map { if (it.id == streamingMsgId || it.id == finalMsg.id) finalMsg else it }
                        } else {
                            _messages.value.map {
                                if (it.id == streamingMsgId) it.copy(status = MessageStatus.STOPPED) else it
                            }
                        }
                        _messages.value = updated
                        send(ChatStreamUpdate.MessagesUpdated(updated))
                        send(ChatStreamUpdate.Stopped(accumulated))
                    }
                    is BackendChatSseEvent.Error -> {
                        val finalMsg = ev.message
                        val updated = if (finalMsg != null) {
                            _messages.value.map { if (it.id == streamingMsgId || it.id == finalMsg.id) finalMsg else it }
                        } else {
                            _messages.value.map {
                                if (it.id == streamingMsgId) {
                                    it.copy(status = MessageStatus.ERROR, errorMessage = ev.error)
                                } else {
                                    it
                                }
                            }
                        }
                        _messages.value = updated
                        send(ChatStreamUpdate.MessagesUpdated(updated))
                        send(ChatStreamUpdate.Error(ev.error))
                    }
                }
            }
            return@channelFlow
        }

        // LOCAL_DIRECT mode: real Room persistence + real Keystore decryption + real HTTP/SSE LLM call
        val providerEntity = db.providerDao().getById(user.id, providerId) ?: run {
            send(ChatStreamUpdate.Error("Selected provider was not found."))
            return@channelFlow
        }
        if (!providerEntity.isEnabled) {
            send(ChatStreamUpdate.Error("Selected provider is disabled."))
            return@channelFlow
        }
        val convEntity = db.conversationDao().getById(user.id, conversationId) ?: run {
            send(ChatStreamUpdate.Error("Conversation not found."))
            return@channelFlow
        }

        val existing = db.messageDao().listForConversation(user.id, conversationId)
        val now = Instant.now().toString()
        if (existing.isEmpty() && convEntity.title == "New Chat" && content.isNotBlank()) {
            db.conversationDao().rename(user.id, conversationId, content.replace(Regex("\\s+"), " ").take(48), now)
        }
        db.conversationDao().updateSelectedModel(user.id, conversationId, providerId, modelId, now)

        val userSeq = db.messageDao().nextSequence(conversationId)
        val userEntity = ChatMessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            userId = user.id,
            role = MessageRole.USER.apiValue,
            content = content.trim(),
            attachmentsJson = serializeAttachments(attachments),
            providerId = providerId,
            providerName = providerEntity.displayName,
            modelId = modelId,
            status = MessageStatus.COMPLETED.apiValue,
            errorMessage = null,
            promptTokens = null,
            completionTokens = null,
            totalTokens = null,
            latencyMs = null,
            sequenceNum = userSeq,
            createdAt = now
        )
        db.messageDao().upsert(userEntity)

        val assistantId = UUID.randomUUID().toString()
        val assistantEntity = ChatMessageEntity(
            id = assistantId,
            conversationId = conversationId,
            userId = user.id,
            role = MessageRole.ASSISTANT.apiValue,
            content = "",
            attachmentsJson = "[]",
            providerId = providerId,
            providerName = providerEntity.displayName,
            modelId = modelId,
            status = MessageStatus.STREAMING.apiValue,
            errorMessage = null,
            promptTokens = null,
            completionTokens = null,
            totalTokens = null,
            latencyMs = null,
            sequenceNum = userSeq + 1,
            createdAt = now
        )
        db.messageDao().upsert(assistantEntity)
        _messages.value = db.messageDao().listForConversation(user.id, conversationId).map { it.toDomain() }
        send(ChatStreamUpdate.MessagesUpdated(_messages.value))

        val apiKey = vault.decrypt(providerEntity.apiKeyCiphertext, providerEntity.apiKeyIv)
        val contextWindowMsgs = _messages.value
            .filter { it.status == MessageStatus.COMPLETED || it.status == MessageStatus.STOPPED }
            .filter { it.content.isNotBlank() || it.attachments.isNotEmpty() }
            .takeLast(settings.maxContextMessages)

        val effectiveSystem = (convEntity.systemPrompt ?: settings.defaultSystemPrompt).trim()
        val startMs = System.currentTimeMillis()
        var accumulated = ""
        var promptTokens: Int? = null
        var completionTokens: Int? = null
        var totalTokens: Int? = null
        var streamError: String? = null
        var completedNormally = false

        try {
            directClient.streamChat(
                provider = DirectProviderRequest(
                    providerType = ProviderType.fromApi(providerEntity.providerType),
                    baseUrl = providerEntity.baseUrl,
                    apiKey = apiKey,
                    customHeaders = parseJsonMap(providerEntity.customHeadersJson)
                ),
                modelId = modelId,
                history = contextWindowMsgs,
                systemPrompt = effectiveSystem,
                temperature = settings.temperature,
                stream = settings.streamResponses
            ).collect { ev ->
                when (ev) {
                    is LlmStreamEvent.Delta -> {
                        accumulated += ev.text
                        val updated = _messages.value.map {
                            if (it.id == assistantId) it.copy(content = accumulated) else it
                        }
                        _messages.value = updated
                        send(ChatStreamUpdate.MessagesUpdated(updated))
                    }
                    is LlmStreamEvent.Usage -> {
                        promptTokens = ev.promptTokens ?: promptTokens
                        completionTokens = ev.completionTokens ?: completionTokens
                        totalTokens = ev.totalTokens ?: totalTokens ?: run {
                            if (promptTokens != null && completionTokens != null) {
                                promptTokens!! + completionTokens!!
                            } else null
                        }
                    }
                    is LlmStreamEvent.Completed -> {
                        completedNormally = true
                    }
                    is LlmStreamEvent.Failed -> {
                        streamError = ev.message
                    }
                }
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) {
                val stoppedEntity = assistantEntity.copy(
                    content = accumulated,
                    status = MessageStatus.STOPPED.apiValue,
                    promptTokens = promptTokens,
                    completionTokens = completionTokens,
                    totalTokens = totalTokens,
                    latencyMs = System.currentTimeMillis() - startMs
                )
                db.messageDao().update(stoppedEntity)
                _messages.value = db.messageDao().listForConversation(user.id, conversationId).map { it.toDomain() }
                refreshLocalData(user.id)
                throw t
            }
            streamError = AndroidCryptoVault.redactSecrets(t.message ?: "Streaming failed", listOf(apiKey))
        }

        val latency = System.currentTimeMillis() - startMs
        if (streamError != null) {
            val failedEntity = assistantEntity.copy(
                content = accumulated,
                status = MessageStatus.ERROR.apiValue,
                errorMessage = streamError,
                promptTokens = promptTokens,
                completionTokens = completionTokens,
                totalTokens = totalTokens,
                latencyMs = latency
            )
            db.messageDao().update(failedEntity)
            db.providerDao().updateStatus(
                user.id,
                providerId,
                ProviderStatus.ERROR.apiValue,
                streamError,
                Instant.now().toString()
            )
            _messages.value = db.messageDao().listForConversation(user.id, conversationId).map { it.toDomain() }
            refreshLocalData(user.id)
            send(ChatStreamUpdate.MessagesUpdated(_messages.value))
            send(ChatStreamUpdate.Error(streamError!!))
        } else if (completedNormally) {
            val doneEntity = assistantEntity.copy(
                content = accumulated,
                status = MessageStatus.COMPLETED.apiValue,
                promptTokens = promptTokens,
                completionTokens = completionTokens,
                totalTokens = totalTokens,
                latencyMs = latency
            )
            db.messageDao().update(doneEntity)
            db.providerDao().updateStatus(
                user.id,
                providerId,
                ProviderStatus.CONNECTED.apiValue,
                null,
                Instant.now().toString()
            )
            _messages.value = db.messageDao().listForConversation(user.id, conversationId).map { it.toDomain() }
            refreshLocalData(user.id)
            send(ChatStreamUpdate.MessagesUpdated(_messages.value))
            send(ChatStreamUpdate.Completed(true))
        }
    }

    suspend fun clearLocalHistory() {
        val user = _currentUser.value ?: return
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.workspaceMode == WorkspaceMode.LOCAL_DIRECT) {
            db.messageDao().deleteAllForUser(user.id)
            val convs = db.conversationDao().observeAll(user.id).first()
            convs.forEach { db.conversationDao().delete(user.id, it.id) }
            _messages.value = emptyList()
            refreshLocalData(user.id)
        }
    }

    private suspend fun refreshLocalData(userId: String) {
        val provEntities = db.providerDao().listAll(userId)
        val provNameMap = provEntities.associate { it.id to it.displayName }
        _providers.value = provEntities.map { it.toDomain() }
        _models.value = db.modelDao().listAll(userId).map { it.toDomain(provNameMap[it.providerId] ?: "Provider") }
        _conversations.value = db.conversationDao().observeAll(userId).first().map { it.toDomain() }
    }

    private suspend fun refreshCloudData() {
        val prefs = settingsStore.getAuthPrefs()
        if (prefs.backendBaseUrl.isBlank()) return
        executeWithRefresh(prefs.backendBaseUrl) { token ->
            _providers.value = backendClient.listProviders(prefs.backendBaseUrl, token)
            _models.value = backendClient.listModels(prefs.backendBaseUrl, token)
            _conversations.value = backendClient.listConversations(prefs.backendBaseUrl, token)
        }
    }

    private suspend fun requireToken(): String {
        return settingsStore.getAuthPrefs().accessToken
            ?: throw IllegalStateException("Session expired. Please sign in again.")
    }

    private suspend fun <T> executeWithRefresh(baseUrl: String, block: suspend (String) -> T): T {
        val prefs = settingsStore.getAuthPrefs()
        val token = prefs.accessToken ?: throw IllegalStateException("Not authenticated")
        return try {
            block(token)
        } catch (e: ApiHttpException) {
            if (e.statusCode != 401 || prefs.refreshToken.isNullOrBlank()) throw e
            val refreshed = backendClient.refresh(baseUrl, prefs.refreshToken)
            settingsStore.saveAuthSession(
                userId = refreshed.user.id,
                email = refreshed.user.email,
                displayName = refreshed.user.displayName,
                createdAt = refreshed.user.createdAt,
                workspaceMode = WorkspaceMode.CLOUD_BACKEND,
                backendBaseUrl = baseUrl,
                accessToken = refreshed.accessToken,
                refreshToken = refreshed.refreshToken
            )
            block(refreshed.accessToken)
        }
    }

    private fun ProviderEntity.toDomain(): ProviderConfig = ProviderConfig(
        id = id,
        name = name,
        displayName = displayName,
        providerType = ProviderType.fromApi(providerType),
        baseUrl = baseUrl,
        apiKeyHint = apiKeyHint,
        customHeaders = parseJsonMap(customHeadersJson),
        defaultParams = parseJsonMap(defaultParamsJson),
        isEnabled = isEnabled,
        lastStatus = ProviderStatus.fromApi(lastStatus),
        lastError = lastError,
        lastTestedAt = lastTestedAt
    )

    private fun AiModelEntity.toDomain(providerName: String): AiModel = AiModel(
        id = id,
        providerId = providerId,
        providerName = providerName,
        modelId = modelId,
        displayName = displayName,
        isEnabled = isEnabled,
        isDefault = isDefault,
        supportsStreaming = supportsStreaming,
        supportsVision = supportsVision,
        supportsTools = supportsTools,
        contextWindow = contextWindow,
        maxOutputTokens = maxOutputTokens,
        source = source
    )

    private fun ConversationEntity.toDomain(): Conversation = Conversation(
        id = id,
        title = title,
        isPinned = isPinned,
        defaultProviderId = defaultProviderId,
        defaultModelId = defaultModelId,
        systemPrompt = systemPrompt,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun ChatMessageEntity.toDomain(): ChatMessage = ChatMessage(
        id = id,
        conversationId = conversationId,
        role = MessageRole.fromApi(role),
        content = content,
        attachments = deserializeAttachments(attachmentsJson),
        providerId = providerId,
        providerName = providerName,
        modelId = modelId,
        status = MessageStatus.fromApi(status),
        errorMessage = errorMessage,
        promptTokens = promptTokens,
        completionTokens = completionTokens,
        totalTokens = totalTokens,
        latencyMs = latencyMs,
        sequenceNum = sequenceNum,
        createdAt = createdAt
    )

    private fun parseJsonMap(raw: String): Map<String, String> = runCatching {
        val obj = JSONObject(raw)
        buildMap {
            obj.keys().forEach { k -> put(k, obj.optString(k)) }
        }
    }.getOrDefault(emptyMap())

    private fun serializeAttachments(list: List<MessageAttachment>): String {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject()
                    .put("name", a.name)
                    .put("mimeType", a.mimeType)
                    .put("textContent", a.textContent)
                    .put("sizeBytes", a.sizeBytes)
            )
        }
        return arr.toString()
    }

    private fun deserializeAttachments(raw: String): List<MessageAttachment> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    MessageAttachment(
                        name = o.optString("name"),
                        mimeType = o.optString("mimeType"),
                        textContent = o.optString("textContent"),
                        sizeBytes = o.optLong("sizeBytes")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}
