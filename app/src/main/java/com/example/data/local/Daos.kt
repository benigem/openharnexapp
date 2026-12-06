package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM local_users WHERE LOWER(email) = LOWER(:email) LIMIT 1")
    suspend fun findByEmail(email: String): LocalUserEntity?

    @Query("SELECT * FROM local_users WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): LocalUserEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(user: LocalUserEntity)

    @Query("UPDATE local_users SET displayName = :displayName WHERE id = :id")
    suspend fun updateDisplayName(id: String, displayName: String)

    @Query("UPDATE local_users SET passwordHash = :passwordHash WHERE id = :id")
    suspend fun updatePassword(id: String, passwordHash: String)
}

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeAll(userId: String): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers WHERE userId = :userId ORDER BY createdAt DESC")
    suspend fun listAll(userId: String): List<ProviderEntity>

    @Query("SELECT * FROM providers WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(userId: String, id: String): ProviderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(provider: ProviderEntity)

    @Query("UPDATE providers SET lastStatus = :status, lastError = :error, lastTestedAt = :testedAt, updatedAt = :testedAt WHERE id = :id AND userId = :userId")
    suspend fun updateStatus(userId: String, id: String, status: String, error: String?, testedAt: String)

    @Query("DELETE FROM providers WHERE id = :id AND userId = :userId")
    suspend fun delete(userId: String, id: String)
}

@Dao
interface ModelDao {
    @Query("SELECT * FROM ai_models WHERE userId = :userId ORDER BY isDefault DESC, displayName ASC")
    fun observeAll(userId: String): Flow<List<AiModelEntity>>

    @Query("SELECT * FROM ai_models WHERE userId = :userId ORDER BY isDefault DESC, displayName ASC")
    suspend fun listAll(userId: String): List<AiModelEntity>

    @Query("SELECT * FROM ai_models WHERE userId = :userId AND providerId = :providerId AND modelId = :modelId LIMIT 1")
    suspend fun findByProviderAndModel(userId: String, providerId: String, modelId: String): AiModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(model: AiModelEntity)

    @Query("UPDATE ai_models SET isDefault = 0 WHERE userId = :userId")
    suspend fun clearDefaults(userId: String)

    @Query("UPDATE ai_models SET isDefault = 1 WHERE id = :id AND userId = :userId")
    suspend fun setDefault(userId: String, id: String)

    @Query("UPDATE ai_models SET isEnabled = :enabled, updatedAt = :updatedAt WHERE id = :id AND userId = :userId")
    suspend fun setEnabled(userId: String, id: String, enabled: Boolean, updatedAt: String)

    @Query("DELETE FROM ai_models WHERE id = :id AND userId = :userId")
    suspend fun delete(userId: String, id: String)
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations WHERE userId = :userId ORDER BY isPinned DESC, updatedAt DESC")
    fun observeAll(userId: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getById(userId: String, id: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(conversation: ConversationEntity)

    @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id AND userId = :userId")
    suspend fun rename(userId: String, id: String, title: String, updatedAt: String)

    @Query("UPDATE conversations SET isPinned = :pinned, updatedAt = :updatedAt WHERE id = :id AND userId = :userId")
    suspend fun setPinned(userId: String, id: String, pinned: Boolean, updatedAt: String)

    @Query("UPDATE conversations SET defaultProviderId = :providerId, defaultModelId = :modelId, updatedAt = :updatedAt WHERE id = :id AND userId = :userId")
    suspend fun updateSelectedModel(userId: String, id: String, providerId: String?, modelId: String?, updatedAt: String)

    @Query("DELETE FROM conversations WHERE id = :id AND userId = :userId")
    suspend fun delete(userId: String, id: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND userId = :userId ORDER BY sequenceNum ASC, createdAt ASC")
    fun observeForConversation(userId: String, conversationId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId AND userId = :userId ORDER BY sequenceNum ASC, createdAt ASC")
    suspend fun listForConversation(userId: String, conversationId: String): List<ChatMessageEntity>

    @Query("SELECT COALESCE(MAX(sequenceNum), 0) + 1 FROM messages WHERE conversationId = :conversationId")
    suspend fun nextSequence(conversationId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: ChatMessageEntity)

    @Update
    suspend fun update(message: ChatMessageEntity)

    @Query("SELECT DISTINCT conversationId FROM messages WHERE userId = :userId AND LOWER(content) LIKE '%' || LOWER(:query) || '%'")
    suspend fun searchConversationIds(userId: String, query: String): List<String>

    @Query("DELETE FROM messages WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
