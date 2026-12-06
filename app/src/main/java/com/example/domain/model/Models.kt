package com.example.domain.model

enum class WorkspaceMode {
    LOCAL_DIRECT,
    CLOUD_BACKEND
}

enum class ProviderType(val apiValue: String) {
    OPENAI_COMPATIBLE("OPENAI_COMPATIBLE"),
    ANTHROPIC("ANTHROPIC"),
    GEMINI("GEMINI");

    companion object {
        fun fromApi(value: String): ProviderType =
            entries.firstOrNull { it.apiValue == value } ?: OPENAI_COMPATIBLE
    }
}

enum class ProviderStatus(val apiValue: String) {
    UNKNOWN("UNKNOWN"),
    CONNECTED("CONNECTED"),
    ERROR("ERROR");

    companion object {
        fun fromApi(value: String): ProviderStatus =
            entries.firstOrNull { it.apiValue == value } ?: UNKNOWN
    }
}

enum class ThemeMode(val apiValue: String) {
    SYSTEM("SYSTEM"),
    DARK("DARK"),
    LIGHT("LIGHT");

    companion object {
        fun fromApi(value: String): ThemeMode =
            entries.firstOrNull { it.apiValue == value } ?: SYSTEM
    }
}

enum class AppLanguage(val code: String, val label: String) {
    EN("en", "English (US)"),
    FA("fa", "فارسی");

    companion object {
        fun fromCode(code: String): AppLanguage =
            entries.firstOrNull { it.code == code } ?: EN
    }
}

enum class EffortLevel(val temperature: Float, val index: Int) {
    LOW(0.2f, 0),
    BALANCED(0.7f, 1),
    MAX(1.0f, 2);

    companion object {
        fun fromTemperature(temperature: Float): EffortLevel = when {
            temperature <= 0.4f -> LOW
            temperature <= 0.85f -> BALANCED
            else -> MAX
        }
    }
}

enum class MessageRole(val apiValue: String) {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant");

    companion object {
        fun fromApi(value: String): MessageRole =
            entries.firstOrNull { it.apiValue == value } ?: USER
    }
}

enum class MessageStatus(val apiValue: String) {
    STREAMING("streaming"),
    COMPLETED("completed"),
    STOPPED("stopped"),
    ERROR("error");

    companion object {
        fun fromApi(value: String): MessageStatus =
            entries.firstOrNull { it.apiValue == value } ?: COMPLETED
    }
}

data class ProviderPreset(
    val id: String,
    val name: String,
    val displayName: String,
    val providerType: ProviderType,
    val defaultBaseUrl: String,
    val defaultModels: List<String>
) {
    val defaultModelHint: String
        get() = defaultModels.joinToString(", ")
}

val BUILT_IN_PROVIDER_PRESETS = listOf(
    ProviderPreset(
        "openai",
        "OpenAI",
        "OpenAI",
        ProviderType.OPENAI_COMPATIBLE,
        "https://api.openai.com/v1",
        listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini")
    ),
    ProviderPreset(
        "anthropic",
        "Anthropic",
        "Anthropic",
        ProviderType.ANTHROPIC,
        "https://api.anthropic.com",
        listOf("claude-sonnet-4-20250514", "claude-3-7-sonnet-latest", "claude-3-5-haiku-latest")
    ),
    ProviderPreset(
        "gemini",
        "Gemini",
        "Google Gemini",
        ProviderType.GEMINI,
        "https://generativelanguage.googleapis.com",
        listOf("gemini-2.5-flash", "gemini-2.5-pro")
    ),
    ProviderPreset(
        "deepseek",
        "DeepSeek",
        "DeepSeek",
        ProviderType.OPENAI_COMPATIBLE,
        "https://api.deepseek.com/v1",
        listOf("deepseek-chat", "deepseek-reasoner")
    ),
    ProviderPreset(
        "openrouter",
        "OpenRouter",
        "OpenRouter",
        ProviderType.OPENAI_COMPATIBLE,
        "https://openrouter.ai/api/v1",
        listOf("openai/gpt-4o-mini", "anthropic/claude-3.7-sonnet", "google/gemini-2.5-flash")
    ),
    ProviderPreset(
        "groq",
        "Groq",
        "Groq",
        ProviderType.OPENAI_COMPATIBLE,
        "https://api.groq.com/openai/v1",
        listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant")
    ),
    ProviderPreset(
        "mistral",
        "Mistral",
        "Mistral AI",
        ProviderType.OPENAI_COMPATIBLE,
        "https://api.mistral.ai/v1",
        listOf("mistral-small-latest", "mistral-large-latest")
    ),
    ProviderPreset(
        "together",
        "Together",
        "Together AI",
        ProviderType.OPENAI_COMPATIBLE,
        "https://api.together.xyz/v1",
        listOf("meta-llama/Llama-3.3-70B-Instruct-Turbo")
    ),
    ProviderPreset(
        "custom",
        "Custom",
        "Custom Endpoint",
        ProviderType.OPENAI_COMPATIBLE,
        "https://",
        emptyList()
    )
)

