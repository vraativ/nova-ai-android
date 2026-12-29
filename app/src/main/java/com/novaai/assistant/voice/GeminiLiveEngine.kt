package com.novaai.assistant.voice

import android.content.Context
import android.util.Base64
import com.novaai.assistant.automation.ScreenControlBridge
import com.novaai.assistant.core.NovaPreferences
import com.novaai.assistant.core.PendingSafetyAction
import com.novaai.assistant.core.TranscriptMessage
import com.novaai.assistant.core.VoiceState
import com.novaai.assistant.memory.NovaMemoryDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Gemini Live BidiGenerateContent WebSocket engine (v1beta).
 * Default model: gemini-live-1 with default voice Fola (70+ languages incl. Hindi/Hinglish/English).
 */
class GeminiLiveEngine(
    private val context: Context,
    private val prefs: NovaPreferences,
    private val memoryDb: NovaMemoryDb,
    private val screenBridge: ScreenControlBridge,
    val audioEngine: AudioEngine
) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private var watchdogJob: Job? = null
    private var lastServerFrameMs = 0L
    private var awaitingReplySinceMs = 0L
    private var lastUtterance = ""
    private var lastUtteranceAtMs = 0L

    private val _voiceState = MutableStateFlow(VoiceState.IDLE)
    val voiceState: StateFlow<VoiceState> = _voiceState.asStateFlow()

    private val _statusText = MutableStateFlow("Tap Start Live to talk with Nova")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _messages = MutableStateFlow<List<TranscriptMessage>>(memoryDb.recentTurns(20))
    val messages: StateFlow<List<TranscriptMessage>> = _messages.asStateFlow()

    private val _liveUserCaption = MutableStateFlow("")
    val liveUserCaption: StateFlow<String> = _liveUserCaption.asStateFlow()

    private val _liveModelCaption = MutableStateFlow("")
    val liveModelCaption: StateFlow<String> = _liveModelCaption.asStateFlow()

    private val _pendingSafety = MutableStateFlow<PendingSafetyAction?>(null)
    val pendingSafety: StateFlow<PendingSafetyAction?> = _pendingSafety.asStateFlow()

    private val userTranscriptBuffer = StringBuilder()
    private val modelTranscriptBuffer = StringBuilder()

    fun isConnected(): Boolean = webSocket != null

    fun startSession() {
        val apiKey = prefs.getApiKey()
        if (apiKey.isBlank()) {
            _voiceState.value = VoiceState.ERROR
            _statusText.value = "Add your Gemini API key in Settings to start Live Voice"
            return
        }
        stopSession()
        _voiceState.value = VoiceState.CONNECTING
        _statusText.value = "Connecting to ${prefs.getModel()}…"

        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"
        val request = Request.Builder().url(wsUrl).build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                lastServerFrameMs = System.currentTimeMillis()
                sendSetup(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                lastServerFrameMs = System.currentTimeMillis()
                handleServerMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val code = response?.code
                val msg = when (code) {
                    401, 403 -> "Invalid Gemini API key or permission denied (HTTP $code)."
                    429 -> "Rate limit reached (HTTP 429). Try again in a moment."
                    else -> t.message ?: "Connection closed"
                }
                _voiceState.value = VoiceState.ERROR
                _statusText.value = msg
                cleanupSessionResources()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (_voiceState.value != VoiceState.IDLE && _voiceState.value != VoiceState.ERROR) {
                    _voiceState.value = VoiceState.IDLE
                    _statusText.value = if (reason.isNotBlank()) "Closed: $reason" else "Live session ended"
                }
                cleanupSessionResources()
            }
        })

        startWatchdog()
    }

    private fun sendSetup(ws: WebSocket) {
        val model = prefs.getModel().removePrefix("models/")
        val voice = prefs.getVoiceName().ifBlank { NovaPreferences.DEFAULT_VOICE }
        val langHint = prefs.getLanguageMode()
        val memoryContext = memoryDb.buildContextSnippet(maxFacts = 12, maxTurns = 6)

        val fullInstruction = buildString {
            appendLine(prefs.getSystemPersona())
            appendLine("Preferred language mode: $langHint.")
            appendLine("Screen control available on this build: ${screenBridge.isSupported() && screenBridge.isEnabled()}.")
            if (memoryContext.isNotEmpty()) {
                appendLine()
                appendLine(memoryContext)
            }
        }.trim()

        val setup = JSONObject().apply {
            put("model", "models/$model")
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseModalities", JSONArray().put("AUDIO"))
                    put(
                        "speechConfig",
                        JSONObject().apply {
                            put(
                                "voiceConfig",
                                JSONObject().apply {
                                    put(
                                        "prebuiltVoiceConfig",
                                        JSONObject().apply { put("voiceName", voice) }
                                    )
                                }
                            )
                        }
                    )
                }
            )
            put("inputAudioTranscription", JSONObject())
            put("outputAudioTranscription", JSONObject())
            put(
                "systemInstruction",
                JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", fullInstruction)))
                }
            )
            put("tools", buildToolDeclarations())
        }

        ws.send(JSONObject().put("setup", setup).toString())
    }

    private fun buildToolDeclarations(): JSONArray {
        val declarations = JSONArray()
            .put(
                toolFn(
                    name = "save_memory",
                    description = "Save a non-sensitive user preference or fact in local SQLite memory.",
                    props = mapOf(
                        "key" to ("string" to "Short memory label, e.g. preferred_city"),
                        "value" to ("string" to "Value to remember")
                    ),
                    required = listOf("key", "value")
                )
            )
            .put(
                toolFn(
                    name = "recall_memory",
                    description = "Search saved local SQLite memory facts.",
                    props = mapOf("query" to ("string" to "Optional search keyword")),
                    required = emptyList()
                )
            )
            .put(
                toolFn(
                    name = "read_screen",
                    description = "Read visible UI controls and text from the current Android screen.",
                    props = emptyMap(),
                    required = emptyList()
                )
            )
            .put(
                toolFn(
                    name = "tap_screen_text",
                    description = "Find and tap a visible button/control matching text in English or Hindi.",
                    props = mapOf("target" to ("string" to "Label or name of the control to tap")),
                    required = listOf("target")
                )
            )
            .put(
                toolFn(
                    name = "tap_number",
                    description = "Tap a numbered screen label shown by show_numbers.",
                    props = mapOf("number" to ("integer" to "The badge number to tap")),
                    required = listOf("number")
                )
            )
            .put(
                toolFn(
                    name = "show_numbers",
                    description = "Display or hide numbered overlay badges on interactive screen controls.",
                    props = mapOf("visible" to ("boolean" to "True to show numbers, false to hide")),
                    required = listOf("visible")
                )
            )
            .put(
                toolFn(
                    name = "navigate_device",
                    description = "Scroll the screen or perform back/home navigation.",
                    props = mapOf(
                        "action" to ("string" to "One of: back, home, scroll_down, scroll_up")
                    ),
                    required = listOf("action")
                )
            )

        return JSONArray().put(JSONObject().put("functionDeclarations", declarations))
    }

    private fun toolFn(
        name: String,
        description: String,
        props: Map<String, Pair<String, String>>,
        required: List<String>
    ): JSONObject {
        val propertiesObj = JSONObject()
        props.forEach { (k, typeAndDesc) ->
            propertiesObj.put(
                k,
                JSONObject()
                    .put("type", typeAndDesc.first)
                    .put("description", typeAndDesc.second)
            )
        }
        val params = JSONObject()
            .put("type", "object")
            .put("properties", propertiesObj)
        if (required.isNotEmpty()) {
            params.put("required", JSONArray(required))
        }
        return JSONObject()
            .put("name", name)
            .put("description", description)
            .put("parameters", params)
    }

    private fun handleServerMessage(raw: String) {
        val root = try {
            JSONObject(raw)
        } catch (_: Throwable) {
            return
        }

        if (root.has("setupComplete")) {
            _voiceState.value = VoiceState.LISTENING
            _statusText.value = "Live • ${prefs.getVoiceName()} ready"
            val started = audioEngine.startCapture { pcmChunk ->
                sendAudioChunk(pcmChunk)
            }
            if (!started) {
                _voiceState.value = VoiceState.ERROR
                _statusText.value = "Microphone permission needed for Live audio"
            }
            return
        }

        root.optJSONObject("toolCall")?.let { tc ->
            handleToolCall(tc)
            return
        }

        root.optJSONObject("goAway")?.let {
            _statusText.value = "Session refreshing soon…"
        }

        val sc = root.optJSONObject("serverContent") ?: return

        if (sc.optBoolean("interrupted", false)) {
            audioEngine.flushPlayback()
            awaitingReplySinceMs = 0L
            flushModelBuffer()
            _voiceState.value = VoiceState.LISTENING
            _statusText.value = "Listening…"
            return
        }

        sc.optJSONObject("inputTranscription")?.optString("text")?.takeIf { it.isNotEmpty() }?.let { chunk ->
            userTranscriptBuffer.append(chunk)
            _liveUserCaption.value = userTranscriptBuffer.toString().trim()
            awaitingReplySinceMs = System.currentTimeMillis()
        }

        sc.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val inline = part.optJSONObject("inlineData")
                if (inline != null && inline.optString("mimeType").startsWith("audio/pcm")) {
                    val b64 = inline.optString("data")
                    if (b64.isNotEmpty()) {
                        flushUserBuffer()
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        audioEngine.playPcm24k(bytes)
                        _voiceState.value = VoiceState.SPEAKING
                        _statusText.value = "Speaking…"
                        awaitingReplySinceMs = 0L
                    }
                }
            }
        }

        sc.optJSONObject("outputTranscription")?.optString("text")?.takeIf { it.isNotEmpty() }?.let { chunk ->
            modelTranscriptBuffer.append(chunk)
            _liveModelCaption.value = modelTranscriptBuffer.toString().trim()
        }

        val interactionStatus = sc.optString("interactionStatus", "")
        if (sc.optBoolean("turnComplete", false) && (interactionStatus.isEmpty() || interactionStatus == "IDLE")) {
            audioEngine.resetTurnAudioFlag()
            awaitingReplySinceMs = 0L
            flushUserBuffer()
            flushModelBuffer()
            if (_voiceState.value != VoiceState.ERROR && webSocket != null) {
                _voiceState.value = VoiceState.LISTENING
                _statusText.value = "Listening…"
            }
        }
    }

    private fun handleToolCall(toolCall: JSONObject) {
        val calls = toolCall.optJSONArray("functionCalls") ?: return
        val responses = JSONArray()

        for (i in 0 until calls.length()) {
            val call = calls.optJSONObject(i) ?: continue
            val id = call.optString("id")
            val name = call.optString("name")
            val args = call.optJSONObject("args") ?: JSONObject()

            val resultObj = executeTool(name, args)
            responses.put(
                JSONObject()
                    .put("id", id)
                    .put("name", name)
                    .put("response", JSONObject().put("result", resultObj))
            )
        }

        val payload = JSONObject().put(
            "toolResponse",
            JSONObject().put("functionResponses", responses)
        )
        webSocket?.send(payload.toString())
    }

    private fun executeTool(name: String, args: JSONObject): String {
        return when (name) {
            "save_memory" -> {
                val (ok, msg) = memoryDb.saveFact(args.optString("key"), args.optString("value"))
                if (ok) addSystemMessage("Memory saved: ${args.optString("key")}")
                msg
            }
            "recall_memory" -> {
                val facts = memoryDb.listFacts(args.optString("query"))
                if (facts.isEmpty()) "No matching memories saved yet."
                else facts.take(10).joinToString("; ") { "${it.key}=${it.value}" }
            }
            "read_screen" -> {
                if (!screenBridge.isSupported() || !screenBridge.isEnabled()) {
                    "Screen control is not enabled on this flavor or Accessibility permission is off."
                } else {
                    val nodes = screenBridge.readScreenNodes()
                    if (nodes.isEmpty()) "No readable controls found on screen."
                    else nodes.take(30).joinToString(" | ") { "[${it.number}] ${it.label}" }
                }
            }
            "tap_screen_text" -> {
                val target = args.optString("target")
                val outcome = screenBridge.tapByVoiceText(target) { safety ->
                    _pendingSafety.value = safety
                }
                addSystemMessage("Tap '$target': $outcome")
                outcome
            }
            "tap_number" -> {
                val num = args.optInt("number", -1)
                val outcome = screenBridge.tapByNumber(num) { safety ->
                    _pendingSafety.value = safety
                }
                addSystemMessage("Tap #$num: $outcome")
                outcome
            }
            "show_numbers" -> {
                val visible = args.optBoolean("visible", true)
                val nodes = screenBridge.setNumberOverlay(visible)
                if (visible) "Showing ${nodes.size} numbered labels on screen."
                else "Numbered screen labels hidden."
            }
            "navigate_device" -> {
                val action = args.optString("action")
                val ok = when (action) {
                    "back" -> screenBridge.goBack()
                    "home" -> screenBridge.goHome()
                    "scroll_down" -> screenBridge.scrollDown()
                    "scroll_up" -> screenBridge.scrollUp()
                    else -> false
                }
                if (ok) "Performed $action." else "Could not perform $action (check Accessibility permission)."
            }
            else -> "Unknown tool: $name"
        }
    }

    fun sendAudioChunk(pcm16k: ByteArray) {
        val ws = webSocket ?: return
        val b64 = Base64.encodeToString(pcm16k, Base64.NO_WRAP)
        val payload = JSONObject().put(
            "realtimeInput",
            JSONObject().put(
                "audio",
                JSONObject()
                    .put("mimeType", "audio/pcm;rate=16000")
                    .put("data", b64)
            )
        )
        ws.send(payload.toString())
    }

    fun sendTextPrompt(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        // 2.4s duplicate suppression
        if (clean.equals(lastUtterance, ignoreCase = true) && now - lastUtteranceAtMs < 2400L) return
        lastUtterance = clean
        lastUtteranceAtMs = now

        appendMessage("user", clean)
        val ws = webSocket
        if (ws == null) {
            // Local smart fallback for quick testing without an API key
            handleLocalCommandFallback(clean)
            return
        }
        _voiceState.value = VoiceState.THINKING
        awaitingReplySinceMs = now
        val payload = JSONObject().put(
            "realtimeInput",
            JSONObject().put("text", clean)
        )
        ws.send(payload.toString())
    }

    private fun handleLocalCommandFallback(text: String) {
        val lower = text.lowercase()
        val reply = when {
            lower.startsWith("remember ") || lower.contains("yaad rakhna") -> {
                val (ok, msg) = memoryDb.saveFact("note_${System.currentTimeMillis() % 10000}", text)
                if (ok) "Memory mein save kar liya! (Live voice ke liye Settings mein Gemini API key daalein.)"
                else msg
            }
            lower.contains("show number") || lower.contains("number dikhao") -> {
                val nodes = screenBridge.setNumberOverlay(true)
                if (nodes.isNotEmpty()) "${nodes.size} numbered labels screen par dikh rahe hain."
                else "Screen Control off hai ya voiceLite build chal raha hai."
            }
            lower.contains("hide number") -> {
                screenBridge.setNumberOverlay(false)
                "Numbers hata diye."
            }
            lower.contains("scroll down") || lower.contains("niche scroll") -> {
                if (screenBridge.scrollDown()) "Scrolled down." else "Accessibility service off hai."
            }
            else -> "Add your Gemini API key in Settings to unlock real-time ${prefs.getModel()} voice replies! Memory, OCR, Overlay & MCP bridge already work offline."
        }
        appendMessage("model", reply)
    }

    fun confirmPendingSafety() {
        val pending = _pendingSafety.value ?: return
        _pendingSafety.value = null
        pending.execute()
        addSystemMessage("Confirmed: ${pending.actionTitle} (${pending.targetLabel})")
    }

    fun dismissPendingSafety() {
        val pending = _pendingSafety.value ?: return
        _pendingSafety.value = null
        addSystemMessage("Cancelled sensitive action: ${pending.targetLabel}")
    }

    fun interruptSpeaking() {
        audioEngine.flushPlayback()
        _voiceState.value = if (webSocket != null) VoiceState.LISTENING else VoiceState.IDLE
        _statusText.value = if (webSocket != null) "Listening…" else "Interrupted"
    }

    fun stopSession() {
        val ws = webSocket
        webSocket = null
        try {
            ws?.close(1000, "User ended session")
        } catch (_: Throwable) {
        }
        cleanupSessionResources()
        _voiceState.value = VoiceState.IDLE
        _statusText.value = "Session stopped"
    }

    private fun cleanupSessionResources() {
        watchdogJob?.cancel()
        watchdogJob = null
        audioEngine.stopAll()
        flushUserBuffer()
        flushModelBuffer()
        webSocket = null
    }

    private fun startWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive) {
                delay(2000L)
                val now = System.currentTimeMillis()
                if (awaitingReplySinceMs > 0L && now - awaitingReplySinceMs > 16_000L && now - lastServerFrameMs > 16_000L) {
                    _statusText.value = "Turn stalled (16s). Tap Interrupt or reconnect."
                    awaitingReplySinceMs = 0L
                }
            }
        }
    }

    private fun flushUserBuffer() {
        val text = userTranscriptBuffer.toString().trim()
        userTranscriptBuffer.clear()
        _liveUserCaption.value = ""
        if (text.isNotEmpty()) appendMessage("user", text)
    }

    private fun flushModelBuffer() {
        val text = modelTranscriptBuffer.toString().trim()
        modelTranscriptBuffer.clear()
        _liveModelCaption.value = ""
        if (text.isNotEmpty()) appendMessage("model", text)
    }

    fun appendMessage(role: String, text: String) {
        val msg = TranscriptMessage(role = role, text = text)
        _messages.value = (_messages.value + msg).takeLast(60)
        if (role == "user" || role == "model") {
            memoryDb.appendTurn(role, text)
        }
    }

    private fun addSystemMessage(text: String) {
        val msg = TranscriptMessage(role = "system", text = text)
        _messages.value = (_messages.value + msg).takeLast(60)
    }

    fun refreshHistoryFromDb() {
        _messages.value = memoryDb.recentTurns(20)
    }
}
