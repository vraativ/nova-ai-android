package com.novaai.assistant.automation

import com.novaai.assistant.core.PendingSafetyAction
import com.novaai.assistant.core.ScreenNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Play Protect / WhatsApp-safe VoiceLite stub.
 * Declares ZERO Accessibility, SMS, or NotificationListener permissions.
 */
object PlatformScreenBridge : ScreenControlBridge {
    private val _empty = MutableStateFlow<List<ScreenNodeInfo>>(emptyList())
    override val activeNumberedNodes: StateFlow<List<ScreenNodeInfo>> = _empty.asStateFlow()

    private val _visible = MutableStateFlow(false)
    override val numbersVisible: StateFlow<Boolean> = _visible.asStateFlow()

    override fun isSupported(): Boolean = false
    override fun isEnabled(): Boolean = false
    override fun readScreenNodes(): List<ScreenNodeInfo> = emptyList()
    override fun setNumberOverlay(visible: Boolean): List<ScreenNodeInfo> = emptyList()

    override fun tapByVoiceText(query: String, onNeedConfirm: (PendingSafetyAction) -> Unit): String {
        return "Screen control is disabled in VoiceLite (install sideload flavor for Accessibility control)."
    }

    override fun tapByNumber(number: Int, onNeedConfirm: (PendingSafetyAction) -> Unit): String {
        return "Screen control is disabled in VoiceLite."
    }

    override fun scrollDown(): Boolean = false
    override fun scrollUp(): Boolean = false
    override fun goBack(): Boolean = false
    override fun goHome(): Boolean = false
}
