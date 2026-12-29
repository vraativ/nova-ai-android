package com.novaai.assistant.voice

import android.content.Context
import android.util.Base64
import com.novaai.assistant.automation.ScreenControlBridge
import com.novaai.assistant.control.AppLauncher
import com.novaai.assistant.control.DeviceController
import com.novaai.assistant.control.LocalCommand
import com.novaai.assistant.control.LocalCommandRouter
import com.novaai.assistant.core.NovaPreferences
import com.novaai.assistant.core.PendingSafetyAction
import com.novaai.assistant.core.TranscriptMessage
import com.novaai.assistant.core.VoiceState
import com.novaai.assistant.memory.NovaMemoryDb
import com.novaai.assistant.ocr.OcrEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
 * Gemini Live BidiGenerateContent WebSocket engine (v1beta) + instant offline command execution.
 * - Cloud mode: gemini-live-1 (auto-fallback to gemini-4-live on HTTP 429), voice Fola, full-duplex PCM16
 * - Offline / no-key mode: LocalCommandRouter executes phone/screen/memory commands instantly + local TTS
 * - Strict zero-overlap: local TTS is ALWAYS stopped the instant Gemini Live starts or plays audio.
 */
class GeminiLiveEngine(
    private val context: Context,
    private val prefs: NovaPreferences,
    private val memoryDb: NovaMemoryDb,
    private val screenBridge: ScreenControlBridge,
    val audioEngine: AudioEngine,
    val localSpeech: LocalSpeechBridge,
    val deviceController: DeviceController,
    val appLauncher: AppLauncher,
    private val ocrEngine: OcrEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val wsLock = Any()
    private var webSocket: WebSocket? = null
    private var watchdogJob: Job? = null
    private var activeModel: String = prefs.getModel()
    private var triedFallback = false
    private var lastServerFrameMs = 0L
    private var awaitingReplySinceMs = 0L
    private var lastUtterance = ""
    private var lastUtteranceAtMs = 0L

    private val _voiceState = MutableStateFlow(VoiceState.IDLE)
    val voiceState: StateFlow<VoiceState> = _voiceState.asStateFlow()

    private val _statusText = MutableStateFlow("Tap Live Call or Quick Mic to talk with Nova")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _messages = MutableStateFlow<List<TranscriptMessage>>(memoryDb.recentTurns(24))
    val messages: StateFlow<List<TranscriptMessage>> = _messages.asStateFlow()

    private val _liveUserCaption = MutableStateFlow("")
    val liveUserCaption: StateFlow<String> = _liveUserCaption.asStateFlow()

    private val _liveModelCaption = MutableStateFlow("")
    val liveModelCaption: StateFlow<String> = _liveModelCaption.asStateFlow()

    private val _pendingSafety = MutableStateFlow<PendingSafetyAction?>(null)
    val pendingSafety: StateFlow<PendingSafetyAction?> = _pendingSafety.asStateFlow()

    private val _lastOcrSnapshot = MutableStateFlow("")
    val lastOcrSnapshot: StateFlow<String> = _lastOcrSnapshot.asStateFlow()

    private val userTranscriptBuffer = StringBuilder()
    private val modelTranscriptBuffer = StringBuilder()

    fun isConnected(): Boolean = synchronized(wsLock) { webSocket != null }

    fun startSession(overrideModel: String? = null) {
        val apiKey = prefs.getApiKey()
        if (apiKey.isBlank()) {
            _voiceState.value = VoiceState.ERROR
            _statusText.value = "Gemini API key missing — Settings mein daalo (ya offline Quick Mic use karo!)"
            return
        }
        localSpeech.stopListening()
        localSpeech.stopSpeaking()
        stopSession()

        if (overrideModel == null) {
            triedFallback = false
            activeModel = prefs.getModel().removePrefix("models/")
        } else {
            activeModel = overrideModel.removePrefix("models/")
        }

        _voiceState.value = VoiceState.CONNECTING
        _statusText.value = "Connecting to $activeModel…"

        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"
        val request = Request.Builder().url(wsUrl).build()

        val ws = client.newWebSocket(request, object : WebSocketListener() {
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
                if (code == 429 && !triedFallback) {
                    triedFallback = true
                    val fallback = if (activeModel == "gemini-live-1") "gemini-4-live" else "gemini-live-1"
                    addSystemMessage("HTTP 429 on $activeModel — auto-switching to $fallback")
                    cleanupSessionResources()
                    scope.launch {
                        delay(400L)
                        startSession(overrideModel = fallback)
                    }
                    return
                }
                val msg = when (code) {
                    401, 403 -> "Invalid Gemini API key or permission denied (HTTP $code)."
                    429 -> "Rate limit reached (HTTP 429). Try again shortly."
                    else -> t.message ?: "Connection failed"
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
        synchronized(wsLock) { webSocket = ws }
        startWatchdog()
    }

    /**
     * Quick API key verifier for Settings screen.
     */
    fun testApiKey(apiKey: String, onResult: (Boolean, String) -> Unit) {
        val clean = apiKey.trim()
        if (clean.isEmpty()) {
            onResult(false, "Pehle Gemini API key paste karo.")
            return
        }
        scope.launch {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?key=$clean")
                .get()
                .build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    when (resp.code) {
                        in 200..299 -> onResult(true, "Connected ✓ API key valid hai!")
                        400, 401, 403 -> onResult(false, "Key invalid ya unauthorized (HTTP ${resp.code}).")
                        429 -> onResult(false, "Rate limit / quota hit (HTTP 429).")
                        else -> onResult(false, "Unexpected response: HTTP ${resp.code}")
                    }
                }
            }.onFailure { err ->
                onResult(false, "Network error: ${err.message}")
            }
        }
    }

    /**
     * Push-to-talk offline/hybrid mic button — works immediately even WITHOUT an API key!
     */
    fun startQuickVoiceCommand() {
        if (isConnected()) {
            interruptSpeaking()
            return
        }
        localSpeech.stopSpeaking()
        val langTag = if (prefs.getLanguageMode().contains("English")) "en-IN" else "hi-IN"
        _voiceState.value = VoiceState.LISTENING
        _statusText.value = "Sun raha hoon… (Hindi / Hinglish / English)"
        localSpeech.startOneShotListening(
            languageTag = langTag,
            onPartial = { _liveUserCaption.value = it },
            onFinal = { text ->
                _liveUserCaption.value = ""
                _voiceState.value = VoiceState.IDLE
                sendTextPrompt(text, speakLocalReply = true)
            },
            onError = { err ->
                _liveUserCaption.value = ""
                _voiceState.value = VoiceState.IDLE
                _statusText.value = err
            }
        )
    }

    private fun safeSend(json: String) {
        synchronized(wsLock) {
            runCatching { webSocket?.send(json) }
        }
    }

    private fun sendSetup(ws: WebSocket) {
        val voice = prefs.getVoiceName().ifBlank { NovaPreferences.DEFAULT_VOICE }
        val langHint = prefs.getLanguageMode()
        val memoryContext = memoryDb.buildContextSnippet(maxFacts = 14, maxTurns = 8)

        val fullInstruction = buildString {
            appendLine(prefs.getSystemPersona())
            appendLine("Preferred language mode: $langHint.")
            appendLine("Screen control available on this phone: ${screenBridge.isSupported() && screenBridge.isEnabled()}.")
            appendLine("You can also open apps, toggle torch, adjust volume, control media, set alarms/timers, check battery/time, read/OCR the screen, type text, tap controls, and save/recall memory using tools.")
            if (memoryContext.isNotEmpty()) {
                appendLine()
                appendLine(memoryContext)
            }
        }.trim()

        val setup = JSONObject().apply {
            put("model", "models/$activeModel")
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
            .put(toolFn("open_app", "Launch an installed Android app by name in English or Hindi.", mapOf("app_name" to ("string" to "App name e.g. YouTube, WhatsApp, कैमरा")), listOf("app_name")))
            .put(toolFn("device_action", "Control hardware/OS: torch_on, torch_off, torch_toggle, volume_up, volume_down, volume_mute, volume_unmute, media_play_pause, media_next, media_previous, battery, time, wifi_settings, bluetooth_settings, settings, accessibility_settings, app_info.", mapOf("action" to ("string" to "Action identifier")), listOf("action")))
            .put(toolFn("set_alarm", "Set an alarm on the phone clock app.", mapOf("hour" to ("integer" to "0-23"), "minute" to ("integer" to "0-59"), "label" to ("string" to "Alarm label")), listOf("hour", "minute")))
            .put(toolFn("set_timer", "Start a countdown timer in seconds.", mapOf("seconds" to ("integer" to "Duration in seconds"), "label" to ("string" to "Timer label")), listOf("seconds")))
            .put(toolFn("save_memory", "Save a non-sensitive user fact in SQLite memory.", mapOf("key" to ("string" to "Short key"), "value" to ("string" to "Value")), listOf("key", "value")))
            .put(toolFn("recall_memory", "Search saved local SQLite memory facts.", mapOf("query" to ("string" to "Optional keyword")), emptyList()))
            .put(toolFn("read_screen", "Read visible UI controls from the current Android screen.", emptyMap(), emptyList()))
            .put(toolFn("screen_ocr", "Capture current screen and extract English + Hindi text offline with ML Kit.", emptyMap(), emptyList()))
            .put(toolFn("tap_screen_text", "Tap a visible control matching English or Hindi text.", mapOf("target" to ("string" to "Control label")), listOf("target")))
            .put(toolFn("tap_number", "Tap a numbered overlay badge shown by show_numbers.", mapOf("number" to ("integer" to "Badge number")), listOf("number")))
            .put(toolFn("type_text", "Type text into the focused input box on screen.", mapOf("text" to ("string" to "Text to type")), listOf("text")))
            .put(toolFn("show_numbers", "Show or hide numbered overlay badges on screen controls.", mapOf("visible" to ("boolean" to "True to show, false to hide")), listOf("visible")))
            .put(toolFn("navigate_device", "Scroll/swipe/navigate: back, home, recents, notifications, scroll_down, scroll_up, swipe_left, swipe_right.", mapOf("action" to ("string" to "Navigation action")), listOf("action")))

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
        val params = JSONObject().put("type", "object").put("properties", propertiesObj)
        if (required.isNotEmpty()) params.put("required", JSONArray(required))
        return JSONObject()
            .put("name", name)
            .put("description", description)
            .put("parameters", params)
    }

    private fun handleServerMessage(raw: String) {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return

        if (root.has("setupComplete")) {
            localSpeech.stopSpeaking()
            _voiceState.value = VoiceState.LISTENING
            _statusText.value = "Live • $activeModel (${prefs.getVoiceName()})"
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
            scope.launch { handleToolCall(tc) }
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
                        localSpeech.stopSpeaking()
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
            if (_voiceState.value != VoiceState.ERROR && isConnected()) {
                _voiceState.value = VoiceState.LISTENING
                _statusText.value = "Listening…"
            }
        }
    }

    private suspend fun handleToolCall(toolCall: JSONObject) {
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
        safeSend(payload.toString())
    }

    private suspend fun executeTool(name: String, args: JSONObject): String {
        return when (name) {
            "open_app" -> {
                val res = appLauncher.openAppByName(args.optString("app_name"))
                addSystemMessage(res)
                res
            }
            "device_action" -> {
                val res = when (val act = args.optString("action")) {
                    "torch_on" -> deviceController.setTorch(true)
                    "torch_off" -> deviceController.setTorch(false)
                    "torch_toggle" -> deviceController.toggleTorch()
                    "volume_up" -> deviceController.adjustVolume("up")
                    "volume_down" -> deviceController.adjustVolume("down")
                    "volume_mute" -> deviceController.adjustVolume("mute")
                    "volume_unmute" -> deviceController.adjustVolume("unmute")
                    "media_play_pause" -> deviceController.mediaControl("play_pause")
                    "media_next" -> deviceController.mediaControl("next")
                    "media_previous" -> deviceController.mediaControl("previous")
                    "battery" -> deviceController.batterySummary()
                    "time" -> deviceController.currentTimeSummary()
                    "wifi_settings" -> deviceController.openSystemScreen("wifi")
                    "bluetooth_settings" -> deviceController.openSystemScreen("bluetooth")
                    "accessibility_settings" -> deviceController.openSystemScreen("accessibility")
                    "app_info" -> deviceController.openSystemScreen("app_info")
                    "settings" -> deviceController.openSystemScreen("main")
                    else -> "Unknown action: $act"
                }
                addSystemMessage(res)
                res
            }
            "set_alarm" -> deviceController.setAlarm(args.optInt("hour", 7), args.optInt("minute", 0), args.optString("label", "Nova Alarm"))
            "set_timer" -> deviceController.setTimer(args.optInt("seconds", 60), args.optString("label", "Nova Timer"))
            "save_memory" -> {
                val (ok, msg) = memoryDb.saveFact(args.optString("key"), args.optString("value"))
                if (ok) addSystemMessage("Saved memory: ${args.optString("key")}")
                msg
            }
            "recall_memory" -> {
                val facts = memoryDb.listFacts(args.optString("query"))
                if (facts.isEmpty()) "No matching memories saved."
                else facts.take(12).joinToString("; ") { "${it.key}=${it.value}" }
            }
            "read_screen" -> {
                if (!screenBridge.isSupported() || !screenBridge.isEnabled()) {
                    "Screen control is disabled. Enable Nova AI Screen Control in Accessibility Settings."
                } else {
                    val nodes = screenBridge.readScreenNodes()
                    if (nodes.isEmpty()) "No readable controls found on screen."
                    else nodes.take(35).joinToString(" | ") { "[${it.number}] ${it.label}" }
                }
            }
            "screen_ocr" -> runLiveScreenOcr()
            "tap_screen_text" -> {
                val target = args.optString("target")
                val outcome = screenBridge.tapByVoiceText(target) { safety -> _pendingSafety.value = safety }
                addSystemMessage("Tap '$target': $outcome")
                outcome
            }
            "tap_number" -> {
                val num = args.optInt("number", -1)
                val outcome = screenBridge.tapByNumber(num) { safety -> _pendingSafety.value = safety }
                addSystemMessage("Tap #$num: $outcome")
                outcome
            }
            "type_text" -> {
                val res = screenBridge.typeText(args.optString("text"))
                addSystemMessage(res)
                res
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
                    "recents" -> screenBridge.openRecents()
                    "notifications" -> screenBridge.openNotifications()
                    "scroll_down" -> screenBridge.scrollDown()
                    "scroll_up" -> screenBridge.scrollUp()
                    "swipe_left" -> screenBridge.swipeHorizontal(left = true)
                    "swipe_right" -> screenBridge.swipeHorizontal(left = false)
                    else -> false
                }
                if (ok) "Performed $action." else "Could not perform $action (check Accessibility)."
            }
            else -> "Unknown tool: $name"
        }
    }

    suspend fun runLiveScreenOcr(): String {
        val bmp = screenBridge.captureScreenshotBitmap()
            ?: return "Screen OCR unavailable (requires Android 11+ & sideload Accessibility ON). Use 'Pick Image' in Vault."
        return ocrEngine.recognizeBitmap(bmp).fold(
            onSuccess = {
                _lastOcrSnapshot.value = it.combinedText
                it.combinedText.take(1200)
            },
            onFailure = { "Screen OCR failed: ${it.message}" }
        )
    }

    fun sendAudioChunk(pcm16k: ByteArray) {
        if (!isConnected()) return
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
        safeSend(payload.toString())
    }

    fun sendTextPrompt(text: String, speakLocalReply: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        if (clean.equals(lastUtterance, ignoreCase = true) && now - lastUtteranceAtMs < 2400L) return
        lastUtterance = clean
        lastUtteranceAtMs = now

        appendMessage("user", clean)

        // If Gemini Live WebSocket is active, let the model handle it with full tool calling
        if (isConnected()) {
            _voiceState.value = VoiceState.THINKING
            awaitingReplySinceMs = now
            val payload = JSONObject().put("realtimeInput", JSONObject().put("text", clean))
            safeSend(payload.toString())
            return
        }

        // Otherwise, execute instantly via offline LocalCommandRouter!
        scope.launch {
            val reply = executeLocalCommand(clean)
            appendMessage("model", reply)
            _statusText.value = "Offline mode ready"
            if (speakLocalReply) {
                localSpeech.speak(reply)
            }
        }
    }

    private suspend fun executeLocalCommand(raw: String): String {
        return when (val cmd = LocalCommandRouter.parse(raw)) {
            is LocalCommand.Torch -> deviceController.setTorch(cmd.on)
            is LocalCommand.Volume -> deviceController.adjustVolume(cmd.direction)
            is LocalCommand.Media -> deviceController.mediaControl(cmd.action)
            is LocalCommand.Battery -> deviceController.batterySummary()
            is LocalCommand.DateTime -> deviceController.currentTimeSummary()
            is LocalCommand.SetAlarm -> deviceController.setAlarm(cmd.hour, cmd.minute)
            is LocalCommand.OpenSettings -> deviceController.openSystemScreen(cmd.section)
            is LocalCommand.OpenApp -> appLauncher.openAppByName(cmd.appName)
            is LocalCommand.ShowNumbers -> {
                val nodes = screenBridge.setNumberOverlay(cmd.visible)
                if (!cmd.visible) "Numbers hata diye."
                else if (nodes.isNotEmpty()) "${nodes.size} numbered labels dikha diye. Ab bolo 'tap number X'."
                else "Screen Control OFF hai ya VoiceLite build chal raha hai."
            }
            is LocalCommand.TapNumber -> screenBridge.tapByNumber(cmd.number) { _pendingSafety.value = it }
            is LocalCommand.TapText -> screenBridge.tapByVoiceText(cmd.target) { _pendingSafety.value = it }
            is LocalCommand.TypeText -> screenBridge.typeText(cmd.text)
            is LocalCommand.ReadScreen -> {
                val nodes = screenBridge.readScreenNodes()
                if (nodes.isEmpty()) "Screen padhne ke liye Accessibility ON karo (sideload build)."
                else nodes.take(15).joinToString(", ") { "[${it.number}] ${it.label}" }
            }
            is LocalCommand.ScreenOcr -> runLiveScreenOcr()
            is LocalCommand.Navigate -> {
                val ok = when (cmd.action) {
                    "back" -> screenBridge.goBack()
                    "home" -> screenBridge.goHome()
                    "recents" -> screenBridge.openRecents()
                    "notifications" -> screenBridge.openNotifications()
                    "scroll_down" -> screenBridge.scrollDown()
                    "scroll_up" -> screenBridge.scrollUp()
                    "swipe_left" -> screenBridge.swipeHorizontal(true)
                    "swipe_right" -> screenBridge.swipeHorizontal(false)
                    else -> false
                }
                if (ok) "Done: ${cmd.action}." else "Accessibility ON karo (${cmd.action} ke liye)."
            }
            is LocalCommand.SaveMemory -> memoryDb.saveFact(cmd.key, cmd.value).second
            is LocalCommand.RecallMemory -> {
                val facts = memoryDb.listFacts()
                if (facts.isEmpty()) "Abhi memory mein kuch save nahi hai."
                else facts.take(8).joinToString(" • ") { "${it.key}: ${it.value}" }
            }
            LocalCommand.None ->
                "Offline command samajh aa gaya, par AI baat-cheet ke liye Settings mein Gemini API key daalo! Offline aap bol sakte ho: 'torch jalao', 'YouTube kholo', 'volume badhao', 'battery', 'alarm 7:30', 'show numbers', 'scroll down', ya 'remember city: Delhi'."
        }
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
        addSystemMessage("Cancelled: ${pending.targetLabel}")
    }

    fun interruptSpeaking() {
        audioEngine.flushPlayback()
        localSpeech.stopSpeaking()
        _voiceState.value = if (isConnected()) VoiceState.LISTENING else VoiceState.IDLE
        _statusText.value = if (isConnected()) "Listening…" else "Interrupted"
    }

    fun stopSession() {
        localSpeech.stopListening()
        localSpeech.stopSpeaking()
        val ws = synchronized(wsLock) {
            val old = webSocket
            webSocket = null
            old
        }
        runCatching { ws?.close(1000, "User ended session") }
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
        synchronized(wsLock) { webSocket = null }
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
        _messages.value = (_messages.value + msg).takeLast(80)
        if (role == "user" || role == "model") {
            memoryDb.appendTurn(role, text)
        }
    }

    fun clearHistory() {
        memoryDb.clearTurns()
        _messages.value = emptyList()
        _statusText.value = "Chat history cleared"
    }

    private fun addSystemMessage(text: String) {
        val msg = TranscriptMessage(role = "system", text = text)
        _messages.value = (_messages.value + msg).takeLast(80)
    }
}
