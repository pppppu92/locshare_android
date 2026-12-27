package com.pppppu92.locshare.ui

import com.pppppu92.locshare.network.GasResult
import com.pppppu92.locshare.network.SharedLocation
import org.junit.Assert.assertEquals
import org.junit.Test

class MapRefreshTest {

    private val now = 10_000_000_000L

    private fun member(id: String, tier: String, age: Long) =
        SharedLocation(id, id, 0.0, 0.0, 1.0, now - age, tier)

    private fun wait(vararg members: SharedLocation, failures: Int = 0) =
        mapRefreshMillis(members.toList(), "me", now, failures)

    @Test
    fun refreshesFasterOnlyWhileAnotherMemberIsInAVehicle() {
        assertEquals(30_000L, wait(member("a", "VEHICLE", 20_000L)))
        assertEquals(60_000L, wait(member("me", "VEHICLE", 0L), member("a", "WALKING", 0L)))
        assertEquals(60_000L, wait(member("a", "VEHICLE", 6 * 60_000L)))
    }

    @Test
    fun backsOffOnFailures() {
        assertEquals(60_000L, wait(member("a", "VEHICLE", 0L), failures = 1))
        assertEquals(600_000L, wait(failures = 10))
        assertEquals(600_000L, mapRefreshMillis(emptyList(), "me", now, 1, GasResult.QUOTA))
    }
}
