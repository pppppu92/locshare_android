package com.pppppu92.locshare.service

import com.pppppu92.locshare.network.SharedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveDetectionTest {

    private fun loc(id: String, tier: String?) = SharedLocation(id, id, 0.0, 0.0, 0.0, 0L, tier)

    @Test
    fun reportsOnlyOtherMembersThatLeftStationary() {
        val previous = mapOf("a" to "STATIONARY", "b" to "WALKING", "self" to "STATIONARY")
        val current = listOf(
            loc("a", "WALKING"), loc("b", "VEHICLE"), loc("self", "VEHICLE"), loc("c", "WALKING")
        )
        assertEquals(listOf("a"), detectStartedMoving(previous, current, "self").map { it.id })
    }

    @Test
    fun ignoresNullTier() {
        assertTrue(detectStartedMoving(mapOf("a" to "STATIONARY"), listOf(loc("a", null)), "self").isEmpty())
    }
}
