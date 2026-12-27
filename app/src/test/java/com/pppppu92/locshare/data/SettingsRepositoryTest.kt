package com.pppppu92.locshare.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {

    @Test
    fun acceptsGasExecUrlAndEmpty() {
        assertTrue(SettingsRepository.isValidGasUrl("https://script.google.com/macros/s/AKfy123/exec"))
        assertTrue(SettingsRepository.isValidGasUrl("  https://script.google.com/macros/s/AKfy123/exec  "))
        assertTrue(SettingsRepository.isValidGasUrl(""))
    }

    @Test
    fun normalizesFullWidthInput() {
        val fullWidth = "ｈｔｔｐｓ：／／script．google．com／macros／s／ＡＢ１／exec "
        assertEquals("https://script.google.com/macros/s/AB1/exec", SettingsRepository.normalize(fullWidth))
        assertTrue(SettingsRepository.isValidGasUrl(fullWidth))
    }

    @Test
    fun rejectsNonGasUrls() {
        assertFalse(SettingsRepository.isValidGasUrl("http://script.google.com/macros/s/AKfy123/exec"))
        assertFalse(SettingsRepository.isValidGasUrl("https://example.com/macros/s/AKfy123/exec"))
        assertFalse(SettingsRepository.isValidGasUrl("https://script.google.com/macros/s/AKfy123/dev"))
        assertFalse(SettingsRepository.isValidGasUrl("https://script.google.com.evil.com/exec"))
    }

    @Test
    fun parsesMapCenterText() {
        assertEquals(Pair(35.681236, 139.767125), SettingsRepository.parseMapCenter("35.681236, 139.767125"))
        assertEquals(Pair(35.68, 139.76), SettingsRepository.parseMapCenter("３５．６８，１３９．７６"))
        assertEquals(null, SettingsRepository.parseMapCenter("91,0"))
        assertEquals(null, SettingsRepository.parseMapCenter("35.6"))
        assertEquals(null, SettingsRepository.parseMapCenter("abc,1"))
        assertTrue(SettingsRepository.isValidMapCenter(""))
        assertFalse(SettingsRepository.isValidMapCenter("abc"))
    }
}
