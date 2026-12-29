package com.novaai.assistant

import com.novaai.assistant.memory.SecretGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretGuardTest {
    @Test
    fun blocksSensitiveKeysAndValues() {
        assertTrue(SecretGuard.isSensitive("my_otp", "482910"))
        assertTrue(SecretGuard.isSensitive("api_key", "AIzaSyD12345678901234567890123"))
        assertTrue(SecretGuard.isSensitive("note", "my secret is nva_abcdefghijklmnop12345"))
        assertTrue(SecretGuard.isSensitive("card", "4532 1234 5678 9012"))
        assertTrue(SecretGuard.isSensitive("wifi_password", "hello1234"))
    }

    @Test
    fun allowsNormalMemories() {
        assertFalse(SecretGuard.isSensitive("city", "Lucknow"))
        assertFalse(SecretGuard.isSensitive("preferred_language", "Hinglish"))
        assertFalse(SecretGuard.isSensitive("favorite_sport", "Cricket"))
    }

    @Test
    fun redactsKeysInTranscripts() {
        val redacted = SecretGuard.redact("Key is AIzaSyD12345678901234567890123 ok")
        assertTrue(redacted.contains("[REDACTED_KEY]"))
        assertFalse(redacted.contains("AIzaSyD"))
    }
}
