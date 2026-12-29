package com.pppppu92.locshare.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pppppu92.locshare.data.SettingsRepository
import com.pppppu92.locshare.network.GasResult
import com.pppppu92.locshare.network.Place
import com.pppppu92.locshare.network.SharedLocation
import com.pppppu92.locshare.network.SheetsUploader
import com.pppppu92.locshare.service.LocationForegroundService
import com.pppppu92.locshare.service.UploadStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 監視サービスの開始/停止、GAS URL・表示名の設定、共有位置の取得を扱う ViewModel
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)

    private val sheetsUploader = SheetsUploader(
        { settingsRepository.getGasUrl() },
        { settingsRepository.getDeviceId() },
        { settingsRepository.getUserName() }
    )

    // 監視サービスが起動中かどうかの状態
    val isServiceRunning: StateFlow<Boolean> = LocationForegroundService.isRunning

    // 位置情報の送信状態（未送信・最終送信時刻・連続失敗回数）
    val uploadStatus: StateFlow<UploadStatus> = LocationForegroundService.uploadStatus

    // 位置情報を取得できているか
    val locationAvailable: StateFlow<Boolean> = LocationForegroundService.locationAvailable

    private val _gasUrl = MutableStateFlow(settingsRepository.getGasUrl())
    val gasUrl: StateFlow<String> = _gasUrl.asStateFlow()

    private val _userName = MutableStateFlow(settingsRepository.getUserName())
    val userName: StateFlow<String> = _userName.asStateFlow()

    private val _moveNotificationEnabled = MutableStateFlow(settingsRepository.isMoveNotificationEnabled())
    val moveNotificationEnabled: StateFlow<Boolean> = _moveNotificationEnabled.asStateFlow()

    private val _mapCenter = MutableStateFlow(settingsRepository.getMapCenter())
    val mapCenter: StateFlow<String> = _mapCenter.asStateFlow()

    private val _mapAutoRefreshEnabled = MutableStateFlow(settingsRepository.isMapAutoRefreshEnabled())
    val mapAutoRefreshEnabled: StateFlow<Boolean> = _mapAutoRefreshEnabled.asStateFlow()

    /**
     * リモコン・画面操作の最終時刻。TV の自動更新の一時停止に使う
     */
    private val _lastInteractionAt = MutableStateFlow(System.currentTimeMillis())
    val lastInteractionAt: StateFlow<Long> = _lastInteractionAt.asStateFlow()

    // 全員の最新位置（マップ画面用）
    private val _locations = MutableStateFlow<List<SharedLocation>>(emptyList())
    val locations: StateFlow<List<SharedLocation>> = _locations.asStateFlow()

    // シートに登録された場所（マップ画面用）
    private val _places = MutableStateFlow<List<Place>>(emptyList())
    val places: StateFlow<List<Place>> = _places.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _loadError = MutableStateFlow<String?>(null)
    val loadError: StateFlow<String?> = _loadError.asStateFlow()

    // 位置の取得中のジョブと、連続で取得に失敗した回数、最後の結果
    private var loadJob: Job? = null
    private var loadFailures = 0
    private var lastLoadResult = GasResult.OK

    /**
     * 監視サービス (フォアグラウンドサービス) の開始 / 停止を切り替える
     */
    fun toggleMonitoringService() {
        val context = getApplication<Application>().applicationContext
        val intent = Intent(context, LocationForegroundService::class.java)
        if (isServiceRunning.value) {
            intent.action = LocationForegroundService.ACTION_STOP
            context.startService(intent)
        } else {
            intent.action = LocationForegroundService.ACTION_START
            context.startForegroundService(intent)
        }
    }

    // 記録中に送信先や表示名が変わったら、通常の間隔を待たずに送信させる
    private fun requestUploadIfRunning() {
        if (!isServiceRunning.value) return
        val context = getApplication<Application>()
        context.startService(
            Intent(context, LocationForegroundService::class.java).setAction(LocationForegroundService.ACTION_START)
        )
    }

    /**
     * GAS URL を検証して保存する
     *
     * @return 保存できた場合は true。形式が不正な場合は保存せず false
     */
    fun saveGasUrl(url: String): Boolean {
        if (!SettingsRepository.isValidGasUrl(url)) return false
        settingsRepository.setGasUrl(url)
        _gasUrl.value = settingsRepository.getGasUrl()
        requestUploadIfRunning()
        return true
    }

    /**
     * 地図の中心座標を検証して保存する。空文字の場合は中心指定を解除する
     *
     * @return 保存できた場合は true。形式が不正な場合は保存せず false
     */
    fun saveMapCenter(text: String): Boolean {
        if (!SettingsRepository.isValidMapCenter(text)) return false
        settingsRepository.setMapCenter(text)
        _mapCenter.value = settingsRepository.getMapCenter()
        return true
    }

    /**
     * 画面操作を記録する（最終操作時刻を現在時刻に更新する）
     */
    fun onUserInteraction() {
        _lastInteractionAt.value = System.currentTimeMillis()
    }

    /**
     * 表示名を保存する（前後の空白は除去される）
     */
    fun saveUserName(name: String) {
        settingsRepository.setUserName(name)
        _userName.value = settingsRepository.getUserName()
        requestUploadIfRunning()
    }

    /**
     * 他のメンバーの移動・到着通知のオン/オフを保存する
     */
    fun setMoveNotificationEnabled(enabled: Boolean) {
        settingsRepository.setMoveNotificationEnabled(enabled)
        _moveNotificationEnabled.value = enabled
    }

    /**
     * 地図の自動更新のオン/オフを保存する
     */
    fun setMapAutoRefreshEnabled(enabled: Boolean) {
        settingsRepository.setMapAutoRefreshEnabled(enabled)
        _mapAutoRefreshEnabled.value = enabled
    }

    /**
     * 次に地図を自動更新するまでの時間（ミリ秒）
     */
    fun nextMapRefreshMillis(): Long =
        mapRefreshMillis(
            _locations.value, settingsRepository.getDeviceId(), System.currentTimeMillis(), loadFailures, lastLoadResult
        )

    /**
     * 全員の最新位置を取得して [locations] を更新する
     * 取得中の再実行は無視し、失敗時は直前の結果を保持する
     *
     * @return 取得のジョブ（取得中なら実行中のジョブ）
     */
    fun refreshLocations(): Job {
        loadJob?.takeIf { it.isActive }?.let { return it }
        _isLoading.value = true
        return viewModelScope.launch {
            try {
                val fetched = sheetsUploader.fetchLocations()
                lastLoadResult = fetched.result
                val result = fetched.locations
                if (result == null) {
                    loadFailures += 1
                    _loadError.value = when (fetched.result) {
                        GasResult.QUOTA -> "GAS の1日の実行上限に達したため、位置情報を取得できません（回復まで最長で約24時間かかります）"
                        GasResult.BUSY -> "GAS が混雑しているため、位置情報を取得できませんでした（しばらく待ってから更新してください）"
                        else -> "位置情報を取得できませんでした（設定の URL を確認してください）"
                    }
                } else {
                    loadFailures = 0
                    _places.value = fetched.places
                    _locations.value = result
                    _loadError.value = null
                }
            } finally {
                _isLoading.value = false
            }
        }.also { loadJob = it }
    }
}
