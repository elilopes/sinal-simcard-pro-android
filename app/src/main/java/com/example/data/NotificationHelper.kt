package com.example.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.CellularTelemetryState
import com.example.model.NetworkHealthStatus
import com.example.service.CloseAppReceiver

object NotificationHelper {
    const val MONITOR_CHANNEL_ID = "sinalpro_monitor_channel"
    const val ALERT_CHANNEL_ID = "sinalpro_alert_channel"
    const val MONITOR_NOTIFICATION_ID = 1001
    private const val ALERT_NOTIFICATION_BASE_ID = 2000

    const val ACTION_RECONNECT_NOW = "com.example.ACTION_RECONNECT_NOW"
    const val ACTION_CLOSE_APP = "com.example.ACTION_CLOSE_APP"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val monitorChannel = NotificationChannel(
                MONITOR_CHANNEL_ID,
                context.getString(R.string.notification_channel_monitor_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_monitor_desc)
                setShowBadge(false)
            }

            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID,
                context.getString(R.string.notification_channel_alert_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_alert_desc)
                enableVibration(true)
            }

            manager.createNotificationChannel(monitorChannel)
            manager.createNotificationChannel(alertChannel)
        }
    }

    fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun cancelAll(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancelAll()
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancelAll()
        } catch (_: Exception) {
        }
    }

    private fun buildCloseAppPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val closeIntent = Intent(context, CloseAppReceiver::class.java).apply {
            action = ACTION_CLOSE_APP
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            closeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildMonitorNotification(context: Context, state: CellularTelemetryState): Notification {
        ensureChannels(context)
        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val reconnectIntent = PendingIntent.getActivity(
            context,
            1,
            Intent(context, MainActivity::class.java).apply {
                action = ACTION_RECONNECT_NOW
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dbmText = state.signalDbm?.let { "$it dBm" } ?: "-- dBm"
        val title = "${state.carrierName} • ${state.generation.shortLabel} ($dbmText)"
        val body = "${state.healthStatus.label} — ${state.rootCause.headline}"

        val iconRes = when (state.healthStatus) {
            NetworkHealthStatus.STABLE -> android.R.drawable.stat_sys_data_bluetooth // fallback clean system icon or custom
            NetworkHealthStatus.UNSTABLE -> android.R.drawable.stat_sys_warning
            NetworkHealthStatus.UNAVAILABLE -> android.R.drawable.stat_notify_error
        }

        val smallIcon = if (state.healthStatus == NetworkHealthStatus.STABLE) {
            R.drawable.ic_stat_signal
        } else {
            iconRes
        }

        val closeAppIntent = buildCloseAppPendingIntent(context, 99)

        return NotificationCompat.Builder(context, MONITOR_CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$body\n${state.rootCause.summary}"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(
                R.drawable.ic_stat_signal,
                "Reconectar",
                reconnectIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Fechar App",
                closeAppIntent
            )
            .build()
    }

    fun postAlertNotification(
        context: Context,
        title: String,
        message: String,
        isCritical: Boolean,
        tagId: Int = 1
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            10 + tagId,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val settingsIntent = PendingIntent.getActivity(
            context,
            20 + tagId,
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val reconnectIntent = PendingIntent.getActivity(
            context,
            30 + tagId,
            Intent(context, MainActivity::class.java).apply {
                action = ACTION_RECONNECT_NOW
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val closeAppIntent = buildCloseAppPendingIntent(context, 40 + tagId)

        val builder = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(
                if (isCritical) android.R.drawable.stat_notify_error
                else R.drawable.ic_stat_signal
            )
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .addAction(R.drawable.ic_stat_signal, "Reconectar", reconnectIntent)
            .addAction(android.R.drawable.ic_menu_preferences, "Rede 3G/4G", settingsIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Fechar App", closeAppIntent)

        try {
            NotificationManagerCompat.from(context)
                .notify(ALERT_NOTIFICATION_BASE_ID + tagId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked mid-flight
        }
    }
}
