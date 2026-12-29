package com.novaai.assistant

import android.app.Application
import com.novaai.assistant.automation.PlatformScreenBridge
import com.novaai.assistant.automation.ScreenControlBridge
import com.novaai.assistant.core.NovaPreferences
import com.novaai.assistant.mcp.NovaMcpServer
import com.novaai.assistant.memory.NovaMemoryDb
import com.novaai.assistant.ocr.OcrEngine
import com.novaai.assistant.voice.AudioEngine
import com.novaai.assistant.voice.GeminiLiveEngine

class NovaApplication : Application() {
    lateinit var prefs: NovaPreferences
        private set
    lateinit var memoryDb: NovaMemoryDb
        private set
    lateinit var screenBridge: ScreenControlBridge
        private set
    lateinit var audioEngine: AudioEngine
        private set
    lateinit var liveEngine: GeminiLiveEngine
        private set
    lateinit var ocrEngine: OcrEngine
        private set
    lateinit var mcpServer: NovaMcpServer
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = NovaPreferences(this)
        memoryDb = NovaMemoryDb(this)
        screenBridge = PlatformScreenBridge
        audioEngine = AudioEngine(this)
        liveEngine = GeminiLiveEngine(
            context = this,
            prefs = prefs,
            memoryDb = memoryDb,
            screenBridge = screenBridge,
            audioEngine = audioEngine
        )
        ocrEngine = OcrEngine(this)
        mcpServer = NovaMcpServer(
            prefs = prefs,
            memoryDb = memoryDb,
            screenBridge = screenBridge,
            liveEngine = liveEngine
        )
    }
}
