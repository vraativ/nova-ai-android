package com.novaai.assistant.automation

import java.util.UUID

/**
 * Single-use confirmation gate for high-impact screen actions (Send, Pay, Delete, Transfer).
 * Long multi-line chat previews are NOT falsely flagged so opening a chat works smoothly.
 */
object SafetyGate {
    private val SENSITIVE_ACTION_PATTERN = Regex(
        """(?<![\p{L}\p{N}])(send|pay|payment|transfer|delete|remove|uninstall|buy|purchase|checkout|place order|confirm payment|proceed to pay|भेजो|भुगतान|हटाओ|डिलीट|ट्रांसफर)(?![\p{L}\p{N}])""",
        RegexOption.IGNORE_CASE
    )

    fun requiresConfirmation(label: String, className: String = ""): Boolean {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return false
        // Ignore long chat previews / paragraphs (> 48 chars or multiline)
        if (trimmed.length > 48 || trimmed.contains('\n')) return false
        val isActionWord = SENSITIVE_ACTION_PATTERN.containsMatchIn(trimmed)
        if (!isActionWord) return false
        val lowerClass = className.lowercase()
        val isClearlyNonButtonPreview = lowerClass.contains("recyclerview") || lowerClass.contains("listview")
        return !isClearlyNonButtonPreview
    }

    fun mintToken(): String = "cfm_${UUID.randomUUID().toString().take(8)}"

    fun describeReason(label: String): String {
        return "“$label” looks like a real Send / Pay / Delete / Transfer action. Confirm once before Nova taps it."
    }
}
