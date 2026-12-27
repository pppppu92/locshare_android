package com.pppppu92.locshare.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.pppppu92.locshare.network.GasResult
import com.pppppu92.locshare.service.UploadHealth
import com.pppppu92.locshare.service.uploadHealth
import kotlinx.coroutines.delay

/**
 * メイン画面
 * 動作ON/OFFの切り替えおよびシンプルな状態表示
 */
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val isRunning by viewModel.isServiceRunning.collectAsState()
    val uploadStatus by viewModel.uploadStatus.collectAsState()
    val gasUrl by viewModel.gasUrl.collectAsState()
    val userName by viewModel.userName.collectAsState()

    // 経過時間表示を更新する1分ごとの時刻（記録中のみ更新）
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isRunning) {
        while (isRunning) {
            now = System.currentTimeMillis()
            delay(60_000)
        }
    }

    // 権限状態の保持
    var hasFineLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    var hasNotificationPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    // 権限リクエストランチャー
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        hasFineLocationPermission = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasNotificationPermission = permissions[Manifest.permission.POST_NOTIFICATIONS] == true
        }
    }

    fun checkAndRequestPermissions() {
        val permissionsToRequest = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(permissionsToRequest.toTypedArray())
    }

    Scaffold { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {

                // 権限警告カード
                AnimatedVisibility(visible = !hasFineLocationPermission || !hasNotificationPermission) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 32.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "権限の許可が必要です",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "位置情報と通知権限を許可してください（位置の記録と記録中の通知表示に使用します）。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { checkAndRequestPermissions() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Text("権限を許可する")
                            }
                        }
                    }
                }

                // 状態表示インジケーター（大きなサークル）
                Box(
                    modifier = Modifier
                        .size(180.dp)
                        .background(
                            color = if (isRunning) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (isRunning) "動作中" else "停止中",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isRunning) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 送信ステータス（サークルの下に別枠で表示）
                if (isRunning) {
                    Spacer(modifier = Modifier.height(16.dp))
                    val statusText: String
                    val statusColor: Color
                    when (uploadHealth(uploadStatus)) {
                        UploadHealth.NEVER -> {
                            statusText = "最終送信：未送信"
                            statusColor = MaterialTheme.colorScheme.primary
                        }
                        UploadHealth.OK -> {
                            statusText = "最終送信：${formatElapsed(now, uploadStatus.lastSuccessAt)}"
                            statusColor = MaterialTheme.colorScheme.primary
                        }
                        UploadHealth.FAILING -> {
                            statusText = when (uploadStatus.lastResult) {
                                GasResult.QUOTA -> "GAS の1日の実行上限に達したため送信できません\n10分ごとに再試行します（回復まで最長で約24時間）"
                                GasResult.BUSY -> "GAS が混雑しているため送信できません（${uploadStatus.consecutiveFailures}回連続）\n間隔をあけて自動で再試行します"
                                else -> "送信に失敗しています（${uploadStatus.consecutiveFailures}回連続）\n電波状況と設定を確認してください"
                            }
                            statusColor = MaterialTheme.colorScheme.error
                        }
                    }
                    Text(
                        text = statusText,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        color = statusColor
                    )
                }

                Spacer(modifier = Modifier.height(48.dp))

                // ON/OFF切り替えボタン
                Button(
                    onClick = {
                        if (!hasFineLocationPermission) {
                            checkAndRequestPermissions()
                        } else {
                            viewModel.toggleMonitoringService()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(56.dp)
                ) {
                    Text(
                        text = if (isRunning) "記録を停止する" else "記録を開始する",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = when {
                        gasUrl.isBlank() -> "設定画面で GAS の URL を入力してください。入力するまで記録は端末内に保存されます。"
                        userName.isBlank() -> "設定画面で表示名を入力してください。入力するまで位置は共有されません。"
                        isRunning -> "移動速度に応じて15秒〜2分ごとに現在地をスプレッドシートへ上書き送信します（静止中は最大20分ごと）。"
                        else -> "記録を開始するとバックグラウンドで現在地を記録します。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    }
}
