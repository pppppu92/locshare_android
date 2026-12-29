package com.pppppu92.locshare.ui

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvMapKeysTest {

    private val actions = mutableListOf<String>()
    private val keys = TvMapKeys(
        onPan = { x, y -> actions += "pan $x,$y" },
        onZoom = { actions += "zoom $it" }
    )

    private fun down(keyCode: Int, repeatCount: Int = 0) = keys.handle(keyCode, true, repeatCount)
    private fun up(keyCode: Int) = keys.handle(keyCode, false, 0)

    @Test
    fun dpadPansOnEachDownIncludingRepeats() {
        down(KeyEvent.KEYCODE_DPAD_RIGHT)
        down(KeyEvent.KEYCODE_DPAD_RIGHT, 1)
        up(KeyEvent.KEYCODE_DPAD_RIGHT)
        down(KeyEvent.KEYCODE_DPAD_LEFT)
        down(KeyEvent.KEYCODE_DPAD_UP)
        down(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(listOf("pan 1,0", "pan 1,0", "pan -1,0", "pan 0,-1", "pan 0,1"), actions)
    }

    @Test
    fun centerZoomsInAndHoldingZoomsOutContinuously() {
        val center = KeyEvent.KEYCODE_DPAD_CENTER
        down(center)
        up(center)
        down(center)
        // 1・9・17 回目のリピートで縮小し、離しても拡大しない
        for (repeat in 1..17) down(center, repeat)
        up(center)
        down(center)
        up(center)
        assertEquals(listOf("zoom 1", "zoom -1", "zoom -1", "zoom -1", "zoom 1"), actions)
    }

    @Test
    fun otherKeysAreNotConsumed() {
        assertFalse(down(KeyEvent.KEYCODE_BACK))
        assertTrue(down(KeyEvent.KEYCODE_DPAD_UP))
    }
}
