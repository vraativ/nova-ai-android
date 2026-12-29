package com.novaai.assistant.automation

import com.novaai.assistant.core.PendingSafetyAction
import com.novaai.assistant.core.ScreenNodeInfo
import kotlinx.coroutines.flow.StateFlow

interface ScreenControlBridge {
    val activeNumberedNodes: StateFlow<List<ScreenNodeInfo>>
    val numbersVisible: StateFlow<Boolean>

    fun isSupported(): Boolean
    fun isEnabled(): Boolean
    fun readScreenNodes(): List<ScreenNodeInfo>
    fun setNumberOverlay(visible: Boolean): List<ScreenNodeInfo>
    fun tapByVoiceText(query: String, onNeedConfirm: (PendingSafetyAction) -> Unit): String
    fun tapByNumber(number: Int, onNeedConfirm: (PendingSafetyAction) -> Unit): String
    fun scrollDown(): Boolean
    fun scrollUp(): Boolean
    fun goBack(): Boolean
    fun goHome(): Boolean
}
