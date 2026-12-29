package com.pppppu92.locshare.network

import com.pppppu92.locshare.data.LocationLog
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetsUploaderTest {

    @Test
    fun buildPayload_usesLatestLogOnly() {
        val logs = listOf(
            LocationLog(latitude = 35.0, longitude = 139.0, accuracy = 5f, timestamp = 1000L),
            LocationLog(latitude = 36.0, longitude = 140.0, accuracy = 10f, timestamp = 2000L)
        )

        val json = JSONObject(SheetsUploader.buildPayload("dev1", "Taro", logs, "VEHICLE"))

        assertEquals("dev1", json.getString("id"))
        assertEquals("Taro", json.getString("name"))
        assertEquals(2000L, json.getLong("timestamp"))
        assertEquals(36.0, json.getDouble("latitude"), 0.0)
        assertEquals(140.0, json.getDouble("longitude"), 0.0)
        assertEquals(10.0, json.getDouble("accuracy"), 0.0)
        assertEquals("VEHICLE", json.getString("tier"))
    }

    @Test
    fun buildPayload_includesSpeedOnlyWhenKnown() {
        val logs = listOf(LocationLog(latitude = 35.0, longitude = 139.0, accuracy = 5f, timestamp = 1000L))

        val withSpeed = JSONObject(SheetsUploader.buildPayload("dev1", "Taro", logs, "VEHICLE", 3.5))
        assertEquals(3.5, withSpeed.getDouble("speed"), 0.0)

        val withoutSpeed = JSONObject(SheetsUploader.buildPayload("dev1", "Taro", logs, "VEHICLE", null))
        assertFalse(withoutSpeed.has("speed"))
    }

    @Test
    fun parseLocations_readsSpeedAsNullWhenAbsent() {
        val input = """{"locations":[
            {"id":"dev1","name":"Taro","timestamp":2000,"latitude":35.5,"longitude":139.5,"speed":4.2},
            {"id":"dev2","name":"Hana","timestamp":2500,"latitude":34.0,"longitude":135.0,"speed":null},
            {"id":"dev3","name":"Jiro","timestamp":3000,"latitude":36.0,"longitude":140.0}
        ]}"""

        val result = SheetsUploader.parseLocations(input)

        assertEquals(4.2, result[0].speedMps!!, 0.0)
        assertEquals(null, result[1].speedMps)
        assertEquals(null, result[2].speedMps)
    }

    @Test
    fun parseLocations_skipsEntriesWithoutLatitude() {
        val input = """{"locations":[
            {"id":"dev1","name":"Taro","timestamp":2000,"latitude":35.5,"longitude":139.5,"accuracy":4.0,"tier":"STATIONARY"},
            {"id":"dev3","name":"Jiro","timestamp":2500,"latitude":34.0,"longitude":135.0},
            {"id":"dev2","name":"Hana","timestamp":3000,"longitude":140.0}
        ]}"""

        val result = SheetsUploader.parseLocations(input)

        assertEquals(2, result.size)
        assertEquals(
            SharedLocation("dev1", "Taro", 35.5, 139.5, 4.0, 2000L, "STATIONARY"),
            result[0]
        )
        assertEquals(null, result[1].tier)
    }

    @Test
    fun parseLocations_returnsEmptyWhenLocationsMissing() {
        assertTrue(SheetsUploader.parseLocations("{}").isEmpty())
    }

    @Test
    fun parsePlaces_skipsInvalidRowsAndAcceptsOldScript() {
        val input = """{"locations":[],"places":[
            {"name":"自宅","latitude":35.5,"longitude":139.5,"radius":150},
            {"name":"","latitude":35.5,"longitude":139.5,"radius":150},
            {"name":"学校","latitude":null,"longitude":139.5,"radius":150},
            {"name":"職場","latitude":35.5,"longitude":139.5,"radius":null}
        ]}"""

        assertEquals(listOf(Place("自宅", 35.5, 139.5, 150.0)), SheetsUploader.parsePlaces(input))
        // 古い GAS スクリプトは places を返さない
        assertTrue(SheetsUploader.parsePlaces("""{"locations":[]}""").isEmpty())
    }
}
