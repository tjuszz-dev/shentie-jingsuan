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
import com.seansun.shentiejingsuan.core.PassChannel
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
    val DADUHUI_PACKAGES = listOf(
        "com.app.shanghai.metro",
        "com.shmetro",
        "cn.shmetro.metro",
        "com.leting.metro"
    )

    val SPTCC_PACKAGES = listOf(
        "com.jiuyu.sptcc.cordova",
        "com.jiuyu.sptcc",
        "com.sptcc.cht",
        "cn.sptcc.app"
    )

    val SUISHENXING_PACKAGES = listOf(
        "cn.shmaas.maas"
    )

    val METRO_PACKAGES = DADUHUI_PACKAGES + SPTCC_PACKAGES + SUISHENXING_PACKAGES

    @Volatile
    private var activeSyncWindowUntilMs: Long = 0L

    @Volatile
    var syncSessionHintShown: Boolean = false

    fun beginActiveSyncWindow(durationMs: Long = 120_000L) {
        activeSyncWindowUntilMs = System.currentTimeMillis() + durationMs
        syncSessionHintShown = false
    }

    fun isInActiveSyncWindow(nowMs: Long = System.currentTimeMillis()): Boolean {
        return nowMs <= activeSyncWindowUntilMs
    }

    fun clearActiveSyncWindow() {
        activeSyncWindowUntilMs = 0L
        syncSessionHintShown = false
    }

    fun resolveLaunchIntent(context: Context, channel: PassChannel = PassChannel.METRO_DADUHUI): Intent? {
        val pm = context.packageManager
        val primaryList = when (channel) {
            PassChannel.SH_TRANSIT_CARD -> SPTCC_PACKAGES
            PassChannel.SUISHENXING -> SUISHENXING_PACKAGES
            else -> DADUHUI_PACKAGES
        }
        for (pkg in primaryList) {
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                return launch
            }
        }
        val scheme = when (channel) {
            PassChannel.SH_TRANSIT_CARD -> "sptcc://"
            PassChannel.SUISHENXING -> return null
            else -> "shmetro://"
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse(scheme)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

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
        val targetPkgs = when (profile.passChannel) {
            PassChannel.SH_TRANSIT_CARD -> SPTCC_PACKAGES
            PassChannel.SUISHENXING -> SUISHENXING_PACKAGES
            else -> DADUHUI_PACKAGES
        }
        for (pkg in targetPkgs) {
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                if (runCatching { context.startActivity(launch) }.isSuccess) return
            }
        }
        val schemeUri = when (profile.passChannel) {
            PassChannel.SH_TRANSIT_CARD -> "sptcc://"
            PassChannel.SUISHENXING -> null
            else -> "shmetro://"
        }
        if (schemeUri != null) {
            val scheme = Intent(Intent.ACTION_VIEW, Uri.parse(schemeUri)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(scheme) }.isSuccess) return
        }

        val appLabel = when (profile.passChannel) {
            PassChannel.SH_TRANSIT_CARD -> "上海交通卡"
            PassChannel.SUISHENXING -> "随申行"
            else -> "Metro 大都会"
        }
        Toast.makeText(context, "未检测到已安装「$appLabel」App", Toast.LENGTH_SHORT).show()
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
 * 纯函数解析器：基于上海地铁 Metro 大都会真实通知/文案特征做无歧义识别，便于单测回归验证。
 */
data class ParsedMetroNotice(
    val remainingRides: Double? = null,
    val expiryDate: LocalDate? = null,
    val entryStation: String? = null,
    val exitStation: String? = null,
    val isEntryOnly: Boolean = false,
    val isExitOrComplete: Boolean = false,
    val isSingleTicketPageOrNotice: Boolean = false,
    val isPassSignal: Boolean = false,
    val actualPaidYuan: Double? = null
)

