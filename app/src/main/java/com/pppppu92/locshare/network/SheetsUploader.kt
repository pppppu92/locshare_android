package com.pppppu92.locshare.network

import android.util.Log
import com.pppppu92.locshare.data.LocationLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 共有用の端末の最新位置 (全ユーザー分を取得した際の1件)
 */
data class SharedLocation(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Double,
    val timestamp: Long,
    val tier: String? = null,
    val speedMps: Double? = null
)

/** シートの「場所」タブに登録された場所 (自宅・学校など) */
data class Place(val name: String, val latitude: Double, val longitude: Double, val radiusMeters: Double)

/** 全員の位置と登録された場所の取得結果。locations は result が OK のときだけ null でない */
data class FetchResult(
    val result: GasResult,
    val locations: List<SharedLocation>? = null,
    val places: List<Place> = emptyList()
)

/**
 * Google Apps Script (Web App) へ位置情報を送信・取得するクラス
 */
class SheetsUploader(
    // 設定画面での変更を即時反映するため、送信のたびに値を取得する
    private val webAppUrl: () -> String,
    private val userId: () -> String,
    private val userName: () -> String,
    private val client: OkHttpClient = sharedClient
) {

    /** 送信に必要な URL と表示名が設定されているか */
    val isConfigured: Boolean
        get() = webAppUrl().isNotBlank() && userName().isNotBlank()

    /**
     * 位置情報ログのうち最新の1件を、この端末の行として上書き送信する
     *
     * @return 送信成功(HTTP 2xx)または送信対象が空の場合は OK。URL未設定・表示名未設定・HTTP/通信エラー時は ERROR、
     *         GAS の実行数の超過は BUSY / QUOTA
     *         (呼び出し側はログを保持し、後で再送する)
     */
    suspend fun upload(logs: List<LocationLog>, tier: String, speedMps: Double? = null): GasResult = withContext(Dispatchers.IO) {
        if (logs.isEmpty()) return@withContext GasResult.OK
        val url = webAppUrl()
        if (url.isBlank()) {
            Log.w(TAG, "Sheets Web App URL is not configured. Please enter it on the settings screen.")
            return@withContext GasResult.ERROR
        }
        val name = userName()
        if (name.isBlank()) {
            Log.w(TAG, "Display name is not configured. Please enter it on the settings screen.")
            return@withContext GasResult.ERROR
        }

        try {
            // 不正な URL で例外が出てもサービスを落とさないよう、リクエスト構築も try 内で行う
            val requestBody = buildPayload(userId(), name, logs, tier, speedMps).toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(url)
                .post(requestBody)
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string()
                // GAS はスクリプトエラー時も HTTP 200 で HTML を返すため、本文の ok フラグで成否を判定する
                if (!response.isSuccessful || !isUploadAccepted(body)) {
                    return@use logFailure("upload location", response.code, body)
                }
                Log.i(TAG, "Successfully uploaded latest location")
                GasResult.OK
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error when uploading location", e)
            GasResult.ERROR
        }
    }

    /**
     * 全ユーザーの最新位置を取得する
     *
     * @return 取得できた一覧と結果。URL未設定・通信・HTTP・解析のエラー時は ERROR、GAS の実行数の超過は BUSY / QUOTA
     */
    suspend fun fetchLocations(): FetchResult = withContext(Dispatchers.IO) {
        val url = webAppUrl()
        if (url.isBlank()) return@withContext FetchResult(GasResult.ERROR)

        try {
            // OkHttp は GAS のリダイレクトをデフォルトで追従する
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string()
                // GAS のエラーページ (HTTP 200 の HTML) は JSON として解析できない
                val fetched = if (response.isSuccessful && body != null) {
                    try {
                        FetchResult(GasResult.OK, parseLocations(body), parsePlaces(body))
                    } catch (e: JSONException) {
                        null
                    }
                } else {
                    null
                }
                fetched ?: FetchResult(logFailure("fetch locations", response.code, body))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error when fetching locations", e)
            FetchResult(GasResult.ERROR)
        }
    }

    // 失敗の原因を判定し、未知の文言にも後から対応できるよう GAS のエラー文とともに記録する
    private fun logFailure(action: String, httpCode: Int, body: String?): GasResult {
        val result = classifyGasFailure(httpCode, body)
        Log.e(TAG, "Failed to $action. result=$result, HTTP code: $httpCode, message: ${gasErrorSummary(body)}")
        return result
    }

    companion object {
        private const val TAG = "SheetsUploader"

        /**
         * 全インスタンスで共有する HTTP クライアント (タイムアウトは 15 秒)
         */
        val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
        }

        /**
         * GAS の応答本文が送信成功を表すか判定する
         * JSON として解析でき "ok" が true の場合のみ成功。null・空・JSON でない本文は失敗
         */
        fun isUploadAccepted(body: String?): Boolean {
            if (body.isNullOrBlank()) return false
            return try {
                JSONObject(body).optBoolean("ok", false)
            } catch (e: JSONException) {
                false
            }
        }

        /**
         * 1端末分の最新位置を {"id","name","timestamp","latitude","longitude","accuracy","tier","speed"} 形式のJSON文字列に変換する
         * (logs は空でないこと。timestamp が最も大きいログのみを使う)
         * speed は speedMps が null でなく有限値のときのみ含める
         */
        fun buildPayload(
            id: String,
            name: String,
            logs: List<LocationLog>,
            tier: String,
            speedMps: Double? = null
        ): String {
            val latest = logs.maxByOrNull { it.timestamp }!!
            val payload = JSONObject()
                .put("id", id)
                .put("name", name)
                .put("timestamp", latest.timestamp)
                .put("latitude", latest.latitude)
                .put("longitude", latest.longitude)
                .put("accuracy", latest.accuracy.toDouble())
                .put("tier", tier)
            if (speedMps != null && speedMps.isFinite()) payload.put("speed", speedMps)
            return payload.toString()
        }

        /**
         * {"locations":[...]} 形式のJSON文字列を [SharedLocation] の一覧に変換する
         * 緯度・経度が欠けている (NaN) エントリはスキップする。"locations" が無い場合は空リスト
         */
        fun parseLocations(json: String): List<SharedLocation> {
            val array: JSONArray = JSONObject(json).optJSONArray("locations") ?: return emptyList()
            val result = mutableListOf<SharedLocation>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val latitude = obj.optDouble("latitude", Double.NaN)
                val longitude = obj.optDouble("longitude", Double.NaN)
                if (latitude.isNaN() || longitude.isNaN()) continue
                result.add(
                    SharedLocation(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        latitude = latitude,
                        longitude = longitude,
                        accuracy = obj.optDouble("accuracy", 0.0),
                        timestamp = obj.optLong("timestamp"),
                        tier = obj.optString("tier").ifEmpty { null },
                        speedMps = if (obj.isNull("speed") || !obj.has("speed")) null
                        else obj.optDouble("speed", Double.NaN).takeIf { !it.isNaN() }
                    )
                )
            }
            return result
        }

        /**
         * JSON文字列の "places" を [Place] の一覧に変換する。古い GAS スクリプトで "places" が無い場合は空リスト
         * シートに手で書かれるため、名前が空、または緯度・経度・半径が数値でないエントリはスキップする
         */
        fun parsePlaces(json: String): List<Place> {
            val array = JSONObject(json).optJSONArray("places") ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val place = Place(
                    name = obj.optString("name"),
                    latitude = obj.optDouble("latitude", Double.NaN),
                    longitude = obj.optDouble("longitude", Double.NaN),
                    radiusMeters = obj.optDouble("radius", Double.NaN)
                )
                place.takeIf {
                    it.name.isNotBlank() && !it.latitude.isNaN() && !it.longitude.isNaN() && !it.radiusMeters.isNaN()
                }
            }
        }
    }
}
