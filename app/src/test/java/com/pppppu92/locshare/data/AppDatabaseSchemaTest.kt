package com.pppppu92.locshare.data

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppDatabaseSchemaTest {

    @Test
    fun currentSchemaIsExported() {
        // 単体テストの作業ディレクトリは app モジュール直下
        val schema = File("schemas/com.pppppu92.locshare.data.AppDatabase/3.json")
        assertTrue(schema.exists())
        assertTrue(schema.readText().contains("\"tableName\": \"location_logs\""))
    }
}
