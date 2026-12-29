package com.pppppu92.locshare.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pppppu92.locshare.data.SettingsRepository

/**
 * 設定画面（表示名と Google Apps Script Web App の URL 入力）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val savedUrl by viewModel.gasUrl.collectAsState()
    var input by rememberSaveable { mutableStateOf(savedUrl) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val isValid = SettingsRepository.isValidGasUrl(input)

    val savedName by viewModel.userName.collectAsState()
    var nameInput by rememberSaveable { mutableStateOf(savedName) }
    var nameMessage by rememberSaveable { mutableStateOf<String?>(null) }

    val savedCenter by viewModel.mapCenter.collectAsState()
    var centerInput by rememberSaveable { mutableStateOf(savedCenter) }
    var centerMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val isCenterValid = SettingsRepository.isValidMapCenter(centerInput)

    val moveNotificationEnabled by viewModel.moveNotificationEnabled.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("設定") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                // edge-to-edge ではキーボードの分だけ画面が縮まないため、入力欄が隠れないよう余白を取る
                .imePadding()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "表示名",
                style = MaterialTheme.typography.titleMedium
            )
            OutlinedTextField(
                value = nameInput,
                onValueChange = {
                    nameInput = it
                    nameMessage = null
                },
                label = { Text("表示名") },
                placeholder = { Text("例: 山田") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    viewModel.saveUserName(nameInput)
                    nameInput = nameInput.trim()
                    nameMessage = "表示名を保存しました"
                },
                enabled = nameInput.trim().isNotEmpty() && nameInput.trim() != savedName,
                modifier = Modifier.fillMaxWidth().focusFrame(ButtonDefaults.shape)
            ) {
                Text("保存")
            }
            nameMessage?.let {
                Text(text = it, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                text = "Google Apps Script の Web アプリ URL",
                style = MaterialTheme.typography.titleMedium
            )
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    message = null
                },
                label = { Text("GAS URL") },
                placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                singleLine = true,
                isError = !isValid,
                supportingText = {
                    if (!isValid) {
                        Text("https://script.google.com/ で始まり /exec で終わる URL を入力してください")
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    message = if (viewModel.saveGasUrl(input)) {
                        input = SettingsRepository.normalize(input)
                        if (input.isEmpty()) "URL を削除しました" else "保存しました"
                    } else {
                        null
                    }
                },
                enabled = isValid && SettingsRepository.normalize(input) != savedUrl,
                modifier = Modifier.fillMaxWidth().focusFrame(ButtonDefaults.shape)
            ) {
                Text("保存")
            }
            message?.let {
                Text(text = it, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                text = "地図の中心（緯度,経度）",
                style = MaterialTheme.typography.titleMedium
            )
            OutlinedTextField(
                value = centerInput,
                onValueChange = {
                    centerInput = it
                    centerMessage = null
                },
                label = { Text("緯度,経度") },
                placeholder = { Text("例: 35.681236, 139.767125") },
                singleLine = true,
                isError = !isCenterValid,
                supportingText = {
                    if (!isCenterValid) {
                        Text("緯度（-90〜90）と経度（-180〜180）をカンマ区切りで入力してください")
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    viewModel.saveMapCenter(centerInput)
                    centerInput = SettingsRepository.normalize(centerInput)
                    centerMessage = if (centerInput.isEmpty()) "地図の中心を解除しました" else "地図の中心を保存しました"
                },
                enabled = isCenterValid && SettingsRepository.normalize(centerInput) != savedCenter,
                modifier = Modifier.fillMaxWidth().focusFrame(ButtonDefaults.shape)
            ) {
                Text("保存")
            }
            centerMessage?.let {
                Text(text = it, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                text = "空欄にすると全員が収まるように表示します。",
                style = MaterialTheme.typography.bodySmall
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "他のメンバーが移動を始めたら通知する",
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = moveNotificationEnabled,
                    onCheckedChange = { viewModel.setMoveNotificationEnabled(it) },
                    modifier = Modifier.focusFrame(CircleShape)
                )
            }
            Text(
                text = "自分が記録中のときだけ、送信のタイミング（速度に応じて2〜20分ごと、段階の変化時は即時）で確認します。",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "URL を知っている人は誰でも全員の位置情報を閲覧・書き換えできるため、共有する相手以外には教えないでください。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
