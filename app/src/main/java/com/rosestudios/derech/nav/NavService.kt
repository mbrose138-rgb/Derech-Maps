package com.rosestudios.derech.nav

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.rosestudios.derech.MainActivity
import com.rosestudios.derech.R

/**
 * Keeps navigation going when the screen turns off or you switch apps. Without it Android cuts an
 * app's location to a few updates an hour once it's in the background, and navigation freezes.
 * It only shows the "Navigating" notification; the location itself is handled by the app as usual.
 */
class NavService : Service() {
    companion object {
        private const val CHANNEL = "navigation"
        private const val ID = 7

        fun start(ctx: Context, to: String) {
            val i = Intent(ctx, NavService::class.java).putExtra("to", to)
            runCatching { if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i) }
        }

        fun stop(ctx: Context) { runCatching { ctx.stopService(Intent(ctx, NavService::class.java)) } }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Navigation", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while Derech is guiding you"
            })
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val to = intent?.getStringExtra("to").orEmpty()
        val n: Notification = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this))
            .setSmallIcon(R.drawable.ic_launcher_mono)
            .setContentTitle("Navigating" + if (to.isNotBlank()) " to $to" else "")
            .setContentText("Tap to open Derech")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(ID, n)
        }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }
}
