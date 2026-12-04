package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.NotificationHelper
import com.example.domain.CellularMonitorRepository

class CloseAppReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == NotificationHelper.ACTION_CLOSE_APP) {
            val appCtx = context.applicationContext
            CellularMonitorRepository.getInstance(appCtx).shutdownCompletely()
            NetworkMonitorService.stop(appCtx)
            NotificationHelper.cancelAll(appCtx)
        }
    }
}
