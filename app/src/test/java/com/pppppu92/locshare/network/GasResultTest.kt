package com.pppppu92.locshare.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GasResultTest {

    private fun page(message: String) =
        "<!DOCTYPE html><html><head><style>body{margin:0}</style></head><body><div>$message</div></body></html>"

    private fun classify(message: String) = classifyGasFailure(200, page(message))

    @Test
    fun shortTermLimitsAreBusy() {
        listOf(
            "There are too many scripts running simultaneously for this Google user account.",
            "Service invoked too many times in a short time: Spreadsheet. Try Utilities.sleep(1000) between calls.",
            "Script invoked too many times per second for this Google user account.",
            "Lock timeout: another process was holding the lock for too long."
        ).forEach { assertEquals(it, GasResult.BUSY, classify(it)) }
        assertEquals(GasResult.BUSY, classifyGasFailure(429, null))
    }

    @Test
    fun dailyLimitsAreQuota() {
        listOf(
            "Service invoked too many times for one day: Spreadsheet.",
            "Service using too much computer time for one day.",
            "Exception: 1 日にサービス spreadsheet を実行した回数が多すぎます。"
        ).forEach { assertEquals(it, GasResult.QUOTA, classify(it)) }
    }

    @Test
    fun otherFailuresAreError() {
        assertEquals(GasResult.ERROR, classify("TypeError: Cannot read properties of undefined"))
        assertEquals(GasResult.ERROR, classifyGasFailure(500, null))
        assertEquals(GasResult.ERROR, classifyGasFailure(200, "{\"ok\":false}"))
    }

    @Test
    fun summaryKeepsMessageButNeverJson() {
        assertEquals("Some error", gasErrorSummary(page("Some error")))
        assertFalse(gasErrorSummary("{\"locations\":[{\"latitude\":35.5}]").contains("35.5"))
        assertTrue(gasErrorSummary(page("x".repeat(1000))).length <= 300)
    }
}
