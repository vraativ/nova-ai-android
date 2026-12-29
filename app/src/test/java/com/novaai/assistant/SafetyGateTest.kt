package com.novaai.assistant

import com.novaai.assistant.automation.SafetyGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyGateTest {
    @Test
    fun confirmsRealSensitiveButtons() {
        assertTrue(SafetyGate.requiresConfirmation("Send", "android.widget.Button"))
        assertTrue(SafetyGate.requiresConfirmation("Proceed to Pay", "android.widget.Button"))
        assertTrue(SafetyGate.requiresConfirmation("Delete", "android.widget.Button"))
        assertTrue(SafetyGate.requiresConfirmation("भुगतान करें", "android.widget.Button"))
    }

    @Test
    fun ignoresLongChatPreviewsAndHarmlessLabels() {
        assertFalse(SafetyGate.requiresConfirmation("Settings", "android.widget.Button"))
        assertFalse(
            SafetyGate.requiresConfirmation(
                "Hey bro, can you please send me the PDF report when you reach home tonight? Thanks!",
                "android.widget.TextView"
            )
        )
        assertFalse(SafetyGate.requiresConfirmation("Line 1\nSend me details", "android.widget.TextView"))
    }
}
