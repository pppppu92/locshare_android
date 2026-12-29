package com.pppppu92.locshare.ui

import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * リモコンやキーボードで選択中（フォーカス中）の部品を太い枠で囲む。
 * Material3 の標準の表示は色がわずかに変わるだけで、TV では見分けにくいため。タッチ操作では表示されない
 */
@Composable
internal fun Modifier.focusFrame(shape: Shape): Modifier {
    var isFocused by remember { mutableStateOf(false) }
    val tracked = onFocusChanged { isFocused = it.hasFocus }
    if (!isFocused) return tracked
    // 地図やボタンがどの色でも見えるよう、明暗の 2 色を重ねる（先に書いた枠が上に描かれる）
    return tracked
        .border(4.dp, MaterialTheme.colorScheme.onSurface, shape)
        .border(6.dp, MaterialTheme.colorScheme.surface, shape)
}
