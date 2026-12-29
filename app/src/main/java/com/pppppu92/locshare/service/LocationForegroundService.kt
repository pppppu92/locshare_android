package com.pppppu92.locshare.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pppppu92.locshare.MainActivity
import com.pppppu92.locshare.data.AppDatabase
import com.pppppu92.locshare.data.LocationLog
import com.pppppu92.locshare.data.LocationLogDao
import com.pppppu92.locshare.data.SettingsRepository
import com.pppppu92.locshare.network.GasResult
import com.pppppu92.locshare.network.SharedLocation
import com.pppppu92.locshare.network.SheetsUploader
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 位置情報の記録を維持するためのフォアグラウンドサービス
 * 監視中は位置情報を記録し、保留中の記録を一定間隔でGoogle Sheetsへアップロードする
 */
class LocationForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationLogDao: LocationLogDao
    private lateinit var sheetsUploader: SheetsUploader
    private lateinit var settingsRepository: SettingsRepository
    // 測位の記録と段階判定のロック (通信中は握らない)
    private val recordMutex = Mutex()
    // 送信と移動確認のロック
    private val uploadMutex = Mutex()
    // 前回メンバーの移動を確認した時刻 (uploadMutex 内でのみ更新)
    private var lastMemberCheckAt = 0L
    // 位置更新の登録・解除と稼働フラグの変更をまとめて行うためのロック
    private val registrationLock = Any()
    // 送信間隔を待たずにアップロードするか (開始時と段階の変化時に立て、送信の直前に下ろす)
    @Volatile private var forceUpload = false
    // 移動速度の段階 (recordMutex 内でのみ更新。stopMonitoring でのリセットを除く)
    @Volatile private var tierState = TierState()
    @Volatile private var activeTier = SpeedTier.WALKING
    // 静止を判定する基準点と、最後に段階の判定に使った測位の時刻
    // (recordMutex 内でのみ更新。startMonitoring でのリセットを除く)
    private var anchor: FixSample? = null
    private var lastProcessedNanos: Long? = null
    // 最後に精度のよい測位が届いた時刻 (同上)
    private var lastReliableNanos: Long? = null
    // 失敗した送信を再試行するタイマー (uploadMutex 内でのみ更新。stopMonitoring での取り消しを除く)
    @Volatile private var retryJob: Job? = null
    // 前回取得した各メンバーの位置 (uploadMutex 内でのみ更新。startMonitoring でのリセットを除く)
    private var knownMembers: Map<String, SharedLocation>? = null
    // 静止中の見張りの状態と、測位が届かなくても先へ進めるタイマー
    // (recordMutex 内でのみ更新。startMonitoring でのリセットと stopMonitoring での取り消しを除く)
    @Volatile private var watch = StationaryWatch()
    @Volatile private var watchJob: Job? = null
    private val sensorManager by lazy { getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    // 端末が大きく動いたことを低消費電力で知らせるセンサー (権限は不要)。ない端末では null
    private val motionSensor by lazy { sensorManager.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION) }

    // 一度反応すると登録は自動で外れる
    private val motionListener = object : TriggerEventListener() {
        override fun onTrigger(event: TriggerEvent?) {
            // 測位の間隔を変え終わる前に、端末がスリープに戻るのを防ぐ
            val wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "locshare:motion")
            // 時間切れによる解放と重なっても例外にならないようにする
            wakeLock.setReferenceCounted(false)
            wakeLock.acquire(MOTION_WAKE_LOCK_MILLIS)
            serviceScope.launch {
                try {
                    recordMutex.withLock {
                        // 反応と同時に動き出しを検知していれば、測位の間隔を戻さない
                        if (!_isRunning.value || activeTier != SpeedTier.STATIONARY ||
                            watch.phase != WatchPhase.ARMED
                        ) return@withLock
                        Log.i(TAG, "Significant motion detected; probing location")
                        changeWatch(StationaryWatch(WatchPhase.PROBING, SystemClock.elapsedRealtimeNanos()))
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling significant motion", e)
                } finally {
                    if (wakeLock.isHeld) wakeLock.release()
                }
            }
        }
    }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            serviceScope.launch {
                try {
                    var recorded = false
                    recordMutex.withLock {
                        // 停止後に届いた測位は処理しない (位置更新の再登録を防ぐ)
                        if (!_isRunning.value) return@launch
                        var lastId: Long? = null
                        result.locations.sortedBy { it.elapsedRealtimeNanos }.forEach {
                            // 精度が悪い測位や、早く届いて加速していない測位は、保存も送信もしない
                            if (!updateTier(it.toFixSample())) return@forEach
                            lastId = locationLogDao.insert(
                                LocationLog(
                                    latitude = it.latitude,
                                    longitude = it.longitude,
                                    accuracy = it.accuracy,
                                    timestamp = it.time
                                )
                            )
                        }
                        // アップロードされるのは最新の測位のみのため、それより古いログは削除する
                        lastId?.let { locationLogDao.deleteOlderThan(it) }
                        recorded = lastId != null
                        if (tierState.tier != activeTier) {
                            Log.i(TAG, "Speed tier changed: $activeTier -> ${tierState.tier}")
                            activeTier = tierState.tier
                            forceUpload = true
                            changeWatch(StationaryWatch())
                        } else {
                            advanceWatch()
                        }
                    }
                    if (recorded) uploadIfDue()
                    checkMembersIfStationary()
                } catch (e: Exception) {
                    Log.e(TAG, "Error recording location", e)
                }
            }
        }

        override fun onLocationAvailability(availability: LocationAvailability) {
            setLocationAvailable(availability.isLocationAvailable)
        }
    }

    // 端末の位置情報がオフになった・戻ったときだけ、画面と通知の表示を更新する
    private fun setLocationAvailable(available: Boolean) {
        if (!_isRunning.value || available == _locationAvailable.value) return
        _locationAvailable.value = available
        updateNotification()
    }

    // 静止中の見張りを、時間の経過に応じて次の状態へ進める (recordMutex 内で呼ぶ)
    private fun advanceWatch() {
        if (activeTier != SpeedTier.STATIONARY) return
        val next = watch.advance(SystemClock.elapsedRealtimeNanos())
        if (next != watch) changeWatch(next)
    }

    // 見張りの状態を変え、今の段階と状態に合わせて測位とセンサーを登録し直す (recordMutex 内で呼ぶ)
    private fun changeWatch(next: StationaryWatch) {
        // 停止処理と同じロック内で稼働中か確認し、停止後の再登録を防ぐ
        synchronized(registrationLock) {
            if (!_isRunning.value) return
            watch = next
            // 同じコールバックで再登録するとリクエストが置き換わる
            startLocationUpdates()
            // 権限がなく監視を停止した場合は、センサーを登録しない
            if (!_isRunning.value) return
            sensorManager.cancelTriggerSensor(motionListener, motionSensor)
            if (activeTier == SpeedTier.STATIONARY && next.phase == WatchPhase.ARMED) {
                // センサーがない端末では、静止中の間隔の測位だけで動き出しを判定する
                motionSensor?.let {
                    if (!sensorManager.requestTriggerSensor(motionListener, it)) {
                        Log.w(TAG, "Failed to register significant motion sensor")
                    }
                }
            }
            watchJob?.cancel()
            val wait = when {
                activeTier != SpeedTier.STATIONARY -> null
                next.phase == WatchPhase.PROBING -> PROBE_DURATION_MS
                next.phase == WatchPhase.COOLDOWN -> PROBE_COOLDOWN_MS
                else -> null
            }
            // 測位が届かないときも、短い間隔の測位を続けない
            watchJob = wait?.let {
                serviceScope.launch {
                    delay(it)
                    recordMutex.withLock { advanceWatch() }
                }
            }
        }
    }

    // 1 件の測位を速度段階と静止の判定に反映する (recordMutex 内で呼ぶ)
    // 保存と送信の対象にするなら true、精度が悪い測位や、早く届いて段階が変わらない測位なら false
    private fun updateTier(fix: FixSample): Boolean {
        val previousTier = tierState.tier
        // 探り測位の間は、精度が悪くても、誤差を超えて離れたかどうかの判定には使う
        val probing = previousTier == SpeedTier.STATIONARY && watch.phase == WatchPhase.PROBING
        val inaccurate = shouldIgnoreFix(lastReliableNanos, previousTier, fix)
        if (inaccurate && !(probing && !shouldIgnoreFix(lastReliableNanos, previousTier, fix, PROBE_IGNORE_MS))) return false
        if (fix.isReliable) lastReliableNanos = fix.elapsedRealtimeNanos
        // 他のアプリの測位などで段階の間隔より早く届いた測位は、加速したかどうかだけを判定する
        // (通常の測位も時刻が揺れるため、間隔の半分より短いものだけを対象にする)
        val early = lastProcessedNanos?.let {
            (fix.elapsedRealtimeNanos - it) / 1_000_000 < previousTier.intervalMillis / 2
        } ?: false
        val updated = if (early) earlyRaise(tierState, fix) else nextTierState(tierState, fix)
        val result = applyStationary(anchor, previousTier, updated, fix)
        anchor = result.anchor
        tierState = result.state
        if ((early || inaccurate) && tierState.tier == previousTier) return false
        lastProcessedNanos = fix.elapsedRealtimeNanos
        return true
    }

    // 送信中なら終わるまで待ち、その時点でまだ送信が必要なら送信する
    private suspend fun uploadIfDue() = uploadMutex.withLock {
        if (!_isRunning.value) return@withLock
        if (!shouldUpload(_uploadStatus.value, System.currentTimeMillis(), activeTier, forceUpload)) return@withLock
        forceUpload = false
        uploadAndCheckMembersLocked()
    }

    // 静止中は送信の間隔が長いため、送信を待たずに他のメンバーの移動を確認する
    private suspend fun checkMembersIfStationary() = uploadMutex.withLock {
        if (!_isRunning.value || activeTier != SpeedTier.STATIONARY) return@withLock
        checkMembersLocked(System.currentTimeMillis(), STATIONARY_MEMBER_CHECK_INTERVAL_MILLIS)
    }

    // 前回の確認から minInterval が過ぎていれば、他のメンバーの移動を確認する (uploadMutex 内で呼ぶ)
    private suspend fun checkMembersLocked(now: Long, minInterval: Long) {
        if (!shouldCheckMembers(lastMemberCheckAt, now, minInterval)) return
        lastMemberCheckAt = now
        try {
            checkMemberMoves()
        } catch (e: Exception) {
            Log.e(TAG, "Error checking member moves", e)
        }
    }

    // 最新の測位を送信し、同じタイミングで他のメンバーの移動を確認する (uploadMutex 内で呼ぶ)
    private suspend fun uploadAndCheckMembersLocked() {
        val now = System.currentTimeMillis()
        uploadPending()?.let {
            _uploadStatus.value = _uploadStatus.value.next(it, now)
            scheduleRetry()
        }
        updateNotification()
        // 送信の成否にかかわらず、同じタイミングで他のメンバーの移動開始を確認する (全件取得は間引く)
        checkMembersLocked(now, MEMBER_CHECK_MIN_INTERVAL_MILLIS)
    }

    // 失敗していれば、次の測位を待たずに、待ち時間の後で最新の測位を再送する (uploadMutex 内で呼ぶ)
    private fun scheduleRetry() {
        retryJob?.cancel()
        val failed = _uploadStatus.value
        if (!_isRunning.value || failed.consecutiveFailures == 0) return
        retryJob = serviceScope.launch {
            delay(retryDelayMillis(failed.consecutiveFailures, failed.lastResult))
            // 送信後の再予約がこのタイマーを取り消しても送信処理が中断しないよう、別のジョブで送信する
            serviceScope.launch {
                try {
                    // メンバーの確認などでロックが使われていても、再試行が途切れないよう空くまで待つ
                    uploadMutex.withLock {
                        // 待つ間に別の契機で送信されていれば (状態が変わっていれば) 何もしない
                        if (_isRunning.value && _uploadStatus.value == failed) uploadAndCheckMembersLocked()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error retrying upload", e)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val database = AppDatabase.getDatabase(this)
        locationLogDao = database.locationLogDao()
        settingsRepository = SettingsRepository(this)
        sheetsUploader = SheetsUploader(
            { settingsRepository.getGasUrl() },
            { settingsRepository.getDeviceId() },
            { settingsRepository.getUserName() }
        )
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // START_STICKY による再起動時は intent が null になるため、保存済みの監視状態から再開する
        val action = resolveAction(intent?.action, prefs.getBoolean(KEY_MONITORING, false))

        when (action) {
            ACTION_START -> {
                startMonitoring()
            }
            ACTION_STOP -> {
                stopMonitoring()
            }
        }

        return START_STICKY
    }

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    private fun startMonitoring() {
        // 監視中なら (設定が変わったとき)、失敗の待ちを解除して測位し直し、すぐに送信する
        if (_isRunning.value) {
            forceUpload = true
            // 直前の測位から間がなくても、次の測位を早すぎるとして捨てない
            lastProcessedNanos = null
            _uploadStatus.value = _uploadStatus.value.copy(consecutiveFailures = 0, lastResult = GasResult.OK)
            startLocationUpdates()
            return
        }

        // 位置情報の権限がなければ監視を開始せず、保存済みの監視状態もオフに戻す
        val hasPermission = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ).any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
        if (!hasPermission) {
            Log.w(TAG, "Location permission not granted; stop monitoring")
            // startForegroundService から起動された場合に備え、停止前に一度フォアグラウンドにする
            try {
                startForeground(NOTIFICATION_ID, createNotification("位置情報の権限がないため停止しました"))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start foreground before stopping", e)
            }
            stopMonitoring()
            notifyStopped(this)
            return
        }

        NotificationManagerCompat.from(this).cancel(STOPPED_NOTIFICATION_ID)
        // 前回の監視の状態を持ち越さない
        _locationAvailable.value = true
        tierState = TierState()
        activeTier = SpeedTier.WALKING
        anchor = null
        lastProcessedNanos = null
        lastReliableNanos = null
        knownMembers = null
        watch = StationaryWatch()
        lastMemberCheckAt = 0L
        // 再開直後は失敗の待ちを解除し、次の測位で必ずアップロードする
        forceUpload = true
        _uploadStatus.value = _uploadStatus.value.copy(consecutiveFailures = 0, lastResult = GasResult.OK)
        _isRunning.value = true
        prefs.edit().putBoolean(KEY_MONITORING, true).apply()

        val notification = createNotification("位置情報を記録中")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            // バックグラウンドからの再起動で OS にフォアグラウンド開始を拒否された場合はクラッシュさせずに終了する
            // (保存済みの監視状態は保持し、次回の端末の再起動時に再試行する)
            Log.e(TAG, "Failed to start foreground", e)
            _isRunning.value = false
            notifyStopped(this)
            stopSelf()
            return
        }

        startLocationUpdates()
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        // 静止中でも段階を再判定できるよう、最小移動距離は設定しない
        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, requestIntervalMillis(activeTier, watch.phase))
            // 静止中は動き出しに早く気づけるよう、測位をまとめずに受け取る
            .setMaxUpdateDelayMillis(if (activeTier == SpeedTier.STATIONARY) 0L else activeTier.maxDelayMillis)
            // 他のアプリが測位したときは、その結果も受け取って加速の判定に使う (自分からの測位は増えない)
            .setMinUpdateIntervalMillis(MIN_UPDATE_INTERVAL_MILLIS)
            .build()
        try {
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
                .addOnFailureListener {
                    // 登録に失敗すると測位が届かないため、「動作中」のままにせず画面と通知で知らせる
                    Log.e(TAG, "Failed to request location updates", it)
                    setLocationAvailable(false)
                }
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permission not granted", e)
            // 権限がなければ更新は届かないため、監視を停止して保存済みの状態もオフにする
            stopMonitoring()
        }
    }

    // 通知の本文を位置情報の取得状況と送信状況に合わせて更新する
    private fun updateNotification() {
        // 停止後に届いた測位で通知を再表示しないよう、稼働中のときだけ更新する
        if (!_isRunning.value) return
        val manager = NotificationManagerCompat.from(this)
        if (!manager.areNotificationsEnabled()) return
        val notification = createNotification(monitoringNotificationText(_locationAvailable.value, _uploadStatus.value))
        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.e(TAG, "Notification permission not granted", e)
        }
    }

    // 未送信がないか、URL・表示名が未設定なら null、送信を試みた場合は送信の結果を返す
    private suspend fun uploadPending(): GasResult? {
        val logs = locationLogDao.getAll()
        if (logs.isEmpty() || !sheetsUploader.isConfigured) return null
        // 送信中に測位で更新されても段階と速度の組がずれないよう、一度に読み取る
        val state = tierState
        // 静止を伝える送信では速度を 0 にする
        val speed = if (state.tier == SpeedTier.STATIONARY) 0.0 else state.smoothedMps
        val result = sheetsUploader.upload(logs, state.tier.name, speed)
        if (result == GasResult.OK) {
            locationLogDao.deleteByIds(logs.map { it.id })
        }
        return result
    }

    // 通知がオンのときだけ全員の位置を取得し、移動を始めた、または登録された場所に着いたメンバーを通知する
    // 有効化後の最初の取得は基準とするだけで通知しない
    private suspend fun checkMemberMoves() {
        if (!settingsRepository.isMoveNotificationEnabled()) {
            knownMembers = null
            return
        }
        val fetched = sheetsUploader.fetchLocations()
        val list = fetched.locations ?: return
        val previous = knownMembers
        knownMembers = list.associateBy { it.id }
        if (previous != null) {
            detectMoves(previous, list, fetched.places, settingsRepository.getDeviceId()).forEach {
                notifyMemberMoved(it, moveNotificationTitle(previous.getValue(it.id), it, fetched.places))
            }
        }
    }

    private fun notifyMemberMoved(member: SharedLocation, title: String) {
        val manager = NotificationManagerCompat.from(this)
        if (!manager.areNotificationsEnabled()) return
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, MOVE_CHANNEL_ID)
            .setContentTitle(title)
            .setContentText("地図で位置を確認できます")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val id = MOVE_NOTIFICATION_ID_BASE + (member.id.hashCode() and 0x7fffffff) % 100000
        try {
            manager.notify(id, notification)
        } catch (e: SecurityException) {
            Log.e(TAG, "Notification permission not granted", e)
        }
    }

    // 信頼できる速度のみ渡す (速度精度が 2.5m/s を超える場合は位置の差分から推定させる)
    private fun Location.toFixSample(): FixSample = FixSample(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = if (hasAccuracy()) accuracy else 0f,
        elapsedRealtimeNanos = elapsedRealtimeNanos,
        speedMps = if (hasSpeed() && speed > 0f &&
            (!hasSpeedAccuracy() || speedAccuracyMetersPerSecond <= 2.5f)
        ) speed else null
    )

    private fun stopMonitoring() {
        synchronized(registrationLock) {
            _isRunning.value = false
            fusedLocationClient.removeLocationUpdates(locationCallback)
            sensorManager.cancelTriggerSensor(motionListener, motionSensor)
        }
        retryJob?.cancel()
        watchJob?.cancel()
        prefs.edit().putBoolean(KEY_MONITORING, false).apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        // 停止処理と競合して再登録された位置更新が残らないよう、破棄時にも解除する
        synchronized(registrationLock) {
            _isRunning.value = false
            fusedLocationClient.removeLocationUpdates(locationCallback)
            sensorManager.cancelTriggerSensor(motionListener, motionSensor)
        }
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "位置記録サービス",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "位置情報の記録・Google Sheets への送信の稼働状況を表示します"
                setShowBadge(false)
            }
            val moveChannel = NotificationChannel(
                MOVE_CHANNEL_ID,
                "メンバーの移動通知",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
            manager.createNotificationChannel(moveChannel)
        }
    }

    private fun createNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("位置記録アプリ")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val TAG = "LocationForegroundService"
        const val CHANNEL_ID = "location_monitoring_channel"
        const val NOTIFICATION_ID = 1001
        private const val STOPPED_NOTIFICATION_ID = 1002
        const val MOVE_CHANNEL_ID = "member_move_channel"
        private const val MOVE_NOTIFICATION_ID_BASE = 2000

        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"

        private const val PREFS_NAME = "location_service"
        private const val KEY_MONITORING = "monitoring"

        /** 測位できていないときに画面と通知に表示する文言 */
        const val LOCATION_UNAVAILABLE_TEXT = "位置情報を取得できません（端末の位置情報設定を確認してください）"

        /** 他のアプリの測位も含めて、測位を受け取る最短の間隔 */
        private const val MIN_UPDATE_INTERVAL_MILLIS = 10_000L

        /** メンバーの移動確認 (全件取得) の最短間隔 */
        const val MEMBER_CHECK_MIN_INTERVAL_MILLIS = 120_000L

        /** 静止中にメンバーの移動を確認する間隔。測位 (10 分ごと) の時刻の揺れで 1 回飛ばさないよう、少し短くする */
        const val STATIONARY_MEMBER_CHECK_INTERVAL_MILLIS = 9 * 60_000L

        /** センサーの反応後に、スリープを防ぐ最長の時間 */
        private const val MOTION_WAKE_LOCK_MILLIS = 10_000L

        /** 前回の確認から最短間隔が過ぎているか、時計が過去に戻っていれば、メンバーの移動を確認する */
        fun shouldCheckMembers(
            lastCheckAt: Long,
            now: Long,
            minInterval: Long = MEMBER_CHECK_MIN_INTERVAL_MILLIS
        ): Boolean = now < lastCheckAt || now - lastCheckAt >= minInterval

        /** 端末の再起動やアプリの更新の前に監視中だったら再開し、再開できなければ通知する */
        fun resumeIfMonitoring(context: Context) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_MONITORING, false)) return
            // 「常に許可」でなければ、画面を開かずに位置情報のサービスを始められない
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                try {
                    context.startForegroundService(
                        Intent(context, LocationForegroundService::class.java).setAction(ACTION_START)
                    )
                    return
                } catch (e: IllegalStateException) {
                    // 電池の使用制限などで、OS に開始を拒否された場合
                    Log.e(TAG, "Failed to resume monitoring", e)
                }
            }
            notifyStopped(context)
        }

        // 利用者の操作によらず監視が止まったことを知らせる
        private fun notifyStopped(context: Context) {
            val openApp = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle("位置の記録が止まっています")
                .setContentText("アプリを開いて記録を開始してください")
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setAutoCancel(true)
                .setContentIntent(openApp)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(STOPPED_NOTIFICATION_ID, notification)
            } catch (e: SecurityException) {
                Log.e(TAG, "Notification permission not granted", e)
            }
        }

        /** intent が null（システムによる再起動）の場合、前回の監視状態に応じて再開または停止する */
        fun resolveAction(action: String?, wasMonitoring: Boolean): String? =
            action ?: if (wasMonitoring) ACTION_START else ACTION_STOP

        /** 通知の本文。位置情報が取得できないときは警告を優先し、それ以外は送信状況を示す */
        fun monitoringNotificationText(
            locationAvailable: Boolean,
            status: UploadStatus,
            timeZone: TimeZone = TimeZone.getDefault()
        ): String = if (!locationAvailable) {
            LOCATION_UNAVAILABLE_TEXT
        } else {
            when (uploadHealth(status)) {
                UploadHealth.FAILING -> when (status.lastResult) {
                    GasResult.QUOTA -> "位置情報を記録中・送信待ち（GAS の1日の実行上限）"
                    GasResult.BUSY -> "位置情報を記録中・送信待ち（GAS が混雑しています）"
                    else -> "位置情報を記録中・送信失敗（${status.consecutiveFailures}回連続）"
                }
                UploadHealth.OK -> "位置情報を記録中・最終送信 " +
                    SimpleDateFormat("HH:mm", Locale.JAPAN)
                        .apply { this.timeZone = timeZone }
                        .format(Date(status.lastSuccessAt))
                UploadHealth.NEVER -> "位置情報を記録中"
            }
        }

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        // 測位できているか (端末の位置情報がオフのときや、位置の更新の登録に失敗したときは false)
        private val _locationAvailable = MutableStateFlow(true)
        val locationAvailable: StateFlow<Boolean> = _locationAvailable.asStateFlow()

        private val _uploadStatus = MutableStateFlow(UploadStatus())
        val uploadStatus: StateFlow<UploadStatus> = _uploadStatus.asStateFlow()
    }
}
