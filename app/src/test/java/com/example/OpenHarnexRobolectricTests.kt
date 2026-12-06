package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.OpenHarnexDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.remote.DirectLlmClient
import com.example.data.remote.DirectProviderRequest
import com.example.data.remote.LlmStreamEvent
import com.example.data.repository.ChatStreamUpdate
import com.example.data.repository.OpenHarnexRepository
import com.example.data.security.AndroidCryptoVault
import com.example.domain.model.AppLanguage
import com.example.domain.model.ChatMessage
import com.example.domain.model.MessageRole
import com.example.domain.model.MessageStatus
import com.example.domain.model.ProviderType
import com.example.domain.model.WorkspaceMode
import com.example.ui.i18n.stringsFor
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.OpenHarnexTheme
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenHarnexRobolectricTests {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `crypto vault encrypts, decrypts, and hashes passwords`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = AndroidCryptoVault(context)
        val encrypted = vault.encrypt("sk-test-robolectric-9999")
        assertFalse(encrypted.ciphertextBase64.contains("robolectric"))
        assertEquals("sk-test-robolectric-9999", vault.decrypt(encrypted.ciphertextBase64, encrypted.ivBase64))

        val hash = vault.hashPassword("SecurePass123!")
        assertTrue(vault.verifyPassword("SecurePass123!", hash))
        assertFalse(vault.verifyPassword("WrongPass!", hash))
    }

    @Test
    fun `DirectLlmClient tests connection, discovers models, and streams SSE for OpenAI-compatible provider`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/models") { exchange ->
            val auth = exchange.requestHeaders.getFirst("Authorization")
            if (auth != "Bearer sk-valid-test-key") {
                val err = """{"error":{"message":"Unauthorized key sk-bad-test-key"}}""".toByteArray()
                exchange.sendResponseHeaders(401, err.size.toLong())
                exchange.responseBody.use { it.write(err) }
                return@createContext
            }
            val body = """{"data":[{"id":"gpt-4o-mini","context_length":128000},{"id":"gpt-4o"}]}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/v1/chat/completions") { exchange ->
            val sse = buildString {
                append("data: {\"choices\":[{\"delta\":{\"content\":\"Hello \"}}]}\n\n")
                append("data: {\"choices\":[{\"delta\":{\"content\":\"from OpenHarnex\"}}]}\n\n")
                append("data: {\"choices\":[],\"usage\":{\"prompt_tokens\":8,\"completion_tokens\":4,\"total_tokens\":12}}\n\n")
                append("data: [DONE]\n\n")
            }.toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, sse.size.toLong())
            exchange.responseBody.use { it.write(sse) }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val client = DirectLlmClient()
            val ctx = DirectProviderRequest(
                providerType = ProviderType.OPENAI_COMPATIBLE,
                baseUrl = baseUrl,
                apiKey = "sk-valid-test-key"
            )

            val conn = client.testConnection(ctx)
            assertTrue(conn.ok)
            assertEquals(2, conn.discoveredCount)

            val models = client.discoverModels(ctx)
            assertEquals(2, models.size)
            assertEquals("gpt-4o-mini", models[0].modelId)

            val events = client.streamChat(
                provider = ctx,
                modelId = "gpt-4o-mini",
                history = listOf(
                    ChatMessage(
                        id = "1",
                        conversationId = "c1",
                        role = MessageRole.USER,
                        content = "Hi"
                    )
                ),
                systemPrompt = "Be helpful",
                temperature = 0.5f,
                stream = true
            ).toList()

            val text = events.filterIsInstance<LlmStreamEvent.Delta>().joinToString("") { it.text }
            assertEquals("Hello from OpenHarnex", text)
            val usage = events.filterIsInstance<LlmStreamEvent.Usage>().first()
            assertEquals(12, usage.totalTokens)
            assertTrue(events.any { it is LlmStreamEvent.Completed })

            val badConn = client.testConnection(ctx.copy(apiKey = "sk-bad-test-key"))
            assertFalse(badConn.ok)
            assertFalse(badConn.message.contains("sk-bad-test-key"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `repository supports register, encrypted provider, real SSE chat, history isolation, and persistence`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OpenHarnexDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/models") { ex ->
            val body = """{"data":[{"id":"gpt-4o-mini"}]}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/v1/chat/completions") { ex ->
            val sse = "data: {\"choices\":[{\"delta\":{\"content\":\"Real reply\"}}]}\n\ndata: [DONE]\n\n".toByteArray()
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, sse.size.toLong())
            ex.responseBody.use { it.write(sse) }
        }
        server.start()

        try {
            val repo = OpenHarnexRepository(
                context = context,
                db = db,
                settingsStore = SettingsDataStore(context),
                vault = AndroidCryptoVault(context),
                directClient = DirectLlmClient()
            )

            // Register Alice
            val alice = repo.register("alice@test.dev", "Password123!", "Alice", WorkspaceMode.LOCAL_DIRECT, "")
            assertEquals("Alice", alice.displayName)

            val prov = repo.saveProvider(
                existingId = null,
                name = "OpenAI",
                displayName = "Test OpenAI",
                providerType = ProviderType.OPENAI_COMPATIBLE,
                baseUrl = "http://127.0.0.1:${server.address.port}",
                apiKey = "sk-alice-secret-1234",
                customHeaders = emptyMap(),
                initialModel = "gpt-4o-mini",
                isEnabled = true
            )
            assertFalse(prov.apiKeyHint.contains("secret"))

            val testResult = repo.testProviderConnection(prov.id)
            assertTrue(testResult.ok)

            val conv = repo.createConversation(prov.id, "gpt-4o-mini")
            val updates = repo.sendMessageAndStream(
                conversationId = conv.id,
                providerId = prov.id,
                modelId = "gpt-4o-mini",
                content = "Say hello",
                attachments = emptyList()
            ).toList()
            assertTrue(updates.any { it is ChatStreamUpdate.Completed })

            repo.loadMessages(conv.id)
            assertEquals(2, repo.messages.value.size)
            assertEquals("Real reply", repo.messages.value[1].content)
            assertEquals(MessageStatus.COMPLETED, repo.messages.value[1].status)

            // Switch to Bob and verify strict isolation
            repo.logout()
            val bob = repo.register("bob@test.dev", "Password123!", "Bob", WorkspaceMode.LOCAL_DIRECT, "")
            assertNotNull(bob)
            assertEquals(0, repo.providers.value.size)
            assertEquals(0, repo.conversations.value.size)
        } finally {
            server.stop(0)
            db.close()
        }
    }

    @Test
    fun `AuthScreen renders controls and switches between Sign In and Create Account`() {
        composeRule.setContent {
            OpenHarnexTheme(darkTheme = true) {
                AuthScreen(
                    strings = stringsFor(AppLanguage.EN),
                    currentLanguage = AppLanguage.EN,
                    initialMode = WorkspaceMode.LOCAL_DIRECT,
                    initialBackendUrl = "",
                    isBusy = false,
                    errorMessage = null,
                    onToggleLanguage = {},
                    onLogin = { _, _, _, _ -> },
                    onRegister = { _, _, _, _, _ -> }
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_email_input").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_password_input").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_submit_button").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("auth_tab_register").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_display_name_input").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("workspace_cloud_option").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("auth_backend_url_input").performScrollTo().assertIsDisplayed()
    }
}
