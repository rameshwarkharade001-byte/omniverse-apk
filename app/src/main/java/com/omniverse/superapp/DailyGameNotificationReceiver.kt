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
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.util.Calendar

class DailyGameNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val slot = intent?.getIntExtra("slot", 0) ?: 0
        showDailyGameNotification(context, slot)
    }

    private fun showDailyGameNotification(context: Context, slot: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(context)

        val dayIndex = (Calendar.getInstance().get(Calendar.DAY_OF_YEAR) + slot * 2) % MESSAGES.size
        val (title, body) = MESSAGES[dayIndex]

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("from_daily_notif", true)
        }
        val pi = PendingIntent.getActivity(
            context,
            1500 + slot,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val largeLogo = try {
            BitmapFactory.decodeResource(context.resources, R.drawable.omniverse_logo)
        } catch (_: Exception) {
            null
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_gamepad)
            .setColor(Color.parseColor("#FF7A00"))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)

        if (largeLogo != null) {
            builder.setLargeIcon(largeLogo)
        }

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID + slot, builder.build())
        } catch (_: SecurityException) {
        }
    }

    companion object {
        private const val CHANNEL_ID = "omniverse_daily_games"
        private const val NOTIFICATION_ID = 15000

        // 3 balanced daily slots: 10:30 AM, 3:30 PM, 8:00 PM
        private val DAILY_SLOTS = listOf(
            Pair(10, 30),
            Pair(15, 30),
            Pair(20, 0)
        )

        private val MESSAGES = listOf(
            "Fresh Game Dropped Today" to "New instant games are live in Omniverse. Tap to play now with zero downloads.",
            "Quick Match Break" to "Over 1,000 racing, action and arcade games ready in one tap.",
            "Trending 3D Racing Picks" to "Top drift, car and bike games are waiting for you right now.",
            "Most Played Action Games" to "Jump into today's top-ranked sniper and action hits instantly.",
            "Try a Surprise Game" to "No extra storage needed. Open Omniverse and hit Random Play.",
            "Keep Your Daily Streak" to "Play one quick game today to extend your gamer streak.",
            "New Puzzle & Arcade Hits" to "Fresh levels and trending games just dropped — open and play."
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
                DAILY_SLOTS.forEachIndexed { idx, (hour, minute) ->
                    val intent = Intent(context, DailyGameNotificationReceiver::class.java).apply {
                        putExtra("slot", idx)
                    }
                    val pi = PendingIntent.getBroadcast(
                        context,
                        15100 + idx,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val cal = Calendar.getInstance().apply {
                        timeInMillis = System.currentTimeMillis()
                        set(Calendar.HOUR_OF_DAY, hour)
                        set(Calendar.MINUTE, minute)
                        set(Calendar.SECOND, 0)
                        if (timeInMillis <= System.currentTimeMillis() + 60_000L) {
                            add(Calendar.DAY_OF_YEAR, 1)
                        }
                    }
                    am.setInexactRepeating(
                        AlarmManager.RTC_WAKEUP,
                        cal.timeInMillis,
                        AlarmManager.INTERVAL_DAY,
                        pi
                    )
                }
            } catch (_: Exception) {
            }
        }
    }
}
