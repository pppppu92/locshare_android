package com.pppppu92.locshare.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 端末の再起動とアプリの更新のあとに、監視を再開する */
class ResumeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        LocationForegroundService.resumeIfMonitoring(context)
    }
}
