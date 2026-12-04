package com.seansun.shentiejingsuan.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.core.app.NotificationCompat
import com.seansun.shentiejingsuan.MainActivity
import com.seansun.shentiejingsuan.R
import com.seansun.shentiejingsuan.core.CommuteProfile
import com.seansun.shentiejingsuan.core.PassChannel
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.UniversalMetroPlanner
import com.seansun.shentiejingsuan.core.UserTrackerState
import com.seansun.shentiejingsuan.data.StoreRepository
import com.seansun.shentiejingsuan.metro.QuickLaunchActivity
import com.seansun.shentiejingsuan.widget.ShenTieWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDateTime

/**
 * 100% 合规的「灵动岛 / 超级岛 / 实时刷码胶囊」管理器：
 * - 零无障碍、零悬浮窗权限，仅复用标准 POST_NOTIFICATIONS 通知权限；
 * - 兼容 Android 15/16 Live Updates (Promoted Ongoing + shortCriticalText)、小米澎湃 OS 超级岛/焦点通知 (miui.focus.param) 与全安卓机型置顶状态栏卡片；
 * - 实时展示本趟应刷「计次票码」还是「普通单人码」、余次及在途状态，提供「⚡ 一键亮码」「已乘车-1」「收起」快捷按钮。
 */
object ShenTieLiveIslandManager {
    const val CHANNEL_ID = "shentie_live_island_channel"
    private const val NOTIF_ID = 3099

    const val ACTION_ISLAND_DEDUCT = "com.seansun.shentiejingsuan.ISLAND_DEDUCT"
    const val ACTION_ISLAND_DISMISS = "com.seansun.shentiejingsuan.ISLAND_DISMISS"

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "灵动岛 / 实时刷码胶囊",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "在状态栏/灵动岛常驻显示下一趟应刷票种与余次，支持一键亮码"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    fun cancel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_ID)
    }

    fun sync(context: Context, profile: CommuteProfile, tracker: UserTrackerState) {
        if (!profile.privacyAccepted || !profile.liveIslandEnabled) {
            cancel(context)
            return
        }
        ensureChannel(context)

        val now = LocalDateTime.now()
        val res = UniversalMetroPlanner.calculate(profile, tracker, now)
        val next = res.trips.firstOrNull()
        val active = if (tracker.hasActivePass) tracker.activePass else null
        val inTransit = active?.isHalfRideInTransit == true
        val isPass = inTransit || next?.payChoice == PayChoice.PASS
        val dispRem = active?.displayRemaining ?: "—"

        val appShort = when (profile.passChannel) {
            PassChannel.SH_TRANSIT_CARD -> "上海交通卡"
            PassChannel.SUISHENXING -> "随申行"
            PassChannel.UNIONPAY_NFC -> "NFC/大都会"
            PassChannel.METRO_DADUHUI -> "大都会"
        }

        val capsuleShort = when {
            inTransit -> "进站中·余$dispRem"
            next == null -> "申铁精算"
            isPass && active != null -> "计次票·余$dispRem"
            isPass -> "刷计次票"
            else -> "普通码·¥${next.fareYuan}"
        }

        val title = when {
            inTransit -> "🚇 进站乘车中 · 计次票余 $dispRem 次"
            next == null -> "申铁精算 · 暂无待执行行程"
            isPass -> "🟢 本趟刷【计次票码】· 余 $dispRem 次"
            else -> "🔵 本趟切【普通单人码 · ¥${next.fareYuan}】"
        }

        val body = when {
            inTransit -> "出站时请继续刷同一计次票码；点下方可快速亮码或手动完结"
            next != null -> "${next.time} ${next.fromStation} → ${next.toStation}（${next.fareYuan}元）· 默认打开$appShort"
            else -> "打开申铁精算设置通勤起终点站点"
        }

        val accentHex = when {
            inTransit -> "#D97706"
            isPass -> "#065F46"
            else -> "#1D4ED8"
        }

        val openAppPi = PendingIntent.getActivity(
            context,
            3101,
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val quickLaunchPi = PendingIntent.getActivity(
            context,
            3102,
            Intent(context, QuickLaunchActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val deductPi = PendingIntent.getBroadcast(
            context,
            3103,
            Intent(context, LiveIslandActionReceiver::class.java).apply { action = ACTION_ISLAND_DEDUCT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissPi = PendingIntent.getBroadcast(
            context,
            3104,
            Intent(context, LiveIslandActionReceiver::class.java).apply { action = ACTION_ISLAND_DISMISS },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 兼容 Android 15/16 Live Updates 胶囊字段 + 小米澎湃 OS 超级岛/焦点通知协议
        val islandExtras = Bundle().apply {
            putBoolean("android.requestPromotedOngoing", true)
            putString("android.shortCriticalText", capsuleShort)
            val miuiFocusJson = JSONObject().apply {
                put(
                    "param_v2",
                    JSONObject().apply {
                        put("business", "shentie_metro_ride")
                        put("ticker", capsuleShort)
                        put("enableFloat", false)
                        put("updatable", true)
                        put(
                            "baseInfo",
                            JSONObject().apply {
                                put("type", 1)
                                put("title", title)
                                put("content", body)
                                put("colorTitle", accentHex)
                            }
                        )
                        put(
                            "capsule",
                            JSONObject().apply {
                                put("content", capsuleShort)
                                put("bgColor", accentHex)
                                put("contentColor", "#FFFFFF")
                            }
                        )
                    }
                )
            }.toString()
            putString("miui.focus.param", miuiFocusJson)
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setColor(Color.parseColor(accentHex))
            .setColorized(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppPi)
            .addExtras(islandExtras)
            .addAction(0, "⚡ 打开$appShort", quickLaunchPi)

        if (active != null && isPass) {
            builder.addAction(0, if (inTransit) "已出站(-0.5)" else "已乘车(-1)", deductPi)
        }
        builder.addAction(0, "关闭胶囊", dismissPi)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIF_ID, builder.build()) }
    }
}

class LiveIslandActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = StoreRepository(context.applicationContext)
                when (action) {
                    ShenTieLiveIslandManager.ACTION_ISLAND_DEDUCT -> {
                        repo.consumeOnePassRide("灵动岛快捷扣次")
                        val (p, t) = repo.snapshot()
                        ShenTieLiveIslandManager.sync(context.applicationContext, p, t)
                        ShenTieWidgetUpdater.updateAll(context.applicationContext)
                        CommuteReminderManager.scheduleOrCancel(context.applicationContext, p, t)
                    }
                    ShenTieLiveIslandManager.ACTION_ISLAND_DISMISS -> {
                        repo.updateProfile { it.copy(liveIslandEnabled = false) }
                        ShenTieLiveIslandManager.cancel(context.applicationContext)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
