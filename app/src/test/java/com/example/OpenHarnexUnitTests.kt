package com.example

import com.example.data.security.AndroidCryptoVault
import com.example.domain.model.AppLanguage
import com.example.domain.model.ProviderType
import com.example.domain.model.ThemeMode
import com.example.ui.i18n.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenHarnexUnitTests {

    @Test
    fun `maskApiKey and redactSecrets never expose full secrets`() {
        val secret = "sk-proj-supersecret-9876543210"
        val masked = AndroidCryptoVault.maskApiKey(secret)
        assertFalse(masked.contains("supersecret"))
        assertTrue(masked.startsWith("sk-p"))
        assertTrue(masked.endsWith("3210"))

        val redacted = AndroidCryptoVault.redactSecrets(
            "Error using key $secret against upstream",
            listOf(secret)
        )
        assertFalse(redacted.contains(secret))
        assertTrue(redacted.contains("[REDACTED_KEY]"))
    }

    @Test
    fun `domain enums and bilingual strings resolve cleanly`() {
        assertEquals(ProviderType.OPENAI_COMPATIBLE, ProviderType.fromApi("OPENAI_COMPATIBLE"))
        assertEquals(ProviderType.ANTHROPIC, ProviderType.fromApi("ANTHROPIC"))
        assertEquals(ProviderType.GEMINI, ProviderType.fromApi("GEMINI"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromApi("DARK"))

        val en = stringsFor(AppLanguage.EN)
        val fa = stringsFor(AppLanguage.FA)
        assertEquals("OpenHarnex", en.appName)
        assertEquals("OpenHarnex", fa.appName)
        assertTrue(fa.providers.isNotBlank())
    }
}
