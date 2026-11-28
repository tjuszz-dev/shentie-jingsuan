package com.seansun.shentiejingsuan.metro

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.Toast
import com.seansun.shentiejingsuan.alarm.CommuteReminderManager
import com.seansun.shentiejingsuan.core.CommuteProfile
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.PlannedTrip
import com.seansun.shentiejingsuan.data.StoreRepository
import com.seansun.shentiejingsuan.widget.ShenTieWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object MetroQuickLauncher {
    val METRO_PACKAGES = listOf(
        "com.shmetro",
        "cn.shmetro.metro",
        "com.leting.metro"
    )

    fun launchMetroWithTip(context: Context, profile: CommuteProfile, nextTrip: PlannedTrip?) {
        nextTrip?.let { t ->
            val tip = if (t.payChoice == PayChoice.PASS) {
                "🟢 本趟请刷：${profile.passChannel.passBadge}（后剩 ${t.passRemainingAfter ?: "-"} 次）"
            } else {
                "🔵 本趟请切回：${profile.passChannel.qrBadge}（${t.fareYuan}元，留次票保通勤！）"
            }
            Toast.makeText(context, tip, Toast.LENGTH_LONG).show()
        }

        val pm = context.packageManager
        for (pkg in METRO_PACKAGES) {
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                if (runCatching { context.startActivity(launch) }.isSuccess) return
            }
        }
        val scheme = Intent(Intent.ACTION_VIEW, Uri.parse("shmetro://")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(scheme) }.isSuccess) return

        Toast.makeText(context, "未检测到 Metro 大都会 App", Toast.LENGTH_SHORT).show()
    }

    fun isNotifSyncEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        val cn = ComponentName(context, MetroExitNotificationService::class.java)
        return flat.split(":").any { ComponentName.unflattenFromString(it) == cn }
    }

    fun openNotifListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

/**
 * 可选开启：识别 Metro 大都会出站通知自动扣减计次票 1 次或直接校准“剩余 X 次”，省去手动点击。
 * （注意：不使用无障碍服务 AccessibilityService，确保符合小米应用商店上架安全审核规范）
 */
class MetroExitNotificationService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private var lastDeductMs: Long = 0L
        private val REM_REGEX = Regex("""(?:剩余|可用|还剩|余)\s*[:：]?\s*(\d{1,2})\s*次""")
        private val PAID_REGEX = Regex("""(?:实付|扣款|支付|扣费|金额)\s*[:：]?\s*¥?\s*(\d{1,2}(?:\.\d{1,2})?)\s*元?""")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (pkg == packageName) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val combined = listOf(title, big.ifEmpty { text }).filter { it.isNotEmpty() }.joinToString(" | ")
        if (combined.isBlank()) return

        val isMetro = pkg in MetroQuickLauncher.METRO_PACKAGES ||
            combined.contains("大都会") || combined.contains("轨道交通计次票") || combined.contains("上海地铁")
        if (!isMetro) return

        scope.launch {
            val repo = StoreRepository(applicationContext)
            val (prof, trk) = repo.snapshot()
            if (!prof.privacyAccepted || !trk.hasActivePass || trk.activePass == null) return@launch

            val remMatch = REM_REGEX.find(combined)
            if (remMatch != null) {
                val exactRem = remMatch.groupValues[1].toIntOrNull()
                if (exactRem != null) {
                    val p = trk.activePass
                    repo.calibrateActivePass(
                        tierRides = p.tierRides,
                        priceYuan = p.priceYuan,
                        remainingRides = exactRem,
                        activatedDate = java.time.LocalDate.parse(p.activatedDate),
                        expiryDate = java.time.LocalDate.parse(p.expiryDate)
                    )
                    refreshWidgetsAndAlarms(repo)
                    return@launch
                }
            }

            val isExit = combined.contains("出站") || combined.contains("行程结束") ||
                combined.contains("核销") || combined.contains("扣减1次") || combined.contains("扣减 1 次")
            val mentionsPass = combined.contains("计次票") || combined.contains("次票") || combined.contains("抵扣")
            val paid = PAID_REGEX.find(combined)?.groupValues?.getOrNull(1)?.toDoubleOrNull()

            val now = System.currentTimeMillis()
            if ((mentionsPass && isExit) || (pkg in MetroQuickLauncher.METRO_PACKAGES && isExit && (paid == null || paid == 0.0))) {
                if (now - lastDeductMs > 5 * 60 * 1000L) {
                    lastDeductMs = now
                    repo.consumeOnePassRide("大都会出站通知自动扣次")
                    refreshWidgetsAndAlarms(repo)
                }
            }
        }
    }

    private suspend fun refreshWidgetsAndAlarms(repo: StoreRepository) {
        val (prof, trk) = repo.snapshot()
        CommuteReminderManager.scheduleOrCancel(applicationContext, prof, trk)
        ShenTieWidgetUpdater.updateAll(applicationContext)
    }
}
