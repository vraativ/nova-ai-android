package com.novaai.assistant

import com.novaai.assistant.control.LocalCommand
import com.novaai.assistant.control.LocalCommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandRouterTest {
    @Test
    fun parsesTorchInHindiHinglishEnglish() {
        assertEquals(LocalCommand.Torch(true), LocalCommandRouter.parse("torch jalao"))
        assertEquals(LocalCommand.Torch(false), LocalCommandRouter.parse("flashlight band karo"))
        assertEquals(LocalCommand.Torch(false), LocalCommandRouter.parse("टॉर्च बंद"))
    }

    @Test
    fun parsesAppOpeningAndSettings() {
        assertEquals(LocalCommand.OpenApp("YouTube"), LocalCommandRouter.parse("YouTube kholo"))
        assertEquals(LocalCommand.OpenApp("WhatsApp"), LocalCommandRouter.parse("open WhatsApp"))
        assertEquals(LocalCommand.OpenSettings("app_info"), LocalCommandRouter.parse("allow restricted settings"))
        assertEquals(LocalCommand.OpenSettings("wifi"), LocalCommandRouter.parse("wifi settings"))
    }

    @Test
    fun parsesVolumeBatteryAlarmAndNumbers() {
        assertEquals(LocalCommand.Volume("up"), LocalCommandRouter.parse("volume badhao"))
        assertEquals(LocalCommand.Volume("mute"), LocalCommandRouter.parse("mute volume"))
        assertEquals(LocalCommand.Battery, LocalCommandRouter.parse("battery kitna hai"))
        assertEquals(LocalCommand.SetAlarm(7, 30), LocalCommandRouter.parse("alarm lagao 7:30 am"))
        assertEquals(LocalCommand.SetAlarm(19, 15), LocalCommandRouter.parse("set alarm 7:15 pm"))
        assertEquals(LocalCommand.ShowNumbers(true), LocalCommandRouter.parse("number dikhao"))
        assertEquals(LocalCommand.TapNumber(3), LocalCommandRouter.parse("tap number 3"))
    }

    @Test
    fun parsesMemoryAndNavigation() {
        val mem = LocalCommandRouter.parse("remember city: Lucknow")
        assertTrue(mem is LocalCommand.SaveMemory)
        assertEquals("city", (mem as LocalCommand.SaveMemory).key)
        assertEquals("Lucknow", mem.value)

        assertEquals(LocalCommand.Navigate("scroll_down"), LocalCommandRouter.parse("niche scroll karo"))
        assertEquals(LocalCommand.Navigate("back"), LocalCommandRouter.parse("go back"))
        assertEquals(LocalCommand.ScreenOcr, LocalCommandRouter.parse("scan screen"))
    }
}
