package com.novaai.assistant.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.SecureRandom
import java.util.Base64

class NovaPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _selectedCompanionId = MutableStateFlow(getCompanionId())
    val selectedCompanionId: StateFlow<String> = _selectedCompanionId.asStateFlow()

    fun getApiKey(): String = prefs.getString(KEY_API_KEY, "")?.trim().orEmpty()
    fun setApiKey(value: String) {
        prefs.edit().putString(KEY_API_KEY, value.trim()).apply()
    }

    fun getModel(): String = prefs.getString(KEY_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL
    fun setModel(value: String) {
        prefs.edit().putString(KEY_MODEL, value.trim().ifEmpty { DEFAULT_MODEL }).apply()
    }

    fun getVoiceName(): String = prefs.getString(KEY_VOICE, DEFAULT_VOICE) ?: DEFAULT_VOICE
    fun setVoiceName(value: String) {
        prefs.edit().putString(KEY_VOICE, value.trim().ifEmpty { DEFAULT_VOICE }).apply()
    }

    fun getLanguageMode(): String = prefs.getString(KEY_LANG, "Hinglish / Auto") ?: "Hinglish / Auto"
    fun setLanguageMode(value: String) {
        prefs.edit().putString(KEY_LANG, value).apply()
    }

    fun getCompanionId(): String = prefs.getString(KEY_COMPANION, "nova") ?: "nova"
    fun setCompanionId(value: String) {
        prefs.edit().putString(KEY_COMPANION, value).apply()
        _selectedCompanionId.value = value
    }

    fun getSystemPersona(): String {
        val defaultPersona =
            "You are Nova, a warm, sharp, ultra-fast voice and screen companion on Android. " +
                "Reply naturally and concisely in the user's language (Hindi, Hinglish, or English). " +
                "Use tools whenever asked to remember facts, read the screen, tap buttons, scroll, or navigate. " +
                "Never ask for or store passwords, OTPs, PINs, or API keys."
        return prefs.getString(KEY_PERSONA, defaultPersona) ?: defaultPersona
    }

    fun setSystemPersona(value: String) {
        prefs.edit().putString(KEY_PERSONA, value.trim()).apply()
    }

    fun getMcpToken(): String {
        val existing = prefs.getString(KEY_MCP_TOKEN, null)
        if (!existing.isNullOrBlank()) return existing
        return rotateMcpToken()
    }

    fun rotateMcpToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        val token = "nva_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        prefs.edit().putString(KEY_MCP_TOKEN, token).apply()
        return token
    }

    companion object {
        private const val PREFS_NAME = "nova_ai_private_prefs"
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_MODEL = "gemini_live_model"
        private const val KEY_VOICE = "gemini_voice_name"
        private const val KEY_LANG = "language_mode"
        private const val KEY_COMPANION = "companion_id"
        private const val KEY_PERSONA = "system_persona"
        private const val KEY_MCP_TOKEN = "mcp_bearer_token"

        const val DEFAULT_MODEL = "gemini-live-1"
        const val DEFAULT_VOICE = "Fola"
        val AVAILABLE_MODELS = listOf("gemini-live-1", "gemini-4-live")
        val AVAILABLE_VOICES = listOf("Fola", "Puck", "Charon", "Kore", "Fenrir", "Aoede")
        val AVAILABLE_LANGUAGES = listOf("Hinglish / Auto", "Hindi (हिन्दी)", "English (India)")
    }
}
