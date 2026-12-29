package com.pppppu92.locshare.ui

import android.view.KeyEvent

/** 決定を押し続けたとき、縮小 1 段階あたりのキーリピートの回数（リピートは約 50 ミリ秒ごとなので約 0.4 秒） */
private const val ZOOM_OUT_REPEATS = 8

/**
 * TV のリモコンのキーを地図の操作に変換する。
 * 十字キーでスクロール（押し続けると連続）、決定で拡大、決定の長押しで縮小（押し続けると連続）
 *
 * @param onPan スクロールする向き（右と下が正。-1、0、1）
 * @param onZoom ズームレベルの増減
 */
internal class TvMapKeys(
    private val onPan: (x: Int, y: Int) -> Unit,
    private val onZoom: (delta: Int) -> Unit
) {
    /** 決定を長押しして縮小した後、離したときに拡大しないための印 */
    private var longPressed = false

    /** 地図の操作として処理したら true を返す（戻るなど、ほかのキーは処理しない） */
    fun handle(keyCode: Int, isDown: Boolean, repeatCount: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (isDown) onPan(-1, 0)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (isDown) onPan(1, 0)
            KeyEvent.KEYCODE_DPAD_UP -> if (isDown) onPan(0, -1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (isDown) onPan(0, 1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> when {
                !isDown -> if (!longPressed) onZoom(1)
                repeatCount == 0 -> longPressed = false
                // 最初のリピートを長押しとみなして縮小し、以降は速すぎないよう間引いて続ける
                else -> {
                    longPressed = true
                    if ((repeatCount - 1) % ZOOM_OUT_REPEATS == 0) onZoom(-1)
                }
            }
            else -> return false
        }
        return true
    }
}