object MetroNotificationParser {
    private val REM_REGEX = Regex("""(?:剩余乘车次数|剩余可用次数|剩余次数|可用次数|剩余|可用|还剩|剩|余)\s*[:：]?\s*(\d{1,2}(?:\.5)?)\s*次?""")
    private val EXPIRY_REGEX = Regex("""(?:到期时间|有效期至|到期日)\s*[:：]?\s*(\d{4}-\d{2}-\d{2})""")
    private val ENTRY_NOTIF_REGEX = Regex("""(?:成功进站|进站成功|已进站)\s*[-—:：]?\s*([^\s\d，。！!|]{1,12})?""")
    private val EXIT_NOTIF_REGEX = Regex("""(?:成功出站|出站成功|已出站)\s*[-—:：]?\s*([^\s\d，。！!|]{1,12})?""")
    private val PAID_REGEX = Regex("""(?:实付|实际扣款|扣款成功|已扣款|支付成功|实扣|扣费)\s*[:：]?\s*¥?\s*(\d{1,2}(?:\.\d{1,2})?)\s*元?""")

    fun parse(combined: String): ParsedMetroNotice {
        val rem = REM_REGEX.find(combined)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in 0.0..90.0 }
        val exp = EXPIRY_REGEX.find(combined)?.groupValues?.getOrNull(1)?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }

        // 1. 「单人票」页独有特征：单人票 +（无感换乘 / 默认支付方式）；同时剔除顶部横幅「11月26日开售轨道交通计次票」误匹配
        val isSingleTicket = combined.contains("单人票") &&
            (combined.contains("无感换乘") || combined.contains("默认支付方式"))
        val strippedPromo = combined
            .replace("11月26日开售轨道交通计次票", "")
            .replace("开售轨道交通计次票", "")

        // 2. 计次票独有特征：剩余:XX次 + 到期时间：YYYY-MM-DD，或非横幅/非单人票场景下明确出现计次票核销文案
        val isPassSignal = !isSingleTicket && (
            rem != null ||
                exp != null ||
                strippedPromo.contains("计次票") ||
                strippedPromo.contains("次票") ||
                strippedPromo.contains("抵扣")
            )

        val entryStation = ENTRY_NOTIF_REGEX.find(combined)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        val exitStation = EXIT_NOTIF_REGEX.find(combined)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        val isEntryOnly = (entryStation != null || combined.contains("进站")) && !combined.contains("出站")
        val isExitOrComplete = !isEntryOnly && (
            exitStation != null || combined.contains("出站") || combined.contains("过闸") ||
                combined.contains("行程结束") || combined.contains("已完结") ||
                combined.contains("乘车完成") || combined.contains("核销") ||
                combined.contains("扣次") || combined.contains("扣减")
            )

        // 3. 实测：计次票出站同样显示「本次乘车费用预计将会在30分钟内扣除」，绝不能据此判成普通码！
        //    只有出现明确实付金额且不含“预计将会在30分钟内扣除”等延迟扣费提示时，才判定为普通码实付扣款。
        val isDelayedNoticeOnly = combined.contains("预计将会在") || combined.contains("30分钟内扣除")
        val paid = if (isDelayedNoticeOnly) {
            null
        } else {
            PAID_REGEX.find(combined)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it > 0.0 }
        }

        return ParsedMetroNotice(
            remainingRides = rem,
            expiryDate = exp,
            entryStation = entryStation,
            exitStation = exitStation,
            isEntryOnly = isEntryOnly,
            isExitOrComplete = isExitOrComplete,
            isSingleTicketPageOrNotice = isSingleTicket,
            isPassSignal = isPassSignal,
            actualPaidYuan = paid
        )
    }
}

/**
 * 可选开启：识别 Metro 大都会进出站通知自动同步计次票（支持 0.5 次进站乘车中、出站自动完结、精确余次/到期日校准与普通码自动记账）。
 * （不使用无障碍服务 AccessibilityService，严格符合小米应用商店与 Google Play 审核规范）
 */
class MetroExitNotificationService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    companion object {
        private var lastDeductMs: Long = 0L
        private var lastEntryMs: Long = 0L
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
        val mentionsMetro = combined.contains("大都会") || combined.contains("上海地铁") ||
            combined.contains("申通地铁") || combined.contains("随申行") || combined.contains("上海交通卡")
        if (!isMetroPkg && !mentionsMetro) return

