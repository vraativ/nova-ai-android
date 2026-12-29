package com.novaai.assistant.control

/**
 * Pure Kotlin (JVM unit-testable) zero-latency offline command router for Hindi, Hinglish, and English.
 * Executes device/screen/memory commands instantly even without a Gemini API key or internet.
 */
sealed class LocalCommand {
    data class Torch(val on: Boolean) : LocalCommand()
    data class Volume(val direction: String) : LocalCommand() // up, down, mute, unmute
    data class Media(val action: String) : LocalCommand() // play_pause, next, previous, stop
    data class OpenSettings(val section: String) : LocalCommand() // wifi, bluetooth, accessibility, app_info, main
    data class OpenApp(val appName: String) : LocalCommand()
    data class Navigate(val action: String) : LocalCommand() // back, home, recents, notifications, scroll_down, scroll_up, swipe_left, swipe_right
    data class ShowNumbers(val visible: Boolean) : LocalCommand()
    data class TapNumber(val number: Int) : LocalCommand()
    data class TapText(val target: String) : LocalCommand()
    data class TypeText(val text: String) : LocalCommand()
    data object ReadScreen : LocalCommand()
    data object ScreenOcr : LocalCommand()
    data object Battery : LocalCommand()
    data object DateTime : LocalCommand()
    data class SetAlarm(val hour: Int, val minute: Int) : LocalCommand()
    data class SaveMemory(val key: String, val value: String) : LocalCommand()
    data object RecallMemory : LocalCommand()
    data object None : LocalCommand()
}

