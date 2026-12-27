package com.pppppu92.locshare.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class MonitoringNotificationTextTest {

    private val tokyo = TimeZone.getTimeZone("Asia/Tokyo")

    @Test(timeout = 5000)
    fun unavailableLocationShowsWarning() {
        val text = LocationForegroundService.monitoringNotificationText(false, UploadStatus(), tokyo)
        assertTrue(text.contains("位置情報を取得できません"))
    }

    @Test(timeout = 5000)
    fun neverUploadedShowsRecordingOnly() {
        assertEquals(
            "位置情報を記録中",
            LocationForegroundService.monitoringNotificationText(true, UploadStatus(), tokyo)
        )
    }

    @Test(timeout = 5000)
    fun okShowsLastSuccessTimeInJst() {
        val text = LocationForegroundService.monitoringNotificationText(
            true,
            UploadStatus().next(true, 1_700_000_000_000L),
            tokyo
        )
        assertTrue(text.contains("07:13"))
    }

    @Test(timeout = 5000)
    fun failingShowsFailureCount() {
        val text = LocationForegroundService.monitoringNotificationText(true, UploadStatus(0, 10, 3), tokyo)
        assertTrue(text.contains("送信失敗"))
    }
}
