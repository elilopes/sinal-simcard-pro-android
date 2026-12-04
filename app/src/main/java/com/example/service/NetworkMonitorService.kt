package com.example.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.example.data.NotificationHelper
import com.example.domain.CellularMonitorRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class NetworkMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
        val repo = CellularMonitorRepository.getInstance(this)
        repo.startMonitoring()

        val initialNotification = NotificationHelper.buildMonitorNotification(
            this,
            repo.telemetry.value
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NotificationHelper.MONITOR_NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NotificationHelper.MONITOR_NOTIFICATION_ID, initialNotification)
        }

        val notifManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        collectorJob = serviceScope.launch {
            repo.telemetry.collect { state ->
                if (!repo.isShuttingDown &&
                    state.realtimeNotificationEnabled &&
                    NotificationHelper.canPostNotifications(this@NetworkMonitorService)
                ) {
                    val updated = NotificationHelper.buildMonitorNotification(this@NetworkMonitorService, state)
                    notifManager.notify(NotificationHelper.MONITOR_NOTIFICATION_ID, updated)
                }
            }
        }

        if (repo.isShuttingDown) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP_MONITORING || action == NotificationHelper.ACTION_CLOSE_APP) {
            if (action == NotificationHelper.ACTION_CLOSE_APP) {
                CellularMonitorRepository.getInstance(applicationContext).shutdownCompletely()
            }
            NotificationHelper.cancelAll(this)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        collectorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP_MONITORING = "com.example.ACTION_STOP_MONITORING"

        fun start(context: Context) {
            val intent = Intent(context, NetworkMonitorService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NetworkMonitorService::class.java))
        }
    }
}
