package com.pppppu92.locshare.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import com.pppppu92.locshare.data.SettingsRepository
import com.pppppu92.locshare.network.SharedLocation
import com.pppppu92.locshare.service.stayingPlace
import kotlinx.coroutines.delay
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 取得の合間に経過時間の表示を進める間隔（ミリ秒） */
private const val ELAPSED_TICK_MS = 30_000L

/** 操作がこの時間なければ自動更新を止める（ミリ秒） */
private const val MAP_IDLE_TIMEOUT_MS = 10 * 60_000L

/** TV で十字キーを 1 回押したときのスクロール量（地図の短辺に対する割合の逆数） */
private const val TV_PAN_DIVISOR = 10

/** 離れて見る TV で地名を読みやすくするための、地図のタイルの拡大率 */
private const val TV_TILE_SCALE = 2f

/** 全員の最新位置を OpenStreetMap 上にマーカーで表示する画面 */
@Composable
fun MapScreen(viewModel: MainViewModel, isTv: Boolean = false) {
    val locations by viewModel.locations.collectAsState()
    val places by viewModel.places.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val loadError by viewModel.loadError.collectAsState()
    val lastInteractionAt by viewModel.lastInteractionAt.collectAsState()
    val mapCenterText by viewModel.mapCenter.collectAsState()
    val autoRefreshSetting by viewModel.mapAutoRefreshEnabled.collectAsState()
    // TV は閲覧専用で切り替えを表示しないため、常に自動更新する
    val autoRefreshEnabled = isTv || autoRefreshSetting
    val lifecycleOwner = LocalLifecycleOwner.current
    // 設定された地図の中心（未設定なら null）
    val center = remember(mapCenterText) {
        SettingsRepository.parseMapCenter(mapCenterText)?.let { GeoPoint(it.first, it.second) }
    }
    // 長時間操作がなく自動更新を停止しているか
    var autoRefreshPaused by remember { mutableStateOf(false) }

    // 経過時間の表示の基準時刻
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // 地図を表示し、アプリが前面にある間だけ、メンバーの移動段階に応じた間隔で自動更新する
    LaunchedEffect(lifecycleOwner, autoRefreshEnabled) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // 表示した時点から無操作の時間を数え直す
            autoRefreshPaused = false
            viewModel.onUserInteraction()
            // 自動更新がオフでも、表示したときに 1 回は読み込む
            viewModel.refreshLocations().join()
            while (autoRefreshEnabled) {
                delay(viewModel.nextMapRefreshMillis())
                // 最後の操作から一定時間経過していれば更新せず停止する
                if (System.currentTimeMillis() - viewModel.lastInteractionAt.value >= MAP_IDLE_TIMEOUT_MS) {
                    autoRefreshPaused = true
                } else {
                    viewModel.refreshLocations().join()
                }
            }
        }
    }

    // 取得の合間も経過時間の表示を進める
    LaunchedEffect(lifecycleOwner, locations) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(ELAPSED_TICK_MS)
            }
        }
    }

    // 停止中に操作があったら、すぐ更新して自動更新を再開する
    LaunchedEffect(lastInteractionAt) {
        if (autoRefreshPaused) {
            autoRefreshPaused = false
            viewModel.refreshLocations()
        }
    }

    val context = LocalContext.current
    // OSM のタイルポリシーにより User-Agent の設定が必要。MapView 生成より前に行う
    val mapView = remember {
        Configuration.getInstance().userAgentValue = context.packageName
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            // OpenStreetMap の利用条件で必要な出典の表示
            overlays.add(CopyrightOverlay(context))
            // 地名は画像に含まれるため、タイルごと拡大する
            if (isTv) setTilesScaleFactor(TV_TILE_SCALE)
            controller.setZoom(5.0)
            controller.setCenter(GeoPoint(35.68, 139.76))
        }
    }

    // ライフサイクルに合わせて地図を再開・停止する
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    // 表示範囲の自動調整は画面を開いて最初に位置が揃ったときだけ行う（再読み込みで利用者の操作を戻さない）。
    // ただし TV は開いたまま使うため、リモコンで地図を操作している間を除き、更新のたびに全員が収まるよう調整する
    var hasFitted by remember { mutableStateOf(false) }

    // TV のリモコンで地図をスクロール・拡大縮小しているか（戻るで終了し、全員が収まる表示に戻す）
    var isOperating by remember { mutableStateOf(false) }
    val operateFocus = remember { FocusRequester() }
    val tvKeys = remember {
        TvMapKeys(
            onPan = { x, y ->
                val step = minOf(mapView.width, mapView.height) / TV_PAN_DIVISOR
                mapView.scrollBy(x * step, y * step)
            },
            onZoom = { mapView.controller.setZoom(mapView.zoomLevelDouble + it) }
        )
    }
    BackHandler(enabled = isOperating) { isOperating = false }
    if (isTv) {
        // 開いてすぐ決定ボタンで地図の操作を始められるようにする
        LaunchedEffect(Unit) { operateFocus.requestFocus() }
    }

    // 位置情報が更新されたらマーカーを作り直す（重複させない）
    LaunchedEffect(locations, center, isOperating) {
        mapView.overlays.removeAll { it is Marker }
        val timeFormat = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN)
        locations.forEach { loc ->
            mapView.overlays.add(
                Marker(mapView).apply {
                    position = GeoPoint(loc.latitude, loc.longitude)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    title = loc.name
                    snippet = "更新: ${timeFormat.format(Date(loc.timestamp))}（精度 約${loc.accuracy.roundToInt()}m）"
                    relatedObject = loc
                }
            )
        }
        mapView.invalidate()
        val shouldFit = if (isTv) !isOperating else !hasFitted
        if (shouldFit && locations.isNotEmpty()) {
            fitCamera(mapView, locations, center)
            hasFitted = true
        } else if (shouldFit && center != null) {
            // 位置がまだ無くても、設定された中心は表示する（位置が届いたら全員が収まるよう調整するため hasFitted は立てない）
            mapView.controller.setZoom(15.0)
            mapView.controller.setCenter(center)
        }
    }

    // 更新が止まっているメンバーだけ薄く表示する (静止中は通常どおり)。時間の経過でも変わるため now でも見直す
    LaunchedEffect(locations, center, now) {
        mapView.overlays.filterIsInstance<Marker>().forEach {
            val loc = it.relatedObject as SharedLocation
            it.alpha = if (staleLabel(now, loc.timestamp, loc.tier)?.warning == true) 0.4f else 1f
        }
        mapView.invalidate()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent {
                val event = it.nativeKeyEvent
                isOperating && tvKeys.handle(
                    event.keyCode, event.action == KeyEvent.ACTION_DOWN, event.repeatCount
                )
            }
    ) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            if (!isTv || loadError != null || locations.isNotEmpty() || !isLoading || autoRefreshPaused) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        if (!isTv) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = "地図の自動更新", fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Switch(
                                    checked = autoRefreshSetting,
                                    onCheckedChange = { viewModel.setMapAutoRefreshEnabled(it) }
                                )
                            }
                        }
                        loadError?.let {
                            Text(
                                text = it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (autoRefreshPaused) {
                            Text(
                                text = if (isTv) {
                                    "10分間操作がないため自動更新を停止中です（リモコンを操作すると再開します）"
                                } else {
                                    "10分間操作がないため自動更新を停止中です（画面を操作すると再開します）"
                                },
                                fontSize = 12.sp
                            )
                        }
                        if (locations.isNotEmpty()) {
                            // 人数が多くても地図を覆わないよう、高さを抑えてスクロールさせる
                            // (続きがあると分かるよう、行の途中で切れる高さにする。TV は操作しないため全員を表示する)
                            Column(
                                modifier = if (isTv) Modifier
                                else Modifier.heightIn(max = 132.dp).verticalScroll(rememberScrollState())
                            ) {
                                locations.forEach { loc ->
                                    val label = staleLabel(now, loc.timestamp, loc.tier)
                                    // 更新が止まっている人の速度は古いので表示しない
                                    val speed = if (label == null) formatSpeed(loc.speedMps) else null
                                    val place = stayingPlace(loc, places)
                                    Text(
                                        text = loc.name + (place?.let { " ・ ${it.name}" } ?: "") +
                                            " ・ ${formatElapsed(now, loc.timestamp)}" +
                                            (label?.text ?: "") + (speed?.let { " ・ $it" } ?: ""),
                                        color = if (label?.warning == true) MaterialTheme.colorScheme.error else Color.Unspecified,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        } else if (!isLoading) {
                            Text(text = "まだ誰の位置情報もありません", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (isOperating) {
            // 左下の出典の表示を隠さないよう、下の中央に置く
            Card(modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)) {
                Text(
                    text = "上下左右：スクロール\n決定：拡大 ／ 長押し：縮小（連続）\n戻る：全員の表示に戻る",
                    fontSize = 14.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isTv) {
                // 操作中もフォーカスはこのボタンに置いたまま、キーを地図の操作に使う
                ExtendedFloatingActionButton(
                    onClick = { isOperating = true },
                    icon = { Icon(Icons.Default.Place, contentDescription = null) },
                    text = { Text(if (isOperating) "地図を操作中" else "地図を操作") },
                    modifier = Modifier
                        .focusRequester(operateFocus)
                        .focusFrame(FloatingActionButtonDefaults.extendedFabShape)
                )
            }
            FloatingActionButton(
                onClick = { viewModel.refreshLocations() },
                modifier = Modifier.focusFrame(FloatingActionButtonDefaults.shape)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = "再読み込み")
                }
            }
        }
    }
}

/** 位置一覧に合わせて地図の表示範囲を調整する。center があれば、その点を中心に全員が収まるようにする */
private fun fitCamera(mapView: MapView, locations: List<SharedLocation>, center: GeoPoint?) {
    val points = locations.map { GeoPoint(it.latitude, it.longitude) }
    if (center != null) {
        if (points.isEmpty()) return
        // 中心から各点までの最大の緯度差・経度差を求める（小さすぎると拡大しすぎるので下限を設ける）
        val dLat = points.maxOf { abs(it.latitude - center.latitude) }.coerceAtLeast(0.005)
        val dLon = points.maxOf { abs(it.longitude - center.longitude) }.coerceAtLeast(0.005)
        // 中心に対して対称な範囲にすることで、中心を動かさずに全員を収める
        mapView.post {
            mapView.zoomToBoundingBox(
                BoundingBox(
                    center.latitude + dLat, center.longitude + dLon,
                    center.latitude - dLat, center.longitude - dLon
                ),
                false, 100
            )
        }
        return
    }
    when {
        points.isEmpty() -> Unit
        points.size == 1 -> {
            // 先にズームする。低ズームで中心を決めてから拡大すると、osmdroid が中心を整数ピクセルに
            // 切り捨てる誤差（ズーム5で約4km）がそのまま残り、中心が西（と北）にずれる
            mapView.controller.setZoom(15.0)
            mapView.controller.setCenter(points.first())
        }
        else -> mapView.post {
            mapView.zoomToBoundingBox(BoundingBox.fromGeoPointsSafe(points), false, 100)
        }
    }
}