object LocalCommandRouter {
    private val ALARM_REGEX = Regex("""(\d{1,2})[:.\s](\d{2})\s*(am|pm)?""", RegexOption.IGNORE_CASE)
    private val TAP_NUM_REGEX = Regex("""(?:tap|click|press|number|नंबर|टैप)\s*(?:number|नंबर|#)?\s*(\d{1,2})""", RegexOption.IGNORE_CASE)
    private val OPEN_APP_PREFIX = Regex("""^(?:open|launch|start|kholo|खोलो)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val OPEN_APP_SUFFIX = Regex("""^(.+?)\s+(?:open\s*karo|kholo|khol\s*do|खोलो|खोल\s*दो|चालू\s*करो)$""", RegexOption.IGNORE_CASE)
    private val TAP_TEXT_PREFIX = Regex("""^(?:tap|click|press|टैप|क्लिक)\s+(?:on\s+|par\s+)?(.+)$""", RegexOption.IGNORE_CASE)
    private val TYPE_TEXT_PREFIX = Regex("""^(?:type|write|likho|लिखो)\s+(.+)$""", RegexOption.IGNORE_CASE)

    fun parse(input: String): LocalCommand {
        val raw = input.trim()
        if (raw.isEmpty()) return LocalCommand.None
        val lower = raw.lowercase()

        // Torch / Flashlight
        if (containsAny(lower, "torch", "flashlight", "टॉर्च", "फ्लैशलाइट")) {
            return when {
                containsAny(lower, "off", "band", "बंद", "bujha") -> LocalCommand.Torch(false)
                else -> LocalCommand.Torch(true)
            }
        }

        // Volume
        if (containsAny(lower, "volume", "awaz", "आवाज", "आवाज़", "sound")) {
            return when {
                containsAny(lower, "unmute", "अनम्यूट") -> LocalCommand.Volume("unmute")
                containsAny(lower, "mute", "silent", "म्यूट", "चुप") -> LocalCommand.Volume("mute")
                containsAny(lower, "up", "increase", "raise", "badha", "zyada", "बढ़ा", "तेज़", "तेज", "ज्यादा") -> LocalCommand.Volume("up")
                containsAny(lower, "down", "decrease", "lower", "kam", "dheere", "कम", "धीमी") -> LocalCommand.Volume("down")
                else -> LocalCommand.Volume("up")
            }
        }

        // Media controls
        if (containsAny(lower, "next song", "agla gaana", "next track", "अगला गाना")) return LocalCommand.Media("next")
        if (containsAny(lower, "previous song", "pichla gaana", "पिछला गाना")) return LocalCommand.Media("previous")
        if (containsAny(lower, "pause music", "pause song", "gaana roko", "play music", "गाना रोको")) return LocalCommand.Media("play_pause")

        // Battery & Time
        if (containsAny(lower, "battery", "बैटरी", "charge kitna")) return LocalCommand.Battery
        if (containsAny(lower, "time kya", "what time", "kitne baje", "समय क्या", "तारीख", "today date", "aaj ki date")) return LocalCommand.DateTime

        // Alarm
        if (containsAny(lower, "alarm", "अलार्म")) {
            val match = ALARM_REGEX.find(lower)
            if (match != null) {
                var hour = match.groupValues[1].toIntOrNull() ?: return LocalCommand.None
                val min = match.groupValues[2].toIntOrNull() ?: return LocalCommand.None
                val ampm = match.groupValues[3].lowercase()
                if (ampm == "pm" && hour in 1..11) hour += 12
                if (ampm == "am" && hour == 12) hour = 0
                if (hour in 0..23 && min in 0..59) {
                    return LocalCommand.SetAlarm(hour, min)
                }
            }
        }

        // Specific System Settings
        if (containsAny(lower, "restricted setting", "app info", "allow restricted")) return LocalCommand.OpenSettings("app_info")
        if (containsAny(lower, "accessibility setting", "screen control setting")) return LocalCommand.OpenSettings("accessibility")
        if (containsAny(lower, "wifi setting", "wi-fi setting", "वाईफाई सेटिंग")) return LocalCommand.OpenSettings("wifi")
        if (containsAny(lower, "bluetooth setting", "ब्लूटूथ सेटिंग")) return LocalCommand.OpenSettings("bluetooth")

        // Numbered labels
        if (containsAny(lower, "hide number", "numbers off", "number hatao", "नंबर हटाओ")) return LocalCommand.ShowNumbers(false)
        if (containsAny(lower, "show number", "number dikhao", "नंबर दिखाओ")) return LocalCommand.ShowNumbers(true)

        TAP_NUM_REGEX.find(raw)?.let { m ->
            val n = m.groupValues[1].toIntOrNull()
            if (n != null && n in 1..99) return LocalCommand.TapNumber(n)
        }

        // Screen Reading & OCR
        if (containsAny(lower, "screen ocr", "ocr karo", "scan screen", "स्क्रीन स्कैन")) return LocalCommand.ScreenOcr
        if (containsAny(lower, "read screen", "screen padho", "screen par kya", "स्क्रीन पढ़ो")) return LocalCommand.ReadScreen

        // Navigation & Scroll
        if (containsAny(lower, "scroll down", "niche scroll", "neeche scroll", "नीचे स्क्रॉल", "niche karo")) return LocalCommand.Navigate("scroll_down")
        if (containsAny(lower, "scroll up", "upar scroll", "ऊपर स्क्रॉल", "upar karo")) return LocalCommand.Navigate("scroll_up")
        if (containsAny(lower, "swipe left", "left swipe")) return LocalCommand.Navigate("swipe_left")
        if (containsAny(lower, "swipe right", "right swipe")) return LocalCommand.Navigate("swipe_right")
        if (lower == "back" || containsAny(lower, "go back", "piche jao", "पीछे जाओ", "back karo")) return LocalCommand.Navigate("back")
        if (lower == "home" || containsAny(lower, "go home", "home screen", "होम स्क्रीन")) return LocalCommand.Navigate("home")
        if (containsAny(lower, "recents", "recent apps", "रीसेंट")) return LocalCommand.Navigate("recents")
        if (containsAny(lower, "open notification", "notification panel", "नोटिफिकेशन पैनल")) return LocalCommand.Navigate("notifications")

        // Memory
        if (containsAny(lower, "memory dikhao", "show memory", "kya yaad hai", "recall memory", "मेमोरी दिखाओ")) {
            return LocalCommand.RecallMemory
        }
        if (lower.startsWith("remember ") || containsAny(lower, "yaad rakhna", "याद रखना")) {
            val cleaned = raw
                .replace(Regex("""^(?:remember\s+that\s+|remember\s+)""", RegexOption.IGNORE_CASE), "")
                .trim()
            val kv = if (cleaned.contains(":")) {
                cleaned.substringBefore(":").trim() to cleaned.substringAfter(":").trim()
            } else {
                "note_${System.currentTimeMillis() % 10000}" to cleaned
            }
            if (kv.second.isNotEmpty()) return LocalCommand.SaveMemory(kv.first, kv.second)
        }

        // Type text
        TYPE_TEXT_PREFIX.find(raw)?.let { m ->
            val text = m.groupValues[1].trim()
            if (text.isNotEmpty()) return LocalCommand.TypeText(text)
        }

        // Tap text
        TAP_TEXT_PREFIX.find(raw)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) return LocalCommand.TapText(target)
        }

        // Open app (prefix or suffix Hindi/Hinglish)
        OPEN_APP_PREFIX.find(raw)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty() && !target.equals("numbers", true)) {
                return if (target.equals("settings", true)) LocalCommand.OpenSettings("main")
                else LocalCommand.OpenApp(target)
            }
        }
        OPEN_APP_SUFFIX.find(raw)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) {
                return if (target.equals("settings", true) || target.equals("सेटिंग्स", true)) {
                    LocalCommand.OpenSettings("main")
                } else LocalCommand.OpenApp(target)
            }
        }

        return LocalCommand.None
    }

    private fun containsAny(text: String, vararg terms: String): Boolean {
        return terms.any { text.contains(it) }
    }
}
