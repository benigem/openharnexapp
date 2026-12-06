package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        LocalUserEntity::class,
        ProviderEntity::class,
        AiModelEntity::class,
        ConversationEntity::class,
        ChatMessageEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class OpenHarnexDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun providerDao(): ProviderDao
    abstract fun modelDao(): ModelDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao

    companion object {
        @Volatile
        private var INSTANCE: OpenHarnexDatabase? = null

        fun getInstance(context: Context): OpenHarnexDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    OpenHarnexDatabase::class.java,
                    "openharnex.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
