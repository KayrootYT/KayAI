package com.kayai.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneActionCommandRouterTest {
    private val apps = listOf(
        InstalledAppTarget("WhatsApp", "com.whatsapp"),
        InstalledAppTarget("Settings", "com.android.settings")
    )

    @Test fun resolvesEnglishLaunchCommandWithoutExecutingIt() {
        val result = PhoneActionCommandRouter.resolve("Open WhatsApp", apps)
        assertEquals("com.whatsapp", result.targets.single().packageName)
        assertTrue(result.message.contains("Confirm"))
    }

    @Test fun resolvesHindiSuffixCommand() {
        val result = PhoneActionCommandRouter.resolve("WhatsApp kholo", apps)
        assertEquals("com.whatsapp", result.targets.single().packageName)
    }

    @Test fun rejectsUnrecognizedOrUnknownCommands() {
        assertTrue(PhoneActionCommandRouter.resolve("send a message", apps).targets.isEmpty())
        assertTrue(PhoneActionCommandRouter.resolve("open Instagram", apps).targets.isEmpty())
    }
}
