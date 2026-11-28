package com.seansun.shentiejingsuan.alarm

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.seansun.shentiejingsuan.MainActivity
import com.seansun.shentiejingsuan.core.CommuteProfile
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.UniversalMetroPlanner
import com.seansun.shentiejingsuan.core.UserTrackerState
import com.seansun.shentiejingsuan.data.StoreRepository
import com.seansun.shentiejingsuan.widget.ShenTieWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object CommuteReminderManager {
    const val CHANNEL_ID = "shentie_commute_channel"
    const val ACTION_REMIND = "com.seansun.shentiejingsuan.ACTION_REMIND"
    private const val REQ_ALARM = 2001

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "乘车刷码与续票提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "进站前提示刷计次票或普通码，防止误刷"
        }
        nm.createNotificationChannel(channel)
    }

    fun scheduleOrCancel(context: Context, profile: CommuteProfile, tracker: UserTrackerState) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, CommuteAlarmReceiver::class.java).apply { action = ACTION_REMIND }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (!profile.remindersEnabled || !profile.privacyAccepted) {
            am.cancel(pi)
            return
        }

        val now = LocalDateTime.now()
        val result = UniversalMetroPlanner.calculate(profile, tracker, now.toLocalDate())
        val nextTrip = result.trips.firstOrNull {
            LocalDateTime.of(it.date, it.time).isAfter(now.plusSeconds(10))
        } ?: return

        val triggerMillis = LocalDateTime.of(nextTrip.date, nextTrip.time)
            .atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
        }
    }
}

class CommuteAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = StoreRepository(context.applicationContext)
                val (profile, tracker) = repo.snapshot()
                if (profile.privacyAccepted && profile.remindersEnabled) {
                    CommuteReminderManager.ensureChannel(context)
                    val today = LocalDate.now()
                    val res = UniversalMetroPlanner.calculate(profile, tracker, today)
                    val nowTime = LocalDateTime.now().toLocalTime()
                    val trip = res.trips.firstOrNull {
                        it.date == today && kotlin.math.abs(it.time.toSecondOfDay() - nowTime.toSecondOfDay()) <= 1800
                    }
                    if (trip != null) {
                        val badge = if (trip.payChoice == PayChoice.PASS) profile.passChannel.passBadge else profile.passChannel.qrBadge
                        val warn = when {
                            trip.triggersNewPass != null -> "【进站前请买并激活 ${trip.triggersNewPass.tierRides} 次票】"
                            trip.isIntentionalSkipPass -> "【注意切回普通乘车码，留次票保通勤】"
                            else -> ""
                        }
                        val openPi = PendingIntent.getActivity(
                            context, 0, Intent(context, MainActivity::class.java),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        val notif = NotificationCompat.Builder(context, CommuteReminderManager.CHANNEL_ID)
                            .setSmallIcon(android.R.drawable.ic_dialog_info)
                            .setContentTitle("$warn${trip.fromStation} → ${trip.toStation}")
                            .setContentText("本趟推荐：$badge")
                            .setStyle(NotificationCompat.BigTextStyle().bigText("$warn\n本趟推荐：$badge\n${profile.passChannel.switchTip}"))
                            .setPriority(NotificationCompat.PRIORITY_HIGH)
                            .setContentIntent(openPi)
                            .setAutoCancel(true)
                            .build()
                        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(trip.index + 5000, notif)
                    }
                }
                CommuteReminderManager.scheduleOrCancel(context.applicationContext, profile, tracker)
                ShenTieWidgetUpdater.updateAll(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}

class CommuteBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = StoreRepository(context.applicationContext)
                val (profile, tracker) = repo.snapshot()
                if (profile.privacyAccepted) {
                    CommuteReminderManager.scheduleOrCancel(context.applicationContext, profile, tracker)
                    ShenTieWidgetUpdater.updateAll(context.applicationContext)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
