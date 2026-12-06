package com.example.data.remote

import com.example.data.security.AndroidCryptoVault
import com.example.domain.model.ChatMessage
import com.example.domain.model.ConnectionTestResult
import com.example.domain.model.DiscoveredModelInfo
import com.example.domain.model.MessageAttachment
import com.example.domain.model.MessageRole
import com.example.domain.model.ProviderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed class LlmStreamEvent {
    data class Delta(val text: String) : LlmStreamEvent()
    data class Usage(val promptTokens: Int?, val completionTokens: Int?, val totalTokens: Int?) : LlmStreamEvent()
    data object Completed : LlmStreamEvent()
    data class Failed(val message: String) : LlmStreamEvent()
}

data class DirectProviderRequest(
    val providerType: ProviderType,
    val baseUrl: String,
    val apiKey: String,
    val customHeaders: Map<String, String> = emptyMap(),
    val defaultParams: Map<String, String> = emptyMap()
)

class DirectLlmClient(
    baseClient: OkHttpClient = OkHttpClient()
) {
    private val httpClient: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun testConnection(provider: DirectProviderRequest): ConnectionTestResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val models = discoverModels(provider)
            ConnectionTestResult(
                ok = true,
                latencyMs = System.currentTimeMillis() - start,
                message = "Connected (${models.size} models available)",
                discoveredCount = models.size
            )
        } catch (t: Throwable) {
            ConnectionTestResult(
                ok = false,
                latencyMs = System.currentTimeMillis() - start,
                message = AndroidCryptoVault.redactSecrets(
                    t.message ?: "Connection failed",
                    listOf(provider.apiKey)
                ),
                discoveredCount = 0
            )
        }
    }

    suspend fun discoverModels(provider: DirectProviderRequest): List<DiscoveredModelInfo> = withContext(Dispatchers.IO) {
        val url = when (provider.providerType) {
            ProviderType.OPENAI_COMPATIBLE -> buildOpenAiUrl(provider.baseUrl, "/models")
            ProviderType.ANTHROPIC -> buildAnthropicUrl(provider.baseUrl, "/models")
            ProviderType.GEMINI -> buildGeminiUrl(provider.baseUrl, "/models?pageSize=100")
        }

        val reqBuilder = Request.Builder().url(url).get()
        applyAuthHeaders(reqBuilder, provider)
        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(extractHttpError(response.code, raw, provider.apiKey))
            }
            parseModelsPayload(provider.providerType, raw)
        }
    }

    fun streamChat(
        provider: DirectProviderRequest,
        modelId: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        temperature: Float,
        stream: Boolean
    ): Flow<LlmStreamEvent> = callbackFlow {
        val canIncludeStreamOptions = stream &&
            provider.providerType == ProviderType.OPENAI_COMPATIBLE &&
            !provider.baseUrl.contains("mistral.ai", ignoreCase = true)

        var activeCall: Call = buildCall(
            provider = provider,
            modelId = modelId,
            history = history,
            systemPrompt = systemPrompt,
            temperature = temperature,
            stream = stream,
            includeStreamOptions = canIncludeStreamOptions
        )

        val worker = Thread {
            try {
                var response = activeCall.execute()

                // Retry once without stream_options if a proxy/gateway rejects it with 400 or 422
                if (!response.isSuccessful && canIncludeStreamOptions && (response.code == 400 || response.code == 422)) {
                    response.close()
                    activeCall = buildCall(
                        provider = provider,
                        modelId = modelId,
                        history = history,
                        systemPrompt = systemPrompt,
                        temperature = temperature,
                        stream = stream,
                        includeStreamOptions = false
                    )
                    response = activeCall.execute()
                }

                response.use { res ->
                    if (!res.isSuccessful) {
                        val errBody = res.body?.string().orEmpty()
                        trySend(LlmStreamEvent.Failed(extractHttpError(res.code, errBody, provider.apiKey)))
                        close()
                        return@use
                    }

                    val contentType = res.header("Content-Type").orEmpty()
                    val body = res.body
                    if (body == null) {
                        trySend(LlmStreamEvent.Failed("Upstream provider returned an empty response body."))
                        close()
                        return@use
                    }

                    if (!stream || contentType.contains("application/json", ignoreCase = true)) {
                        val jsonText = body.string()
                        handleNonStreamingJson(provider.providerType, jsonText, provider.apiKey) { event ->
                            trySend(event)
                        }
                        trySend(LlmStreamEvent.Completed)
                        close()
                        return@use
                    }

                    val source = body.source()
                    var emittedAny = false
                    while (!source.exhausted()) {
                        if (activeCall.isCanceled()) break
                        val line = source.readUtf8Line() ?: break
                        val trimmed = line.trim()
                        if (!trimmed.startsWith("data:")) continue
                        val data = trimmed.removePrefix("data:").trim()
                        if (data.isEmpty() || data == "[DONE]") {
                            if (data == "[DONE]") break
                            continue
                        }
                        val hadDelta = parseSseJsonChunk(provider.providerType, data, provider.apiKey) { event ->
                            if (event is LlmStreamEvent.Delta && event.text.isNotEmpty()) emittedAny = true
                            trySend(event)
                        }
                        if (hadDelta) emittedAny = true
                    }
                    if (!emittedAny && !activeCall.isCanceled()) {
                        trySend(LlmStreamEvent.Failed("Provider returned an empty response stream."))
                    } else if (!activeCall.isCanceled()) {
                        trySend(LlmStreamEvent.Completed)
                    }
                    close()
                }
            } catch (t: Throwable) {
                if (!activeCall.isCanceled()) {
                    val safeMsg = AndroidCryptoVault.redactSecrets(
                        t.message ?: "Network error while streaming response.",
                        listOf(provider.apiKey)
                    )
                    trySend(LlmStreamEvent.Failed(safeMsg))
                }
                close()
            }
        }
        worker.isDaemon = true
        worker.start()

        awaitClose {
            activeCall.cancel()
        }
    }

    private fun buildCall(
        provider: DirectProviderRequest,
        modelId: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        temperature: Float,
        stream: Boolean,
        includeStreamOptions: Boolean
    ): Call = when (provider.providerType) {
        ProviderType.OPENAI_COMPATIBLE -> buildOpenAiChatCall(
            provider, modelId, history, systemPrompt, temperature, stream, includeStreamOptions
        )
        ProviderType.ANTHROPIC -> buildAnthropicChatCall(provider, modelId, history, systemPrompt, temperature, stream)
        ProviderType.GEMINI -> buildGeminiChatCall(provider, modelId, history, systemPrompt, temperature, stream)
    }

    private fun buildOpenAiChatCall(
        provider: DirectProviderRequest,
        modelId: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        temperature: Float,
        stream: Boolean,
        includeStreamOptions: Boolean
    ): Call {
        val url = buildOpenAiUrl(provider.baseUrl, "/chat/completions")
        val messagesArray = JSONArray()
        if (systemPrompt.isNotBlank()) {
            messagesArray.put(JSONObject().put("role", "system").put("content", systemPrompt.trim()))
        }
        for (msg in history) {
            if (msg.role == MessageRole.SYSTEM) continue
            messagesArray.put(
                JSONObject()
                    .put("role", msg.role.apiValue)
                    .put("content", formatContentWithAttachments(msg.content, msg.attachments))
            )
        }
        val bodyJson = JSONObject()
            .put("model", modelId)
            .put("messages", messagesArray)
            .put("stream", stream)

        val isReasoning = Regex("^(o1|o3|o4|deepseek-reasoner)", RegexOption.IGNORE_CASE).containsMatchIn(modelId)
        if (!isReasoning) {
            bodyJson.put("temperature", temperature.toDouble())
        }
        if (includeStreamOptions) {
            bodyJson.put("stream_options", JSONObject().put("include_usage", true))
        }
        provider.defaultParams.forEach { (k, v) ->
            if (!bodyJson.has(k)) bodyJson.put(k, v)
        }

        val req = Request.Builder()
            .url(url)
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
        applyAuthHeaders(req, provider)
        return httpClient.newCall(req.build())
    }

    private fun buildAnthropicChatCall(
        provider: DirectProviderRequest,
        modelId: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        temperature: Float,
        stream: Boolean
    ): Call {
        val url = buildAnthropicUrl(provider.baseUrl, "/messages")
        val messagesArray = JSONArray()
        for (msg in history) {
            if (msg.role == MessageRole.SYSTEM) continue
            messagesArray.put(
                JSONObject()
                    .put("role", msg.role.apiValue)
                    .put("content", formatContentWithAttachments(msg.content, msg.attachments))
            )
        }
        val bodyJson = JSONObject()
            .put("model", modelId)
            .put("max_tokens", 4096)
            .put("messages", messagesArray)
            .put("stream", stream)
            .put("temperature", temperature.toDouble())
        if (systemPrompt.isNotBlank()) {
            bodyJson.put("system", systemPrompt.trim())
        }
        val req = Request.Builder()
            .url(url)
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
        applyAuthHeaders(req, provider)
        return httpClient.newCall(req.build())
    }

    private fun buildGeminiChatCall(
        provider: DirectProviderRequest,
        modelId: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        temperature: Float,
        stream: Boolean
    ): Call {
        val cleanModel = modelId.removePrefix("models/")
        val action = if (stream) "streamGenerateContent?alt=sse" else "generateContent"
        val url = buildGeminiUrl(provider.baseUrl, "/models/$cleanModel:$action")
        val contentsArray = JSONArray()
        for (msg in history) {
            if (msg.role == MessageRole.SYSTEM) continue
            val role = if (msg.role == MessageRole.ASSISTANT) "model" else "user"
            contentsArray.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", formatContentWithAttachments(msg.content, msg.attachments))))
            )
        }
        val bodyJson = JSONObject()
            .put("contents", contentsArray)
            .put("generationConfig", JSONObject().put("temperature", temperature.toDouble()))
        if (systemPrompt.isNotBlank()) {
            bodyJson.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt.trim())))
            )
        }
        val req = Request.Builder()
            .url(url)
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
        applyAuthHeaders(req, provider)
        return httpClient.newCall(req.build())
    }

    private fun applyAuthHeaders(builder: Request.Builder, provider: DirectProviderRequest) {
        builder.header("Content-Type", "application/json")
        when (provider.providerType) {
            ProviderType.OPENAI_COMPATIBLE -> builder.header("Authorization", "Bearer ${provider.apiKey}")
            ProviderType.ANTHROPIC -> {
                builder.header("x-api-key", provider.apiKey)
                builder.header("anthropic-version", "2023-06-01")
            }
            ProviderType.GEMINI -> builder.header("x-goog-api-key", provider.apiKey)
        }
        provider.customHeaders.forEach { (k, v) ->
            if (k.isNotBlank()) builder.header(k.trim(), v)
        }
    }

    private fun parseModelsPayload(type: ProviderType, rawJson: String): List<DiscoveredModelInfo> {
        val root = JSONObject(rawJson)
        return when (type) {
            ProviderType.OPENAI_COMPATIBLE -> {
                val arr = root.optJSONArray("data") ?: root.optJSONArray("models") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optNonNullString("id").trim()
                        if (id.isEmpty()) continue
                        add(
                            DiscoveredModelInfo(
                                modelId = id,
                                displayName = obj.optNonNullString("name").ifBlank { id },
                                supportsStreaming = true,
                                supportsVision = inferVision(id),
                                supportsTools = inferTools(id),
                                contextWindow = if (obj.has("context_length") && !obj.isNull("context_length")) obj.optInt("context_length") else null
                            )
                        )
                    }
                }
            }
            ProviderType.ANTHROPIC -> {
                val arr = root.optJSONArray("data") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optNonNullString("id").trim()
                        if (id.isEmpty()) continue
                        add(
                            DiscoveredModelInfo(
                                modelId = id,
                                displayName = obj.optNonNullString("display_name").ifBlank { id },
                                supportsStreaming = true,
                                supportsVision = inferVision(id),
                                supportsTools = true,
                                contextWindow = 200_000,
                                maxOutputTokens = 8192
                            )
                        )
                    }
                }
            }
            ProviderType.GEMINI -> {
                val arr = root.optJSONArray("models") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val methods = obj.optJSONArray("supportedGenerationMethods")
                        var supportsGenerate = methods == null
                        if (methods != null) {
                            for (m in 0 until methods.length()) {
                                if (methods.optString(m) == "generateContent") supportsGenerate = true
                            }
                        }
                        if (!supportsGenerate) continue
                        val id = obj.optNonNullString("name").removePrefix("models/").trim()
                        if (id.isEmpty()) continue
                        add(
                            DiscoveredModelInfo(
                                modelId = id,
                                displayName = obj.optNonNullString("displayName").ifBlank { id },
                                supportsStreaming = true,
                                supportsVision = inferVision(id),
                                supportsTools = inferTools(id),
                                contextWindow = if (obj.has("inputTokenLimit") && !obj.isNull("inputTokenLimit")) obj.optInt("inputTokenLimit") else null,
                                maxOutputTokens = if (obj.has("outputTokenLimit") && !obj.isNull("outputTokenLimit")) obj.optInt("outputTokenLimit") else null
                            )
                        )
                    }
                }
            }
        }
    }

    private fun handleNonStreamingJson(
        type: ProviderType,
        rawJson: String,
        apiKey: String,
        emit: (LlmStreamEvent) -> Unit
    ) {
        val root = JSONObject(rawJson)
        when (type) {
            ProviderType.OPENAI_COMPATIBLE -> {
                val err = root.optJSONObject("error")?.optNonNullString("message")
                if (!err.isNullOrBlank()) {
                    emit(LlmStreamEvent.Failed(AndroidCryptoVault.redactSecrets(err, listOf(apiKey))))
                    return
                }
                val choice0 = root.optJSONArray("choices")?.optJSONObject(0)
                val text = choice0?.optJSONObject("message")?.optNonNullString("content")
                    ?.ifEmpty { choice0.optNonNullString("text") }
                    .orEmpty()
                if (text.isNotEmpty()) emit(LlmStreamEvent.Delta(text))
                root.optJSONObject("usage")?.let { u ->
                    emit(
                        LlmStreamEvent.Usage(
                            promptTokens = u.optInt("prompt_tokens").takeIf { u.has("prompt_tokens") && !u.isNull("prompt_tokens") },
                            completionTokens = u.optInt("completion_tokens").takeIf { u.has("completion_tokens") && !u.isNull("completion_tokens") },
                            totalTokens = u.optInt("total_tokens").takeIf { u.has("total_tokens") && !u.isNull("total_tokens") }
                        )
                    )
                }
            }
            ProviderType.ANTHROPIC -> {
                val arr = root.optJSONArray("content") ?: JSONArray()
                val text = buildString {
                    for (i in 0 until arr.length()) {
                        val block = arr.optJSONObject(i) ?: continue
                        if (block.optNonNullString("type") == "text") append(block.optNonNullString("text"))
                    }
                }
                if (text.isNotEmpty()) emit(LlmStreamEvent.Delta(text))
                root.optJSONObject("usage")?.let { u ->
                    val inp = u.optInt("input_tokens")
                    val out = u.optInt("output_tokens")
                    emit(LlmStreamEvent.Usage(inp, out, inp + out))
                }
            }
            ProviderType.GEMINI -> {
                parseGeminiChunk(root, emit)
            }
        }
    }

    private fun parseSseJsonChunk(
        type: ProviderType,
        data: String,
        apiKey: String,
        emit: (LlmStreamEvent) -> Unit
    ): Boolean {
        val root = runCatching { JSONObject(data) }.getOrNull() ?: return false
        var hadDelta = false
        when (type) {
            ProviderType.OPENAI_COMPATIBLE -> {
                val errMsg = root.optJSONObject("error")?.optNonNullString("message")
                if (!errMsg.isNullOrBlank()) {
                    emit(LlmStreamEvent.Failed(AndroidCryptoVault.redactSecrets(errMsg, listOf(apiKey))))
                    return false
                }
                val delta = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
                val text = delta?.optNonNullString("content")
                    ?.ifEmpty { delta.optNonNullString("text") }
                    .orEmpty()
                if (text.isNotEmpty()) {
                    hadDelta = true
                    emit(LlmStreamEvent.Delta(text))
                }
                root.optJSONObject("usage")?.let { u ->
                    emit(
                        LlmStreamEvent.Usage(
                            promptTokens = u.optInt("prompt_tokens").takeIf { u.has("prompt_tokens") && !u.isNull("prompt_tokens") },
                            completionTokens = u.optInt("completion_tokens").takeIf { u.has("completion_tokens") && !u.isNull("completion_tokens") },
                            totalTokens = u.optInt("total_tokens").takeIf { u.has("total_tokens") && !u.isNull("total_tokens") }
                        )
                    )
                }
            }
            ProviderType.ANTHROPIC -> {
                val evType = root.optNonNullString("type")
                if (evType == "error") {
                    val msg = root.optJSONObject("error")?.optNonNullString("message")?.ifBlank { null }
                        ?: "Anthropic stream error"
                    emit(LlmStreamEvent.Failed(AndroidCryptoVault.redactSecrets(msg, listOf(apiKey))))
                    return false
                }
                if (evType == "message_start") {
                    root.optJSONObject("message")?.optJSONObject("usage")?.let { u ->
                        if (u.has("input_tokens") && !u.isNull("input_tokens")) {
                            emit(LlmStreamEvent.Usage(u.optInt("input_tokens"), null, null))
                        }
                    }
                }
                if (evType == "content_block_delta") {
                    val text = root.optJSONObject("delta")?.optNonNullString("text").orEmpty()
                    if (text.isNotEmpty()) {
                        hadDelta = true
                        emit(LlmStreamEvent.Delta(text))
                    }
                }
                if (evType == "message_delta") {
                    root.optJSONObject("usage")?.let { u ->
                        if (u.has("output_tokens") && !u.isNull("output_tokens")) {
                            emit(LlmStreamEvent.Usage(null, u.optInt("output_tokens"), null))
                        }
                    }
                }
            }
            ProviderType.GEMINI -> {
                hadDelta = parseGeminiChunk(root, emit)
            }
        }
        return hadDelta
    }

    private fun parseGeminiChunk(root: JSONObject, emit: (LlmStreamEvent) -> Unit): Boolean {
        var hadDelta = false
        val parts = root.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
        if (parts != null) {
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                sb.append(parts.optJSONObject(i)?.optNonNullString("text").orEmpty())
            }
            val text = sb.toString()
            if (text.isNotEmpty()) {
                hadDelta = true
                emit(LlmStreamEvent.Delta(text))
            }
        }
        root.optJSONObject("usageMetadata")?.let { u ->
            emit(
                LlmStreamEvent.Usage(
                    promptTokens = u.optInt("promptTokenCount").takeIf { u.has("promptTokenCount") && !u.isNull("promptTokenCount") },
                    completionTokens = u.optInt("candidatesTokenCount").takeIf { u.has("candidatesTokenCount") && !u.isNull("candidatesTokenCount") },
                    totalTokens = u.optInt("totalTokenCount").takeIf { u.has("totalTokenCount") && !u.isNull("totalTokenCount") }
                )
            )
        }
        return hadDelta
    }

    private fun formatContentWithAttachments(content: String, attachments: List<MessageAttachment>): String {
        if (attachments.isEmpty()) return content
        val extra = attachments.filter { it.textContent.isNotBlank() }.joinToString("") { att ->
            "\n\n[Attached File: ${att.name} (${att.mimeType})]\n```\n${att.textContent}\n```"
        }
        return "$content$extra"
    }

    private fun extractHttpError(code: Int, rawBody: String, apiKey: String): String {
        val parsed = runCatching {
            val json = JSONObject(rawBody)
            json.optJSONObject("error")?.optNonNullString("message")
                ?.takeIf { it.isNotBlank() }
                ?: json.optNonNullString("message").takeIf { it.isNotBlank() }
        }.getOrNull()
        val msg = if (!parsed.isNullOrBlank()) "HTTP $code: $parsed" else "HTTP $code: ${rawBody.take(200).ifBlank { "Request failed" }}"
        return AndroidCryptoVault.redactSecrets(msg, listOf(apiKey))
    }

    private fun JSONObject.optNonNullString(key: String): String =
        if (!has(key) || isNull(key)) "" else optString(key, "")

    companion object {
        fun buildOpenAiUrl(baseUrl: String, suffix: String): String {
            val clean = baseUrl.trim().trimEnd('/')
                .replace(Regex("/chat/completions$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("/completions$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("/models$", RegexOption.IGNORE_CASE), "")
                .trimEnd('/')
            return if (Regex("/v\\d+(?:beta)?(?:/openai)?$", RegexOption.IGNORE_CASE).containsMatchIn(clean) ||
                Regex("/openai$", RegexOption.IGNORE_CASE).containsMatchIn(clean)
            ) {
                "$clean$suffix"
            } else {
                "$clean/v1$suffix"
            }
        }

        fun buildAnthropicUrl(baseUrl: String, suffix: String): String {
            val clean = baseUrl.trim().trimEnd('/')
                .replace(Regex("/messages$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("/models$", RegexOption.IGNORE_CASE), "")
                .trimEnd('/')
            return if (Regex("/v\\d+$", RegexOption.IGNORE_CASE).containsMatchIn(clean)) {
                "$clean$suffix"
            } else {
                "$clean/v1$suffix"
            }
        }

        fun buildGeminiUrl(baseUrl: String, suffix: String): String {
            val clean = baseUrl.trim().trimEnd('/')
                .replace(Regex("/models$", RegexOption.IGNORE_CASE), "")
                .trimEnd('/')
            return if (Regex("/v\\d+(?:beta)?$", RegexOption.IGNORE_CASE).containsMatchIn(clean)) {
                "$clean$suffix"
            } else {
                "$clean/v1beta$suffix"
            }
        }
    }

    private fun inferVision(modelId: String): Boolean {
        val l = modelId.lowercase()
        return l.contains("vision") || l.contains("gpt-4o") || l.contains("gpt-4.1") ||
            l.contains("claude-3") || l.contains("claude-sonnet-4") || l.contains("claude-opus-4") ||
            l.contains("gemini-1.5") || l.contains("gemini-2") || l.contains("gemini-3") ||
            l.contains("pixtral") || l.contains("llava")
    }

    private fun inferTools(modelId: String): Boolean {
        val l = modelId.lowercase()
        return !l.contains("embed") && !l.contains("whisper") && !l.contains("tts") && !l.contains("dall-e")
    }
}
