package com.seansun.shentiejingsuan.metro

import android.app.Activity
import android.app.Notification
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.Toast
import com.seansun.shentiejingsuan.alarm.CommuteReminderManager
import com.seansun.shentiejingsuan.core.CommuteProfile
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.PlannedTrip
import com.seansun.shentiejingsuan.core.UniversalMetroPlanner
import com.seansun.shentiejingsuan.data.StoreRepository
import com.seansun.shentiejingsuan.widget.ShenTieQuickWidgetReceiver
import com.seansun.shentiejingsuan.widget.ShenTieWidgetReceiver
import com.seansun.shentiejingsuan.widget.ShenTieWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.LocalDateTime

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

    /**
     * 解决小米澎湃 OS 覆盖安装或后台清理后 NotificationListenerService 假死解绑的问题
     */
    fun ensureNotificationListenerRebound(context: Context) {
        if (!isNotifSyncEnabled(context)) return
        runCatching {
            NotificationListenerService.requestRebind(
                ComponentName(context, MetroExitNotificationService::class.java)
            )
        }
    }

    fun openNotifListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

/**
 * 透明无闪烁快启页：从桌面小组件点击「亮码」时直接提示应刷票种并拉起大都会，避免闪烁主页面
 */
class QuickLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            val repo = StoreRepository(applicationContext)
            val (prof, nextTrip) = runBlocking {
                val (p, t) = repo.snapshot()
                val res = UniversalMetroPlanner.calculate(p, t, LocalDateTime.now())
                p to res.trips.firstOrNull()
            }
            MetroQuickLauncher.launchMetroWithTip(applicationContext, prof, nextTrip)
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}

/**
 * 小米澎湃 OS / 标准安卓一键添加桌面小组件 + 澎湃权限页直达助手
 */
object WidgetPinHelper {
    fun requestPinSmallWidget(context: Context) {
        pinComponent(context, ComponentName(context, ShenTieQuickWidgetReceiver::class.java))
    }

    fun requestPinWideWidget(context: Context) {
        pinComponent(context, ComponentName(context, ShenTieWidgetReceiver::class.java))
    }

    private fun pinComponent(context: Context, provider: ComponentName) {
        val mgr = AppWidgetManager.getInstance(context)
        if (mgr.isRequestPinAppWidgetSupported) {
            val ok = mgr.requestPinAppWidget(provider, null, null)
            if (ok) {
                Toast.makeText(context, "已请求添加！若小米桌面未弹出，请先开启「桌面快捷方式」权限", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, "请先在下方开启小米「桌面快捷方式」权限或解锁桌面布局", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun openXiaomiPermissionEditor(context: Context) {
        val miuiIntent = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            putExtra("extra_pkgname", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(miuiIntent) }.isSuccess) return

        val fallbackMiui = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            putExtra("extra_pkgname", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(fallbackMiui) }.isSuccess) return

        val std = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(std) }
    }
}

/**
 * 可选开启：识别 Metro 大都会进出站通知自动同步计次票（支持 0.5 次进站乘车中、出站自动完结、精确余次覆盖与普通码自动记账）。
 * （不使用无障碍服务 AccessibilityService，严格符合小米应用商店与 Google Play 审核规范）
 */
class MetroExitNotificationService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private var lastDeductMs: Long = 0L
        private var lastEntryMs: Long = 0L
        private val REM_REGEX = Regex("""(?:剩余乘车次数|剩余可用次数|剩余次数|可用次数|剩余|可用|还剩|剩|余)\s*[:：]?\s*(\d{1,2}(?:\.5)?)\s*次?""")
        private val ENTRY_NOTIF_REGEX = Regex("""(?:成功进站|进站成功|已进站)\s*[-—:：]?\s*([^\s\d，。！!|]{1,12})?""")
        private val EXIT_NOTIF_REGEX = Regex("""(?:成功出站|出站成功|已出站)\s*[-—:：]?\s*([^\s\d，。！!|]{1,12})?""")
        private val PAID_REGEX = Regex("""(?:实付|扣款|支付|扣费|金额)\s*[:：]?\s*¥?\s*(\d{1,2}(?:\.\d{1,2})?)\s*元?""")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        runCatching {
            requestRebind(ComponentName(applicationContext, MetroExitNotificationService::class.java))
        }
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

