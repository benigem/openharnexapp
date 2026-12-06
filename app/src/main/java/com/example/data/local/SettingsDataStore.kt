package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.ThemeMode
import com.example.domain.model.UserSettings
import com.example.domain.model.WorkspaceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "openharnex_prefs")

data class AuthSessionPrefs(
    val userId: String? = null,
    val email: String? = null,
    val displayName: String? = null,
    val createdAt: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val workspaceMode: WorkspaceMode = WorkspaceMode.LOCAL_DIRECT,
    val backendBaseUrl: String = ""
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val USER_ID = stringPreferencesKey("user_id")
        val USER_EMAIL = stringPreferencesKey("user_email")
        val USER_DISPLAY_NAME = stringPreferencesKey("user_display_name")
        val USER_CREATED_AT = stringPreferencesKey("user_created_at")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val WORKSPACE_MODE = stringPreferencesKey("workspace_mode")
        val BACKEND_URL = stringPreferencesKey("backend_base_url")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val DEFAULT_SYSTEM_PROMPT = stringPreferencesKey("default_system_prompt")
        val TEMPERATURE = floatPreferencesKey("temperature")
        val MAX_CONTEXT_MESSAGES = intPreferencesKey("max_context_messages")
        val STREAM_RESPONSES = booleanPreferencesKey("stream_responses")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            themeMode = ThemeMode.fromApi(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.apiValue),
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE] ?: AppLanguage.EN.code),
            defaultSystemPrompt = prefs[Keys.DEFAULT_SYSTEM_PROMPT] ?: "",
            temperature = prefs[Keys.TEMPERATURE] ?: 0.7f,
            maxContextMessages = prefs[Keys.MAX_CONTEXT_MESSAGES] ?: 24,
            streamResponses = prefs[Keys.STREAM_RESPONSES] ?: true,
            backendBaseUrl = prefs[Keys.BACKEND_URL] ?: "",
            workspaceMode = runCatching {
                WorkspaceMode.valueOf(prefs[Keys.WORKSPACE_MODE] ?: WorkspaceMode.LOCAL_DIRECT.name)
            }.getOrDefault(WorkspaceMode.LOCAL_DIRECT)
        )
    }

    val authPrefsFlow: Flow<AuthSessionPrefs> = context.dataStore.data.map { prefs ->
        AuthSessionPrefs(
            userId = prefs[Keys.USER_ID],
            email = prefs[Keys.USER_EMAIL],
            displayName = prefs[Keys.USER_DISPLAY_NAME],
            createdAt = prefs[Keys.USER_CREATED_AT],
            accessToken = prefs[Keys.ACCESS_TOKEN],
            refreshToken = prefs[Keys.REFRESH_TOKEN],
            workspaceMode = runCatching {
                WorkspaceMode.valueOf(prefs[Keys.WORKSPACE_MODE] ?: WorkspaceMode.LOCAL_DIRECT.name)
            }.getOrDefault(WorkspaceMode.LOCAL_DIRECT),
            backendBaseUrl = prefs[Keys.BACKEND_URL] ?: ""
        )
    }

    suspend fun getAuthPrefs(): AuthSessionPrefs = authPrefsFlow.first()

    suspend fun getSettings(): UserSettings = settingsFlow.first()

    suspend fun saveAuthSession(
        userId: String,
        email: String,
        displayName: String,
        createdAt: String,
        workspaceMode: WorkspaceMode,
        backendBaseUrl: String,
        accessToken: String?,
        refreshToken: String?
    ) {
        context.dataStore.edit { prefs ->
            prefs[Keys.USER_ID] = userId
            prefs[Keys.USER_EMAIL] = email
            prefs[Keys.USER_DISPLAY_NAME] = displayName
            prefs[Keys.USER_CREATED_AT] = createdAt
            prefs[Keys.WORKSPACE_MODE] = workspaceMode.name
            prefs[Keys.BACKEND_URL] = backendBaseUrl
            if (accessToken != null) prefs[Keys.ACCESS_TOKEN] = accessToken else prefs.remove(Keys.ACCESS_TOKEN)
            if (refreshToken != null) prefs[Keys.REFRESH_TOKEN] = refreshToken else prefs.remove(Keys.REFRESH_TOKEN)
        }
    }

    suspend fun updateDisplayName(displayName: String) {
        context.dataStore.edit { it[Keys.USER_DISPLAY_NAME] = displayName }
    }

    suspend fun clearAuthSession() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.USER_ID)
            prefs.remove(Keys.USER_EMAIL)
            prefs.remove(Keys.USER_DISPLAY_NAME)
            prefs.remove(Keys.USER_CREATED_AT)
            prefs.remove(Keys.ACCESS_TOKEN)
            prefs.remove(Keys.REFRESH_TOKEN)
        }
    }

    suspend fun updateSettings(settings: UserSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = settings.themeMode.apiValue
            prefs[Keys.LANGUAGE] = settings.language.code
            prefs[Keys.DEFAULT_SYSTEM_PROMPT] = settings.defaultSystemPrompt
            prefs[Keys.TEMPERATURE] = settings.temperature
            prefs[Keys.MAX_CONTEXT_MESSAGES] = settings.maxContextMessages
            prefs[Keys.STREAM_RESPONSES] = settings.streamResponses
            prefs[Keys.BACKEND_URL] = settings.backendBaseUrl
            prefs[Keys.WORKSPACE_MODE] = settings.workspaceMode.name
        }
    }
}
