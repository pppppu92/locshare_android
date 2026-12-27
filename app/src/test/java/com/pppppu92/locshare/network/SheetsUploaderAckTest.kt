package com.pppppu92.locshare.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GAS からの応答を成功(ack)とみなすかの判定テスト
 */
class SheetsUploaderAckTest {

    @Test(timeout = 5000)
    fun okTrueBodyIsAccepted() {
        assertTrue(SheetsUploader.isUploadAccepted("{\"ok\":true}"))
    }

    @Test(timeout = 5000)
    fun okFalseBodyIsRejected() {
        assertFalse(SheetsUploader.isUploadAccepted("{\"ok\":false}"))
    }

    @Test(timeout = 5000)
    fun emptyJsonObjectIsRejected() {
        assertFalse(SheetsUploader.isUploadAccepted("{}"))
    }

    @Test(timeout = 5000)
    fun blankBodyIsRejected() {
        assertFalse(SheetsUploader.isUploadAccepted(""))
    }

    @Test(timeout = 5000)
    fun nullBodyIsRejected() {
        assertFalse(SheetsUploader.isUploadAccepted(null))
    }

    @Test(timeout = 5000)
    fun htmlErrorPageIsRejected() {
        assertFalse(SheetsUploader.isUploadAccepted("<!DOCTYPE html><html>Error</html>"))
    }
}
