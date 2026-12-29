package com.novaai.assistant

import com.novaai.assistant.automation.CrossScriptMatcher
import com.novaai.assistant.automation.MatchOutcome
import com.novaai.assistant.core.ScreenNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossScriptMatcherTest {
    private val sampleNodes = listOf(
        ScreenNodeInfo(1, "Search", "android.widget.Button", true, 0, 0, 100, 100),
        ScreenNodeInfo(2, "Settings", "android.widget.Button", true, 0, 120, 100, 200),
        ScreenNodeInfo(3, "Rahul Sharma", "android.widget.TextView", true, 0, 220, 300, 280),
        ScreenNodeInfo(4, "Send", "android.widget.Button", true, 200, 500, 300, 560),
        ScreenNodeInfo(5, "Open", "android.widget.Button", true, 0, 600, 100, 660),
        ScreenNodeInfo(6, "Open", "android.widget.Button", true, 0, 700, 100, 760)
    )

    @Test
    fun exactAndRoleStrippedMatchWorks() {
        val result = CrossScriptMatcher.match("settings button", sampleNodes)
        assertTrue(result is MatchOutcome.Exact)
        assertEquals("Settings", (result as MatchOutcome.Exact).node.label)
    }

    @Test
    fun devanagariMatchesEnglishControl() {
        val result = CrossScriptMatcher.match("सेटिंग्स", sampleNodes)
        assertTrue(result is MatchOutcome.Exact)
        assertEquals("Settings", (result as MatchOutcome.Exact).node.label)
    }

    @Test
    fun hindiNameMatchesLatinName() {
        val result = CrossScriptMatcher.match("राहुल शर्मा", sampleNodes)
        assertTrue(result is MatchOutcome.Exact)
        assertEquals("Rahul Sharma", (result as MatchOutcome.Exact).node.label)
    }

    @Test
    fun ambiguousDuplicateLabelsRejectGuess() {
        val result = CrossScriptMatcher.match("Open", sampleNodes)
        assertTrue(result is MatchOutcome.Ambiguous)
        assertEquals(2, (result as MatchOutcome.Ambiguous).candidates.size)
    }
}
