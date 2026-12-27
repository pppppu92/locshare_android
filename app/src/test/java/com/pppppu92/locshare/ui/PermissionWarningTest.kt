package com.pppppu92.locshare.ui

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionWarningTest {

    @Test
    fun asksForForegroundPermissionsFirst() {
        assertTrue(permissionWarning(false, true, false)!!.contains("通知権限"))
        assertTrue(permissionWarning(true, false, false)!!.contains("通知権限"))
    }

    @Test
    fun asksForBackgroundLocationOnlyWhenItIsTheOnlyOneMissing() {
        assertTrue(permissionWarning(true, true, false)!!.contains("常に許可"))
        assertNull(permissionWarning(true, true, true))
    }
}