        val parsed = MetroNotificationParser.parse(combined)

        scope.launch {
            val repo = StoreRepository(applicationContext)
            val (prof, trk) = repo.snapshot()
            if (!prof.privacyAccepted) return@launch

            repo.recordCapturedMetroNotification("[$pkg] $combined")

            // 1. 计次票专属特征（剩余:XX次 / 到期时间：YYYY-MM-DD）：仅在非在途状态或明确给出 .5 次时自动校准真实余次与到期日
            if (parsed.isPassSignal && parsed.remainingRides != null && trk.hasActivePass && trk.activePass != null) {
                val p = trk.activePass
                val hasHalf = (parsed.remainingRides - kotlin.math.floor(parsed.remainingRides)) >= 0.4
                if (!p.isHalfRideInTransit || hasHalf) {
                    val whole = kotlin.math.floor(parsed.remainingRides).toInt()
                    val expDate = parsed.expiryDate ?: LocalDate.parse(p.expiryDate)
                    repo.calibrateActivePass(
                        tierRides = p.tierRides,
                        priceYuan = p.priceYuan,
                        remainingRides = whole,
                        activatedDate = expDate.minusDays(30),
                        expiryDate = expDate,
                        sourceLabel = "大都会通知校准(${parsed.remainingRides}次)"
                    )
                    if (hasHalf) {
                        repo.onGateEntryHalfRide("大都会通知(.5次乘车中)")
                    }
                    refreshWidgetsAndAlarms(repo)
                    return@launch
                }
            }

            val now = System.currentTimeMillis()
            val inTransit = trk.activePass?.isHalfRideInTransit == true

            // 2. 纯进站通知 -> 排除单人票特征后，记为 0.5 次乘车中，不提前扣满
            if (parsed.isEntryOnly && !parsed.isSingleTicketPageOrNotice && trk.hasActivePass && (parsed.isPassSignal || isMetroPkg)) {
                if (now - lastEntryMs > 5 * 60 * 1000L) {
                    lastEntryMs = now
                    repo.onGateEntryHalfRide(parsed.entryStation?.let { "${it}站进站" } ?: "大都会进站通知")
                    refreshWidgetsAndAlarms(repo)
                }
                return@launch
            }

            // 3. 出站/核销通知 -> 计次票出站同样可能提示「本次乘车费用预计将会在30分钟内扣除」，绝不误判为普通码；
            //    只要当前在途或满足计次票出站条件且无真实实付扣款，立即扣完本趟次票（-0.5 -> 整次完成）
            if (trk.hasActivePass && parsed.isExitOrComplete && !parsed.isSingleTicketPageOrNotice &&
                parsed.actualPaidYuan == null && (inTransit || parsed.isPassSignal || isMetroPkg)
            ) {
                if (now - lastDeductMs > 6 * 60 * 1000L) {
                    lastDeductMs = now
                    repo.consumeOnePassRide(parsed.exitStation?.let { "${it}站出站自动扣次" } ?: "大都会出站通知自动扣次")
                    refreshWidgetsAndAlarms(repo)
                }
            } else if (parsed.actualPaidYuan != null && (isMetroPkg || mentionsMetro)) {
                // 4. 普通码实付扣款自动记账
                repo.recordRealNormalFarePaid(parsed.actualPaidYuan, "大都会普通码扣款 ¥${parsed.actualPaidYuan}")
                refreshWidgetsAndAlarms(repo)
            }
        }
    }

    private suspend fun refreshWidgetsAndAlarms(repo: StoreRepository) {
        val (prof, trk) = repo.snapshot()
        CommuteReminderManager.scheduleOrCancel(applicationContext, prof, trk)
        com.seansun.shentiejingsuan.alarm.ShenTieLiveIslandManager.sync(applicationContext, prof, trk)
        ShenTieWidgetUpdater.updateAll(applicationContext)
    }
}
