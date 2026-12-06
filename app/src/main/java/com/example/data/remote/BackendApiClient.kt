package com.example.data.remote

import android.os.Build
import com.example.domain.model.AiModel
import com.example.domain.model.AppLanguage
import com.example.domain.model.ChatMessage
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.Conversation
import com.example.domain.model.MessageAttachment
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import com.example.domain.model.ProviderConfig
import com.example.domain.model.ProviderStatus
import com.example.domain.model.ProviderType
import com.example.domain.model.ThemeMode
import com.example.domain.model.UserAccount
import com.example.domain.model.UserSession
import com.example.domain.model.UserSettings
import com.example.domain.model.WorkspaceMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class BackendAuthResponse(
    val accessToken: String,
    val refreshToken: String,
    val user: UserAccount,
    val sessionId: String
)

sealed class BackendChatSseEvent {
    data class Started(val userMessage: ChatMessage, val assistantMessageId: String) : BackendChatSseEvent()
    data class Delta(val text: String) : BackendChatSseEvent()
    data class Done(val message: ChatMessage) : BackendChatSseEvent()
    data class Stopped(val message: ChatMessage?) : BackendChatSseEvent()
    data class Error(val error: String, val message: ChatMessage?) : BackendChatSseEvent()
}

class BackendApiClient(
    baseClient: OkHttpClient = OkHttpClient()
) {
    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android Device" }

    private fun normalizeBase(baseUrl: String): String = baseUrl.trim().trimEnd('/')

    suspend fun healthCheck(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBase(baseUrl)}/health").get().build()
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun register(baseUrl: String, email: String, password: String, displayName: String): BackendAuthResponse =
        postAuth("${normalizeBase(baseUrl)}/api/v1/auth/register", JSONObject().apply {
            put("email", email)
            put("password", password)
            put("displayName", displayName)
            put("deviceName", deviceLabel)
        })

    suspend fun login(baseUrl: String, email: String, password: String): BackendAuthResponse =
        postAuth("${normalizeBase(baseUrl)}/api/v1/auth/login", JSONObject().apply {
            put("email", email)
            put("password", password)
            put("deviceName", deviceLabel)
        })

    suspend fun refresh(baseUrl: String, refreshToken: String): BackendAuthResponse =
        postAuth("${normalizeBase(baseUrl)}/api/v1/auth/refresh", JSONObject().apply {
            put("refreshToken", refreshToken)
        })

    suspend fun logout(baseUrl: String, accessToken: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${normalizeBase(baseUrl)}/api/v1/auth/logout")
            .header("Authorization", "Bearer $accessToken")
            .post("{}".toRequestBody(jsonMedia))
            .build()
        runCatching { client.newCall(req).execute().close() }
    }

    suspend fun getAccount(baseUrl: String, token: String): UserAccount = withContext(Dispatchers.IO) {
        val obj = executeJson(baseUrl, "/api/v1/account", "GET", token, null)
        parseUser(obj)
    }

    suspend fun updateDisplayName(baseUrl: String, token: String, displayName: String): UserAccount = withContext(Dispatchers.IO) {
        val obj = executeJson(baseUrl, "/api/v1/account", "PATCH", token, JSONObject().put("displayName", displayName))
        parseUser(obj)
    }

    suspend fun changePassword(baseUrl: String, token: String, currentPassword: String, newPassword: String) =
        withContext(Dispatchers.IO) {
            executeJson(
                baseUrl,
                "/api/v1/account/password",
                "POST",
                token,
                JSONObject().put("currentPassword", currentPassword).put("newPassword", newPassword)
            )
            Unit
        }

    suspend fun listSessions(baseUrl: String, token: String): List<UserSession> = withContext(Dispatchers.IO) {
        val obj = executeJson(baseUrl, "/api/v1/sessions", "GET", token, null)
        val arr = obj.optJSONArray("sessions") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                add(
                    UserSession(
                        id = s.optString("id"),
                        deviceName = s.optString("deviceName"),
                        ipAddress = s.optString("ipAddress"),
                        createdAt = s.optString("createdAt"),
                        lastActiveAt = s.optString("lastActiveAt"),
                        expiresAt = s.optString("expiresAt"),
                        isCurrent = s.optBoolean("isCurrent")
                    )
                )
            }
        }
    }

    suspend fun revokeSession(baseUrl: String, token: String, sessionId: String) = withContext(Dispatchers.IO) {
        executeJson(baseUrl, "/api/v1/sessions/$sessionId", "DELETE", token, null)
        Unit
    }

    suspend fun getSettings(baseUrl: String, token: String): UserSettings = withContext(Dispatchers.IO) {
        val obj = executeJson(baseUrl, "/api/v1/settings", "GET", token, null)
        parseSettings(obj, baseUrl)
    }

    suspend fun updateSettings(baseUrl: String, token: String, settings: UserSettings): UserSettings =
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("themeMode", settings.themeMode.apiValue)
                .put("language", settings.language.code)
                .put("defaultSystemPrompt", settings.defaultSystemPrompt)
                .put("temperature", settings.temperature.toDouble())
                .put("maxContextMessages", settings.maxContextMessages)
                .put("streamResponses", settings.streamResponses)
            val obj = executeJson(baseUrl, "/api/v1/settings", "PATCH", token, payload)
            parseSettings(obj, baseUrl)
        }

    suspend fun listProviders(baseUrl: String, token: String): List<ProviderConfig> = withContext(Dispatchers.IO) {
        val obj = executeJson(baseUrl, "/api/v1/providers", "GET", token, null)
        val arr = obj.optJSONArray("providers") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(parseProvider(it)) }
            }
        }
    }

    suspend fun createProvider(
        baseUrl: String,
        token: String,
        name: String,
        displayName: String,
        providerType: ProviderType,
        providerBaseUrl: String,
        apiKey: String,
        initialModels: List<String>,
        isEnabled: Boolean
    ): ProviderConfig = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("name", name)
            .put("displayName", displayName)
            .put("providerType", providerType.apiValue)
            .put("baseUrl", providerBaseUrl)
            .put("apiKey", apiKey)
            .put("isEnabled", isEnabled)
            .put("initialModels", JSONArray(initialModels))
        val obj = executeJson(baseUrl, "/api/v1/providers", "POST", token, body)
        parseProvider(obj.getJSONObject("provider"))
    }

    suspend fun updateProvider(
        baseUrl: String,
        token: String,
        providerId: String,
        name: String?,
        displayName: String?,
        providerType: ProviderType?,
        providerBaseUrl: String?,
        apiKey: String?,
        isEnabled: Boolean?
    ): ProviderConfig = withContext(Dispatchers.IO) {
        val body = JSONObject()
        if (name != null) body.put("name", name)
        if (displayName != null) body.put("displayName", displayName)
        if (providerType != null) body.put("providerType", providerType.apiValue)
        if (providerBaseUrl != null) body.put("baseUrl", providerBaseUrl)
        if (!apiKey.isNullOrBlank()) body.put("apiKey", apiKey)
        if (isEnabled != null) body.put("isEnabled", isEnabled)
        val obj = executeJson(baseUrl, "/api/v1/providers/$providerId", "PATCH", token, body)
        parseProvider(obj.getJSONObject("provider"))
    }

    suspend fun deleteProvider(baseUrl: String, token: String, providerId: String) = withContext(Dispatchers.IO) {
        executeJson(baseUrl, "/api/v1/providers/$providerId", "DELETE", token, null)
        Unit
    }

    suspend fun testProvider(baseUrl: String, token: String, providerId: String): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val obj = executeJson(baseUrl, "/api/v1/providers/$providerId/test", "POST", token, JSONObject())
            ConnectionTestResult(
                ok = obj.optBoolean("ok"),
                latencyMs = obj.optLong("latencyMs"),
                message = obj.optString("message"),
                discoveredCount = obj.optInt("discoveredCount")
            )
        }

    suspend fun discoverModels(baseUrl: String, token: String, providerId: String): List<AiModel> =
        withContext(Dispatchers.IO) {
            val obj = executeJson(baseUrl, "/api/v1/providers/$providerId/discover", "POST", token, JSONObject())
            val arr = obj.optJSONArray("models") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(parseModel(it)) }
                }
            }
        }

    suspend fun listModels(baseUrl: String, token: String): List<AiModel> = withContext(Dispatchers.IO) {
        val obj = executeJson(baseUrl, "/api/v1/models", "GET", token, null)
        val arr = obj.optJSONArray("models") ?: JSONArray()
        buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(parseModel(it)) }
            }
        }
    }

    suspend fun addManualModel(
        baseUrl: String,
        token: String,
        providerId: String,
        modelId: String,
        displayName: String,
        isDefault: Boolean
    ): AiModel = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("providerId", providerId)
            .put("modelId", modelId)
            .put("displayName", displayName)
            .put("isDefault", isDefault)
        val obj = executeJson(baseUrl, "/api/v1/models", "POST", token, body)
        parseModel(obj.getJSONObject("model"))
    }

    suspend fun updateModel(
        baseUrl: String,
        token: String,
        id: String,
        isEnabled: Boolean?,
        isDefault: Boolean?
    ): AiModel = withContext(Dispatchers.IO) {
        val body = JSONObject()
        if (isEnabled != null) body.put("isEnabled", isEnabled)
        if (isDefault != null) body.put("isDefault", isDefault)
        val obj = executeJson(baseUrl, "/api/v1/models/$id", "PATCH", token, body)
        parseModel(obj.getJSONObject("model"))
    }

    suspend fun deleteModel(baseUrl: String, token: String, id: String) = withContext(Dispatchers.IO) {
        executeJson(baseUrl, "/api/v1/models/$id", "DELETE", token, null)
        Unit
    }

    suspend fun listConversations(baseUrl: String, token: String, search: String? = null): List<Conversation> =
        withContext(Dispatchers.IO) {
            val query = if (!search.isNullOrBlank()) "?q=${java.net.URLEncoder.encode(search, "UTF-8")}" else ""
            val obj = executeJson(baseUrl, "/api/v1/conversations$query", "GET", token, null)
            val arr = obj.optJSONArray("conversations") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(parseConversation(it)) }
                }
            }
        }

    suspend fun createConversation(
        baseUrl: String,
        token: String,
        title: String,
        providerId: String?,
        modelId: String?
    ): Conversation = withContext(Dispatchers.IO) {
        val body = JSONObject().put("title", title)
        if (providerId != null) body.put("defaultProviderId", providerId)
        if (modelId != null) body.put("defaultModelId", modelId)
        val obj = executeJson(baseUrl, "/api/v1/conversations", "POST", token, body)
        parseConversation(obj.getJSONObject("conversation"))
    }

    suspend fun updateConversation(
        baseUrl: String,
        token: String,
        conversationId: String,
        title: String? = null,
        isPinned: Boolean? = null,
        providerId: String? = null,
        modelId: String? = null
    ): Conversation = withContext(Dispatchers.IO) {
        val body = JSONObject()
        if (title != null) body.put("title", title)
        if (isPinned != null) body.put("isPinned", isPinned)
        if (providerId != null) body.put("defaultProviderId", providerId)
        if (modelId != null) body.put("defaultModelId", modelId)
        val obj = executeJson(baseUrl, "/api/v1/conversations/$conversationId", "PATCH", token, body)
        parseConversation(obj.getJSONObject("conversation"))
    }

    suspend fun deleteConversation(baseUrl: String, token: String, conversationId: String) =
        withContext(Dispatchers.IO) {
            executeJson(baseUrl, "/api/v1/conversations/$conversationId", "DELETE", token, null)
            Unit
        }

    suspend fun listMessages(baseUrl: String, token: String, conversationId: String): List<ChatMessage> =
        withContext(Dispatchers.IO) {
            val obj = executeJson(baseUrl, "/api/v1/conversations/$conversationId/messages", "GET", token, null)
            val arr = obj.optJSONArray("messages") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(parseMessage(it)) }
                }
            }
        }

    fun streamChat(
        baseUrl: String,
        token: String,
        conversationId: String,
        providerId: String,
        modelId: String,
        content: String,
        attachments: List<MessageAttachment>,
        temperature: Float,
        stream: Boolean
    ): Flow<BackendChatSseEvent> = callbackFlow {
        val attArray = JSONArray()
        for (a in attachments) {
            attArray.put(
                JSONObject()
                    .put("name", a.name)
                    .put("mimeType", a.mimeType)
                    .put("textContent", a.textContent)
                    .put("sizeBytes", a.sizeBytes)
            )
        }
        val body = JSONObject()
            .put("providerId", providerId)
            .put("modelId", modelId)
            .put("content", content)
            .put("attachments", attArray)
            .put("temperature", temperature.toDouble())
            .put("stream", stream)

        val req = Request.Builder()
            .url("${normalizeBase(baseUrl)}/api/v1/conversations/$conversationId/chat/stream")
            .header("Authorization", "Bearer $token")
            .header("Accept", "text/event-stream")
            .post(body.toString().toRequestBody(jsonMedia))
            .build()

        val call = client.newCall(req)
        val thread = Thread {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val errRaw = response.body?.string().orEmpty()
                        val msg = runCatching { JSONObject(errRaw).optString("error") }.getOrNull()
                            ?.ifBlank { null } ?: "HTTP ${response.code}"
                        trySend(BackendChatSseEvent.Error(msg, null))
                        close()
                        return@use
                    }
                    val source = response.body?.source()
                    if (source == null) {
                        trySend(BackendChatSseEvent.Error("Empty stream from backend", null))
                        close()
                        return@use
                    }
                    var currentEvent = ""
                    while (!source.exhausted()) {
                        if (call.isCanceled()) break
                        val line = source.readUtf8Line() ?: break
                        if (line.startsWith("event:")) {
                            currentEvent = line.removePrefix("event:").trim()
                        } else if (line.startsWith("data:")) {
                            val dataStr = line.removePrefix("data:").trim()
                            val json = runCatching { JSONObject(dataStr) }.getOrNull() ?: continue
                            when (currentEvent) {
                                "start" -> {
                                    val userMsg = parseMessage(json.getJSONObject("userMessage"))
                                    val assistantId = json.optString("assistantMessageId")
                                    trySend(BackendChatSseEvent.Started(userMsg, assistantId))
                                }
                                "delta" -> {
                                    trySend(BackendChatSseEvent.Delta(json.optString("text")))
                                }
                                "done" -> {
                                    trySend(BackendChatSseEvent.Done(parseMessage(json.getJSONObject("message"))))
                                }
                                "stopped" -> {
                                    val msgObj = json.optJSONObject("message")?.let(::parseMessage)
                                    trySend(BackendChatSseEvent.Stopped(msgObj))
                                }
                                "error" -> {
                                    val errMsg = json.optString("error").ifBlank { "Streaming error" }
                                    val msgObj = json.optJSONObject("message")?.let(::parseMessage)
                                    trySend(BackendChatSseEvent.Error(errMsg, msgObj))
                                }
                            }
                        }
                    }
                    close()
                }
            } catch (t: Throwable) {
                if (!call.isCanceled()) {
                    trySend(BackendChatSseEvent.Error(t.message ?: "Network error", null))
                }
                close()
            }
        }
        thread.isDaemon = true
        thread.start()
        awaitClose { call.cancel() }
    }

    private suspend fun postAuth(url: String, body: JSONObject): BackendAuthResponse = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("X-Device-Name", deviceLabel)
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        client.newCall(req).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val err = runCatching { JSONObject(raw).optString("error") }.getOrNull()?.ifBlank { null }
                    ?: "HTTP ${res.code}"
                throw IOException(err)
            }
            val obj = JSONObject(raw)
            BackendAuthResponse(
                accessToken = obj.getString("accessToken"),
                refreshToken = obj.getString("refreshToken"),
                user = parseUser(obj.getJSONObject("user")),
                sessionId = obj.optString("sessionId")
            )
        }
    }

    private fun executeJson(
        baseUrl: String,
        path: String,
        method: String,
        token: String,
        body: JSONObject?
    ): JSONObject {
        val builder = Request.Builder()
            .url("${normalizeBase(baseUrl)}$path")
            .header("Authorization", "Bearer $token")
            .header("X-Device-Name", deviceLabel)

        val requestBody = body?.toString()?.toRequestBody(jsonMedia)
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete(requestBody)
            "POST" -> builder.post(requestBody ?: "{}".toRequestBody(jsonMedia))
            "PATCH" -> builder.patch(requestBody ?: "{}".toRequestBody(jsonMedia))
        }
        client.newCall(builder.build()).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val err = runCatching { JSONObject(raw).optString("error") }.getOrNull()?.ifBlank { null }
                    ?: "HTTP ${res.code}"
                throw ApiHttpException(res.code, err)
            }
            return if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }
    }

    private fun parseUser(obj: JSONObject): UserAccount = UserAccount(
        id = obj.optString("id"),
        email = obj.optString("email"),
        displayName = obj.optString("displayName"),
        createdAt = obj.optString("createdAt")
    )

    private fun parseSettings(obj: JSONObject, baseUrl: String): UserSettings = UserSettings(
        themeMode = ThemeMode.fromApi(obj.optString("themeMode", "SYSTEM")),
        language = AppLanguage.fromCode(obj.optString("language", "en")),
        defaultSystemPrompt = obj.optString("defaultSystemPrompt", ""),
        temperature = obj.optDouble("temperature", 0.7).toFloat(),
        maxContextMessages = obj.optInt("maxContextMessages", 24),
        streamResponses = obj.optBoolean("streamResponses", true),
        backendBaseUrl = baseUrl,
        workspaceMode = WorkspaceMode.CLOUD_BACKEND
    )

    private fun parseProvider(obj: JSONObject): ProviderConfig {
        val headersObj = obj.optJSONObject("customHeaders")
        val headers = buildMap {
            if (headersObj != null) {
                headersObj.keys().forEach { k -> put(k, headersObj.optString(k)) }
            }
        }
        return ProviderConfig(
            id = obj.optString("id"),
            name = obj.optString("name"),
            displayName = obj.optString("displayName"),
            providerType = ProviderType.fromApi(obj.optString("providerType")),
            baseUrl = obj.optString("baseUrl"),
            apiKeyHint = obj.optString("apiKeyHint"),
            customHeaders = headers,
            isEnabled = obj.optBoolean("isEnabled", true),
            lastStatus = ProviderStatus.fromApi(obj.optString("lastStatus")),
            lastError = obj.optString("lastError").takeIf { it.isNotBlank() && it != "null" },
            lastTestedAt = obj.optString("lastTestedAt").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private fun parseModel(obj: JSONObject): AiModel = AiModel(
        id = obj.optString("id"),
        providerId = obj.optString("providerId"),
        providerName = obj.optString("providerName").ifBlank { "Provider" },
        modelId = obj.optString("modelId"),
        displayName = obj.optString("displayName"),
        isEnabled = obj.optBoolean("isEnabled", true),
        isDefault = obj.optBoolean("isDefault", false),
        supportsStreaming = obj.optBoolean("supportsStreaming", true),
        supportsVision = obj.optBoolean("supportsVision", false),
        supportsTools = obj.optBoolean("supportsTools", false),
        contextWindow = obj.optInt("contextWindow").takeIf { obj.has("contextWindow") && !obj.isNull("contextWindow") },
        maxOutputTokens = obj.optInt("maxOutputTokens").takeIf { obj.has("maxOutputTokens") && !obj.isNull("maxOutputTokens") },
        source = obj.optString("source", "MANUAL")
    )

    private fun parseConversation(obj: JSONObject): Conversation = Conversation(
        id = obj.optString("id"),
        title = obj.optString("title"),
        isPinned = obj.optBoolean("isPinned", false),
        defaultProviderId = obj.optString("defaultProviderId").takeIf { it.isNotBlank() && it != "null" },
        defaultModelId = obj.optString("defaultModelId").takeIf { it.isNotBlank() && it != "null" },
        systemPrompt = obj.optString("systemPrompt").takeIf { it.isNotBlank() && it != "null" },
        createdAt = obj.optString("createdAt"),
        updatedAt = obj.optString("updatedAt")
    )

    private fun parseMessage(obj: JSONObject): ChatMessage {
        val attArr = obj.optJSONArray("attachments") ?: JSONArray()
        val attachments = buildList {
            for (i in 0 until attArr.length()) {
                val a = attArr.optJSONObject(i) ?: continue
                add(
                    MessageAttachment(
                        name = a.optString("name"),
                        mimeType = a.optString("mimeType"),
                        textContent = a.optString("textContent"),
                        sizeBytes = a.optLong("sizeBytes")
                    )
                )
            }
        }
        return ChatMessage(
            id = obj.optString("id"),
            conversationId = obj.optString("conversationId"),
            role = MessageRole.fromApi(obj.optString("role")),
            content = obj.optString("content"),
            attachments = attachments,
            providerId = obj.optString("providerId").takeIf { it.isNotBlank() && it != "null" },
            providerName = obj.optString("providerName").takeIf { it.isNotBlank() && it != "null" },
            modelId = obj.optString("modelId").takeIf { it.isNotBlank() && it != "null" },
            status = MessageStatus.fromApi(obj.optString("status")),
            errorMessage = obj.optString("errorMessage").takeIf { it.isNotBlank() && it != "null" },
            promptTokens = obj.optInt("promptTokens").takeIf { obj.has("promptTokens") && !obj.isNull("promptTokens") },
            completionTokens = obj.optInt("completionTokens").takeIf { obj.has("completionTokens") && !obj.isNull("completionTokens") },
            totalTokens = obj.optInt("totalTokens").takeIf { obj.has("totalTokens") && !obj.isNull("totalTokens") },
            latencyMs = obj.optLong("latencyMs").takeIf { obj.has("latencyMs") && !obj.isNull("latencyMs") },
            sequenceNum = obj.optInt("sequenceNum"),
            createdAt = obj.optString("createdAt")
        )
    }
}

class ApiHttpException(val statusCode: Int, message: String) : IOException(message)
