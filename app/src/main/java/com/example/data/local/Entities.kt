package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "local_users", indices = [Index(value = ["email"], unique = true)])
data class LocalUserEntity(
    @PrimaryKey val id: String,
    val email: String,
    val passwordHash: String,
    val displayName: String,
    val createdAt: String
)

@Entity(
    tableName = "providers",
    indices = [Index(value = ["userId"])]
)
data class ProviderEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val displayName: String,
    val providerType: String,
    val baseUrl: String,
    val apiKeyCiphertext: String,
    val apiKeyIv: String,
    val apiKeyHint: String,
    val customHeadersJson: String,
    val defaultParamsJson: String,
    val isEnabled: Boolean,
    val lastStatus: String,
    val lastError: String?,
    val lastTestedAt: String?,
    val createdAt: String,
    val updatedAt: String
)

@Entity(
    tableName = "ai_models",
    foreignKeys = [
        ForeignKey(
            entity = ProviderEntity::class,
            parentColumns = ["id"],
            childColumns = ["providerId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["userId"]), Index(value = ["providerId", "modelId"], unique = true)]
)
data class AiModelEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val providerId: String,
    val modelId: String,
    val displayName: String,
    val isEnabled: Boolean,
    val isDefault: Boolean,
    val supportsStreaming: Boolean,
    val supportsVision: Boolean,
    val supportsTools: Boolean,
    val contextWindow: Int?,
    val maxOutputTokens: Int?,
    val source: String,
    val updatedAt: String
)

@Entity(
    tableName = "conversations",
    indices = [Index(value = ["userId", "isPinned", "updatedAt"])]
)
data class ConversationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val isPinned: Boolean,
    val defaultProviderId: String?,
    val defaultModelId: String?,
    val systemPrompt: String?,
    val createdAt: String,
    val updatedAt: String
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["conversationId", "sequenceNum"]), Index(value = ["userId"])]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val userId: String,
    val role: String,
    val content: String,
    val attachmentsJson: String,
    val providerId: String?,
    val providerName: String?,
    val modelId: String?,
    val status: String,
    val errorMessage: String?,
    val promptTokens: Int?,
    val completionTokens: Int?,
    val totalTokens: Int?,
    val latencyMs: Long?,
    val sequenceNum: Int,
    val createdAt: String
)
