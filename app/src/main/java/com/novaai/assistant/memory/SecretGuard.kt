package com.novaai.assistant.memory

/**
 * Prevents sensitive credentials (OTPs, PINs, passwords, API keys, bearer tokens, card numbers)
 * from ever being persisted into local SQLite memory or echoed back in prompt history.
 */
object SecretGuard {
    private val SENSITIVE_KEY_PATTERN = Regex(
        """(?<![A-Za-z0-9])(otp|one[_\s-]*time[_\s-]*pass(?:word|code)?|pin|passcode|password|pwd|cvv|cvc|api[_\s-]*key|secret[_\s-]*key|access[_\s-]*token|refresh[_\s-]*token|bearer|private[_\s-]*key|aadhaar|pan[_\s-]*number|bank[_\s-]*pin|upi[_\s-]*pin)(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE
    )

    private val API_KEY_VALUE_PATTERN = Regex(
        """(AIza[0-9A-Za-z\-_]{20,}|sk-[0-9A-Za-z\-_]{20,}|ghp_[0-9A-Za-z]{20,}|nva_[0-9A-Za-z\-_]{16,})"""
    )

    private val CARD_OR_LONG_SECRET_DIGITS = Regex(
        """\b(?:\d[ -]*?){13,19}\b"""
    )

    fun isSensitive(key: String, value: String): Boolean {
        val combined = "$key $value"
        if (SENSITIVE_KEY_PATTERN.containsMatchIn(key)) return true
        if (API_KEY_VALUE_PATTERN.containsMatchIn(combined)) return true
        if (CARD_OR_LONG_SECRET_DIGITS.containsMatchIn(value)) return true
        // Also catch Hindi/Hinglish phrasing like "mera otp 1234", "api key hai ..."
        if (SENSITIVE_KEY_PATTERN.containsMatchIn(value) && Regex("""\d{4,}""").containsMatchIn(value)) {
            return true
        }
        return false
    }

    fun redact(text: String): String {
        var out = API_KEY_VALUE_PATTERN.replace(text, "[REDACTED_KEY]")
        out = CARD_OR_LONG_SECRET_DIGITS.replace(out, "[REDACTED_NUMBER]")
        return out
    }
}
