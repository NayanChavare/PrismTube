package com.music.bitchord.ui.theme

import com.music.bitchord.ui.components.AndroidSwitchStyle
import com.music.bitchord.ui.components.resolveAndroidSwitchStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeExpressiveGateTest {

    @Test
    fun `expressive theme requires Android 12 or higher`() {
        assertFalse(isMaterialExpressiveSupported(29))
        assertFalse(isMaterialExpressiveSupported(30))
        assertTrue(isMaterialExpressiveSupported(31))
        assertTrue(isMaterialExpressiveSupported(34))
        assertTrue(isMaterialExpressiveSupported(35))
        assertTrue(isMaterialExpressiveSupported(36))
        assertTrue(isMaterialExpressiveSupported(37))
    }

    @Test
    fun `android switch style matches OS version`() {
        assertEquals(AndroidSwitchStyle.ANDROID_12, resolveAndroidSwitchStyle(29))
        assertEquals(AndroidSwitchStyle.ANDROID_12, resolveAndroidSwitchStyle(31))
        assertEquals(AndroidSwitchStyle.ANDROID_12, resolveAndroidSwitchStyle(32))
        assertEquals(AndroidSwitchStyle.MATERIAL_3, resolveAndroidSwitchStyle(33))
        assertEquals(AndroidSwitchStyle.MATERIAL_3, resolveAndroidSwitchStyle(35))
        assertEquals(AndroidSwitchStyle.EXPRESSIVE, resolveAndroidSwitchStyle(36))
        assertEquals(AndroidSwitchStyle.EXPRESSIVE, resolveAndroidSwitchStyle(37))
    }
}
