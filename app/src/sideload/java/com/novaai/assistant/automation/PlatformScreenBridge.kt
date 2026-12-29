package com.novaai.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import com.novaai.assistant.core.PendingSafetyAction
import com.novaai.assistant.core.ScreenNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object PlatformScreenBridge : ScreenControlBridge {
    private val _activeNumberedNodes = MutableStateFlow<List<ScreenNodeInfo>>(emptyList())
    override val activeNumberedNodes: StateFlow<List<ScreenNodeInfo>> = _activeNumberedNodes.asStateFlow()

    private val _numbersVisible = MutableStateFlow(false)
    override val numbersVisible: StateFlow<Boolean> = _numbersVisible.asStateFlow()

    override val enabledFlow: StateFlow<Boolean> = NovaAccessibilityService.enabledFlow

    override fun isSupported(): Boolean = true
    override fun isEnabled(): Boolean = NovaAccessibilityService.instance.value != null

    override fun readScreenNodes(): List<ScreenNodeInfo> {
        val svc = NovaAccessibilityService.instance.value ?: return emptyList()
        val nodes = svc.scanVisibleControls()
        if (_numbersVisible.value) _activeNumberedNodes.value = nodes
        return nodes
    }

    override fun setNumberOverlay(visible: Boolean): List<ScreenNodeInfo> {
        if (!visible) {
            _numbersVisible.value = false
            _activeNumberedNodes.value = emptyList()
            return emptyList()
        }
        val svc = NovaAccessibilityService.instance.value ?: return emptyList()
        val nodes = svc.scanVisibleControls(maxNodes = 40)
        _activeNumberedNodes.value = nodes
        _numbersVisible.value = nodes.isNotEmpty()
        return nodes
    }

    override fun tapByVoiceText(query: String, onNeedConfirm: (PendingSafetyAction) -> Unit): String {
        val svc = NovaAccessibilityService.instance.value
            ?: return "Enable Nova AI Screen Control in Accessibility Settings first."
        val nodes = svc.scanVisibleControls()
        return when (val result = CrossScriptMatcher.match(query, nodes)) {
            is MatchOutcome.NotFound -> "No visible control matched '$query'. Try saying 'show numbers'."
            is MatchOutcome.Ambiguous -> {
                _activeNumberedNodes.value = nodes.take(40)
                _numbersVisible.value = true
                "Multiple matches for '$query' (${result.candidates.size}). Showing numbers — say 'tap number X'."
            }
            is MatchOutcome.Exact -> executeWithSafety(svc, result.node, result.reason, onNeedConfirm)
        }
    }

    override fun tapByNumber(number: Int, onNeedConfirm: (PendingSafetyAction) -> Unit): String {
        val svc = NovaAccessibilityService.instance.value
            ?: return "Enable Nova AI Screen Control in Accessibility Settings first."
        val node = _activeNumberedNodes.value.firstOrNull { it.number == number }
            ?: return "Number $number not found. Say 'show numbers' first."
        return executeWithSafety(svc, node, "number-$number", onNeedConfirm)
    }

    private fun executeWithSafety(
        svc: NovaAccessibilityService,
        node: ScreenNodeInfo,
        via: String,
        onNeedConfirm: (PendingSafetyAction) -> Unit
    ): String {
        if (SafetyGate.requiresConfirmation(node.label, node.className)) {
            onNeedConfirm(
                PendingSafetyAction(
                    token = SafetyGate.mintToken(),
                    actionTitle = "Confirm Screen Tap",
                    targetLabel = node.label,
                    reason = SafetyGate.describeReason(node.label),
                    execute = {
                        svc.tapNodeOrPoint(node.centerX, node.centerY)
                        _numbersVisible.value = false
                        _activeNumberedNodes.value = emptyList()
                    }
                )
            )
            return "Waiting for your confirmation before tapping '${node.label}'."
        }
        val ok = svc.tapNodeOrPoint(node.centerX, node.centerY)
        _numbersVisible.value = false
        _activeNumberedNodes.value = emptyList()
        return if (ok) "Tapped '${node.label}' ($via)." else "Failed to tap '${node.label}'."
    }

    override fun typeText(text: String): String {
        val svc = NovaAccessibilityService.instance.value
            ?: return "Enable Nova AI Screen Control in Accessibility Settings first."
        return svc.typeTextIntoFocused(text)
    }

    override fun scrollDown(): Boolean = NovaAccessibilityService.instance.value?.scrollVertical(forward = true) ?: false
    override fun scrollUp(): Boolean = NovaAccessibilityService.instance.value?.scrollVertical(forward = false) ?: false
    override fun swipeHorizontal(left: Boolean): Boolean =
        NovaAccessibilityService.instance.value?.swipeHorizontal(left) ?: false
    override fun goBack(): Boolean =
        NovaAccessibilityService.instance.value?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ?: false
    override fun goHome(): Boolean =
        NovaAccessibilityService.instance.value?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) ?: false
    override fun openRecents(): Boolean =
        NovaAccessibilityService.instance.value?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS) ?: false
    override fun openNotifications(): Boolean =
        NovaAccessibilityService.instance.value?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) ?: false

    override suspend fun captureScreenshotBitmap(): Bitmap? =
        NovaAccessibilityService.instance.value?.captureBitmap()
}