        val isMetroPkg = pkg in MetroQuickLauncher.METRO_PACKAGES
        val mentionsMetro = combined.contains("大都会") || combined.contains("轨道交通计次票") ||
            combined.contains("上海地铁") || combined.contains("申通地铁")
        if (!isMetroPkg && !mentionsMetro) return

        scope.launch {
            val repo = StoreRepository(applicationContext)
            val (prof, trk) = repo.snapshot()
            if (!prof.privacyAccepted) return@launch

            repo.recordCapturedMetroNotification("[$pkg] $combined")

            // 1. 通知直接包含“剩余 X / X.5 次” -> 精确覆盖校准
            val remMatch = REM_REGEX.find(combined)
            if (remMatch != null && trk.hasActivePass && trk.activePass != null) {
                val exactRem = remMatch.groupValues[1].toDoubleOrNull()
                if (exactRem != null && exactRem in 0.0..90.0) {
                    val p = trk.activePass
                    val whole = kotlin.math.floor(exactRem).toInt()
                    repo.calibrateActivePass(
                        tierRides = p.tierRides,
                        priceYuan = p.priceYuan,
                        remainingRides = whole,
                        activatedDate = LocalDate.parse(p.activatedDate),
                        expiryDate = LocalDate.parse(p.expiryDate),
                        sourceLabel = "大都会通知校准(${remMatch.groupValues[1]}次)"
                    )
                    if (exactRem - whole >= 0.4) {
                        repo.onGateEntryHalfRide("大都会通知(.5次乘车中)")
                    }
                    refreshWidgetsAndAlarms(repo)
                    return@launch
                }
            }

            val entryStation = ENTRY_NOTIF_REGEX.find(combined)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val exitStation = EXIT_NOTIF_REGEX.find(combined)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val isEntryOnly = (entryStation != null || combined.contains("进站")) && !combined.contains("出站")
            val isExitOrComplete = !isEntryOnly && (
                exitStation != null || combined.contains("出站") || combined.contains("过闸") ||
                    combined.contains("行程结束") || combined.contains("已完结") ||
                    combined.contains("乘车完成") || combined.contains("核销") ||
                    combined.contains("扣次") || combined.contains("扣减")
                )
            val mentionsPass = combined.contains("计次票") || combined.contains("次票") || combined.contains("抵扣")
            val paid = PAID_REGEX.find(combined)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val now = System.currentTimeMillis()

            // 2. 纯进站通知 -> 若持次票且涉及次票，记为 0.5 次乘车中，不提前扣满
            if (isEntryOnly && trk.hasActivePass && (mentionsPass || isMetroPkg)) {
                if (now - lastEntryMs > 5 * 60 * 1000L) {
                    lastEntryMs = now
                    repo.onGateEntryHalfRide(entryStation?.let { "${it}站进站" } ?: "大都会进站通知")
                    refreshWidgetsAndAlarms(repo)
                }
                return@launch
            }

            // 3. 出站/核销通知 -> 扣完本趟次票（防 6 分钟内重复触发）
            if (trk.hasActivePass && ((mentionsPass && isExitOrComplete) || (isMetroPkg && isExitOrComplete && (paid == null || paid == 0.0)))) {
                if (now - lastDeductMs > 6 * 60 * 1000L) {
                    lastDeductMs = now
                    repo.consumeOnePassRide(exitStation?.let { "${it}站出站自动扣次" } ?: "大都会出站通知自动扣次")
                    refreshWidgetsAndAlarms(repo)
                }
            } else if (paid != null && paid > 0.0 && (isMetroPkg || mentionsMetro)) {
                // 4. 普通码实付扣款自动记账
                repo.recordRealNormalFarePaid(paid, "大都会普通码扣款 ¥$paid")
                refreshWidgetsAndAlarms(repo)
            }
        }
    }

    private suspend fun refreshWidgetsAndAlarms(repo: StoreRepository) {
        val (prof, trk) = repo.snapshot()
        CommuteReminderManager.scheduleOrCancel(applicationContext, prof, trk)
        ShenTieWidgetUpdater.updateAll(applicationContext)
    }
}
