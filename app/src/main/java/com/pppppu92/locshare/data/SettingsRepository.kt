package com.pppppu92.locshare.data

import android.content.Context
import java.text.Normalizer

/**
 * アプリ設定 (Google Apps Script Web App の URL) を SharedPreferences に保存するクラス
 */
class SettingsRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 保存済みの GAS Web App URL。未設定の場合は空文字 */
    fun getGasUrl(): String = prefs.getString(KEY_GAS_URL, "") ?: ""

    /** URL を [normalize] して保存する。呼び出し側で [isValidGasUrl] による検証を済ませること */
    fun setGasUrl(url: String) {
        prefs.edit().putString(KEY_GAS_URL, normalize(url)).apply()
    }

    /** ユーザーが入力した表示名。未設定の場合は空文字 */
    fun getUserName(): String = prefs.getString(KEY_USER_NAME, "") ?: ""

    /** 表示名を前後の空白を除いて保存する */
    fun setUserName(name: String) {
        prefs.edit().putString(KEY_USER_NAME, name.trim()).apply()
    }

    /** 他のメンバーの移動開始と、登録した場所への到着を通知するか。既定はオフ */
    fun isMoveNotificationEnabled(): Boolean = prefs.getBoolean(KEY_MOVE_NOTIFICATION, false)

    fun setMoveNotificationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MOVE_NOTIFICATION, enabled).apply()
    }

    /** 地図を自動更新するか。既定はオン */
    fun isMapAutoRefreshEnabled(): Boolean = prefs.getBoolean(KEY_MAP_AUTO_REFRESH, true)

    fun setMapAutoRefreshEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MAP_AUTO_REFRESH, enabled).apply()
    }

    /** この端末を識別する安定したランダムID。初回呼び出し時に生成して保存する */
    fun getDeviceId(): String {
        prefs.getString(KEY_DEVICE_ID, null)?.let { return it }
        val id = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, id).apply()
        return id
    }

    /** 保存済みの地図中心座標のテキスト ("lat,lon")。未設定の場合は空文字 */
    fun getMapCenter(): String = prefs.getString(KEY_MAP_CENTER, "") ?: ""

    /** 地図中心座標のテキストを [normalize] して保存する。呼び出し側で [isValidMapCenter] による検証を済ませること */
    fun setMapCenter(text: String) {
        prefs.edit().putString(KEY_MAP_CENTER, normalize(text)).apply()
    }

    companion object {
        private const val PREFS_NAME = "settings"
        private const val KEY_GAS_URL = "gas_url"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_MOVE_NOTIFICATION = "move_notification"
        private const val KEY_MAP_CENTER = "map_center"
        private const val KEY_MAP_AUTO_REFRESH = "map_auto_refresh"

        private const val GAS_URL_PREFIX = "https://script.google.com/"
        private const val GAS_URL_SUFFIX = "/exec"

        /** 日本語入力で混入しやすい全角英数記号を半角に変換 (NFKC) し、前後の空白を除く */
        fun normalize(url: String): String = Normalizer.normalize(url, Normalizer.Form.NFKC).trim()

        /**
         * "緯度,経度" 形式のテキスト (Google マップからのコピーを想定) を (lat, lon) に変換する。
         * 形式不正、または緯度 -90..90 / 経度 -180..180 の範囲外なら null
         */
        fun parseMapCenter(text: String): Pair<Double, Double>? {
            val parts = normalize(text).split(',')
            if (parts.size != 2) return null
            val lat = parts[0].trim().toDoubleOrNull() ?: return null
            val lon = parts[1].trim().toDoubleOrNull() ?: return null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return Pair(lat, lon)
        }

        /** 空 (未設定に戻す) または [parseMapCenter] で解析できるテキストのみ許可する */
        fun isValidMapCenter(text: String): Boolean =
            normalize(text).isEmpty() || parseMapCenter(text) != null

        /** 空 (未設定に戻す) または https://script.google.com/ で始まり /exec で終わる URL のみ許可する */
        fun isValidGasUrl(url: String): Boolean {
            val trimmed = normalize(url)
            return trimmed.isEmpty() ||
                (trimmed.startsWith(GAS_URL_PREFIX) && trimmed.endsWith(GAS_URL_SUFFIX))
        }
    }
}