data class UserAccount(
    val id: String,
    val email: String,
    val displayName: String,
    val createdAt: String
)

data class UserSession(
    val id: String,
    val deviceName: String,
    val ipAddress: String,
    val createdAt: String,
    val lastActiveAt: String,
    val expiresAt: String,
    val isCurrent: Boolean
)

data class ProviderConfig(
    val id: String,
    val name: String,
    val displayName: String,
    val providerType: ProviderType,
    val baseUrl: String,
    val apiKeyHint: String,
    val customHeaders: Map<String, String> = emptyMap(),
    val defaultParams: Map<String, String> = emptyMap(),
    val isEnabled: Boolean = true,
    val lastStatus: ProviderStatus = ProviderStatus.UNKNOWN,
    val lastError: String? = null,
    val lastTestedAt: String? = null
)

data class AiModel(
    val id: String,
    val providerId: String,
    val providerName: String,
    val modelId: String,
    val displayName: String,
    val isEnabled: Boolean = true,
    val isDefault: Boolean = false,
    val supportsStreaming: Boolean = true,
    val supportsVision: Boolean = false,
    val supportsTools: Boolean = false,
    val contextWindow: Int? = null,
    val maxOutputTokens: Int? = null,
    val source: String = "MANUAL"
)

data class Conversation(
    val id: String,
    val title: String,
    val isPinned: Boolean = false,
    val defaultProviderId: String? = null,
    val defaultModelId: String? = null,
    val systemPrompt: String? = null,
    val createdAt: String,
    val updatedAt: String
)

data class MessageAttachment(
    val name: String,
    val mimeType: String,
    val textContent: String = "",
    val sizeBytes: Long = 0L
)

data class ChatMessage(
    val id: String,
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val attachments: List<MessageAttachment> = emptyList(),
    val providerId: String? = null,
    val providerName: String? = null,
    val modelId: String? = null,
    val status: MessageStatus = MessageStatus.COMPLETED,
    val errorMessage: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    val latencyMs: Long? = null,
    val sequenceNum: Int = 0,
    val createdAt: String = ""
)

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.EN,
    val defaultSystemPrompt: String = "",
    val temperature: Float = 0.7f,
    val maxContextMessages: Int = 24,
    val streamResponses: Boolean = true,
    val backendBaseUrl: String = "",
    val workspaceMode: WorkspaceMode = WorkspaceMode.LOCAL_DIRECT
)

data class ConnectionTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val message: String,
    val discoveredCount: Int
)

data class DiscoveredModelInfo(
    val modelId: String,
    val displayName: String,
    val supportsStreaming: Boolean,
    val supportsVision: Boolean,
    val supportsTools: Boolean,
    val contextWindow: Int? = null,
    val maxOutputTokens: Int? = null
)
