package com.omniverse.superapp

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.util.Calendar

class DailyGameNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        showDailyGameNotification(context)
    }

    private fun showDailyGameNotification(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(context)

        val slot = 0
        val dayIndex = Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % MESSAGES.size
        val (title, body) = MESSAGES[dayIndex]

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("from_daily_notif", true)
        }
        val pi = PendingIntent.getActivity(
            context,
            1401,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    companion object {
        private const val CHANNEL_ID = "omniverse_daily_games"
        private const val NOTIFICATION_ID = 14001
        private const val ALARM_REQ_CODE = 14002

        private val MESSAGES = listOf(
            "🎮 Fresh Game Dropped Today!" to "New instant games are ready in Omniverse. Tap to Play Now — zero downloads!",
            "🔥 Ready for a Quick Match?" to "1,000+ racing, action & arcade games waiting for you. Jump in!",
            "🏎️ New 3D Racing & Drift Picks Live!" to "Play top trending car & bike games instantly in 1 tap.",
            "⚔️ Trending Action & Sniper Games" to "Today's most played games are live — tap Play Now!",
            "🎲 Try Today's Surprise Game!" to "No storage needed. Open Omniverse and hit Random Play!",
            "🏆 Keep Your Daily Streak Alive!" to "Play 1 quick game today and keep your gamer streak going.",
            "🎯 Fresh Arcade & Puzzle Hits" to "New levels and trending games just dropped — play now!"
        )

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val ch = NotificationChannel(
                        CHANNEL_ID,
                        "Daily New Games",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Daily trending instant game alerts"
                    }
                    nm.createNotificationChannel(ch)
                }
            }
        }

        fun scheduleDaily(context: Context) {
            try {
                ensureChannel(context)
                val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val intent = Intent(context, DailyGameNotificationReceiver::class.java)
                val pi = PendingIntent.getBroadcast(
                    context,
                    ALARM_REQ_CODE,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val cal = Calendar.getInstance().apply {
                    timeInMillis = System.currentTimeMillis()
                    set(Calendar.HOUR_OF_DAY, 10)
                    set(Calendar.MINUTE, 30)
                    set(Calendar.SECOND, 0)
                    if (timeInMillis <= System.currentTimeMillis() + 60_000L) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }

                listOf(Pair(10,30),Pair(15,30),Pair(20,0)).forEachIndexed { idx, (hh,mm) ->
                    val ci = Calendar.getInstance().apply {
                        timeInMillis = System.currentTimeMillis()
                        set(Calendar.HOUR_OF_DAY, hh); set(Calendar.MINUTE, mm); set(Calendar.SECOND, 0)
                        if (timeInMillis <= System.currentTimeMillis() + 60_000L) add(Calendar.DAY_OF_YEAR, 1)
                    }
                    val pii = PendingIntent.getBroadcast(context, 15100+idx, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    am.setInexactRepeating(AlarmManager.RTC_WAKEUP, ci.timeInMillis, AlarmManager.INTERVAL_DAY, pii)
                }
            } catch (_: Exception) {
            }
        }
    }
}
