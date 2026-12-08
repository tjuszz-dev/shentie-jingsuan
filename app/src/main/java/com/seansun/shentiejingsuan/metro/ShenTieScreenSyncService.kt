package com.seansun.shentiejingsuan.metro

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import com.seansun.shentiejingsuan.MainActivity
import com.seansun.shentiejingsuan.R
import com.seansun.shentiejingsuan.alarm.CommuteReminderManager
import com.seansun.shentiejingsuan.alarm.ShenTieLiveIslandManager
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.UniversalMetroPlanner
import com.seansun.shentiejingsuan.data.StoreRepository
import com.seansun.shentiejingsuan.widget.ShenTieWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 大都会 / 上海交通卡 / 随申行 无障碍实时读屏引擎 + 顶置同屏领航胶囊：
 * 1) 精准区分【单人票亮码页】（单人票 / 默认支付方式 / 无感换乘）与【计次票亮码页】（剩余:XX次 + 到期时间：YYYY-MM-DD），
 *    彻底免疫「11月26日开售轨道交通计次票」横幅与底部图标干扰；
 * 2) 打开亮码页时顶部贴合显示领航胶囊：对码亮翠绿，拿错码瞬间变红高亮 + 震动警告；
 * 3) 自动识别「成功进站-XX / 成功出站-XX」自动记录 0.5 在途与出站完结；
 * 4) 刚进站刷错码时立即强震动 + 顶部通知提示去站厅「服务中心人工窗口」取消进站（0 损失）；
 * 5) 非在途看计次票页时自动校准真实剩余次数与到期日。
 */
class ShenTieScreenSyncService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var hudOverlay: ShenTieRideHudOverlay? = null

    companion object {
        private var lastCheckMs = 0L
        private var lastWrongVibrateMs = 0L
        private var lastEntryMs = 0L
        private var lastExitMs = 0L

        @Volatile
        private var recentQrWasNormal: Boolean? = null

        @Volatile
        private var recentQrSeenMs: Long = 0L

        val GATE_ENTRY_REGEX = Regex("""(?:成功进站|进站成功)\s*[-—–:：]?\s*([^\s\d，。！!|]{1,12})?""")
        val GATE_EXIT_REGEX = Regex("""(?:成功出站|出站成功)\s*[-—–:：]?\s*([^\s\d，。！!|]{1,12})?""")
        val QR_PASS_REM_REGEX = Regex("""(?:剩余乘车次数|剩余可用次数|剩余次数|可用次数|剩余)\s*[:：]?\s*(\d{1,2}(?:\.5)?)\s*次""")
        val EXP_PATTERN = Regex("""(?:到期时间|有效期[至到]?|到期[日]*|截止[至到]?)\s*[:：]?\s*(202\d)[年./-](\d{1,2})[月./-](\d{1,2})""")

        /**
         * 纯函数：判断亮码页票种（供单元测试直接验证）
         * @return true = 单人票(普通码), false = 计次票码, null = 非亮码页
         */
        fun detectQrPageTicketType(joined: String): Boolean? {
            val isGateResult = joined.contains("成功进站") || joined.contains("进站成功") ||
                joined.contains("成功出站") || joined.contains("出站成功")
            if (isGateResult) return null

            val isNormalTicketPage = joined.contains("单人票") ||
                joined.contains("默认支付方式") ||
                joined.contains("无感换乘")
            if (isNormalTicketPage) return true

            val isPassTicketPage = QR_PASS_REM_REGEX.containsMatchIn(joined) ||
                joined.contains("到期时间")
            if (isPassTicketPage) return false

            return null
        }

        fun isEnabled(context: Context): Boolean {
            val expected = ComponentName(context, ShenTieScreenSyncService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabled)
            while (splitter.hasNext()) {
                if (ComponentName.unflattenFromString(splitter.next()) == expected) return true
            }
            return false
        }

        fun openAccessibilitySettings(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        hudOverlay = ShenTieRideHudOverlay(this)
    }

    override fun onInterrupt() {
        hudOverlay?.hideImmediate(resetDismiss = true)
    }

    override fun onDestroy() {
        hudOverlay?.hideImmediate(resetDismiss = true)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        val hud = hudOverlay ?: ShenTieRideHudOverlay(this).also { hudOverlay = it }

        if (pkg != null && pkg !in MetroQuickLauncher.METRO_PACKAGES) {
            if (pkg != "com.android.systemui" && pkg != "android" && !hud.hasVisibleTransitWindow()) {
                hud.hideImmediate(resetDismiss = true)
            }
            return
        }

        val nowMs = System.currentTimeMillis()
        val isWindowSwitch = event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!isWindowSwitch && nowMs - lastCheckMs < 250L) return
        lastCheckMs = nowMs

        val texts = collectAllMetroTexts()
        if (texts.isEmpty()) return
        val joined = texts.joinToString("  ")

        scope.launch {
            val repo = StoreRepository(applicationContext)
            val (prof, trk) = repo.snapshot()
            if (!prof.privacyAccepted) return@launch

            val qrType = detectQrPageTicketType(joined)
            val showingNormalQr = (qrType == true)
            val showingPassQr = (qrType == false)
            if (qrType != null) {
                recentQrWasNormal = qrType
                recentQrSeenMs = nowMs
            }

            val res = UniversalMetroPlanner.calculate(prof, trk, LocalDateTime.now())
            val next = res.trips.firstOrNull()

            // 1. 过闸成功进站识别
            val entryMatch = GATE_ENTRY_REGEX.find(joined)
            if (entryMatch != null && nowMs - lastEntryMs > 4 * 60_000L) {
                lastEntryMs = nowMs
                val stName = entryMatch.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                val usedNormal = if (nowMs - recentQrSeenMs <= 90_000L) recentQrWasNormal else null
                val shouldUsePass = next?.payChoice == PayChoice.PASS

                if (usedNormal == false && trk.hasActivePass) {
                    repo.onGateEntryHalfRide(stName?.let { "${it}站读屏进站" } ?: "读屏识别进站")
                    refreshAll(repo)
                    if (!shouldUsePass && next != null) {
                        triggerAlert(
                            "🚨 刚刷错计次票进站！找人工取消立省 ¥${next.fareYuan}",
                            "趁未上车去站厅「服务中心人工窗口」说刷错码取消本次进站，重刷普通码！"
                        )
                    }
                } else if (usedNormal == true && shouldUsePass && trk.hasActivePass && next != null) {
                    triggerAlert(
                        "🚨 刚误刷普通码进站！找人工取消立省",
                        "本趟应刷计次票！趁未上车去站厅「服务中心人工窗口」取消进站并重刷计次票码。"
                    )
                }
                return@launch
            }

            // 2. 过闸成功出站识别（绝不因「本次乘车费用预计将会在30分钟内扣除」误判！）
            val exitMatch = GATE_EXIT_REGEX.find(joined)
            if (exitMatch != null && nowMs - lastExitMs > 4 * 60_000L) {
                lastExitMs = nowMs
                val stName = exitMatch.groupValues.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                val usedNormal = if (nowMs - recentQrSeenMs <= 3 * 60_000L) recentQrWasNormal else null
                recentQrWasNormal = null
                recentQrSeenMs = 0L

                if (trk.hasActivePass && (trk.activePass?.isHalfRideInTransit == true || usedNormal == false)) {
                    repo.consumeOnePassRide(stName?.let { "${it}站读屏出站完结" } ?: "读屏识别出站扣次")
                    refreshAll(repo)
                }
                return@launch
            }

            // 3. 计次票页自动校准真实余次与到期日（仅在非在途时覆盖）
            val canCalib = showingPassQr && !joined.contains("立即购买") && trk.hasActivePass && trk.activePass != null
            if (canCalib) {
                val p = trk.activePass!!
                val remVal = QR_PASS_REM_REGEX.find(joined)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                if (remVal != null && remVal in 0.0..90.0 && !p.isHalfRideInTransit) {
                    val whole = kotlin.math.floor(remVal).toInt()
                    val expMatch = EXP_PATTERN.find(joined)
                    val expDate = if (expMatch != null) {
                        runCatching {
                            LocalDate.of(
                                expMatch.groupValues[1].toInt(),
                                expMatch.groupValues[2].toInt(),
                                expMatch.groupValues[3].toInt()
                            )
                        }.getOrDefault(LocalDate.parse(p.expiryDate))
                    } else {
                        LocalDate.parse(p.expiryDate)
                    }
                    if (whole != p.remainingRides || expDate.toString() != p.expiryDate) {
                        repo.calibrateActivePass(
                            tierRides = p.tierRides,
                            priceYuan = p.priceYuan,
                            remainingRides = whole,
                            activatedDate = expDate.minusDays(30),
                            expiryDate = expDate,
                            sourceLabel = "读屏自动校准(${whole}次)"
                        )
                        refreshAll(repo)
                    }
                }
            }

            // 4. 同屏顶置领航胶囊 + 拿错码震动警告
            if (!prof.rideHudOverlayEnabled || next == null) {
                hud.hideImmediate(resetDismiss = false)
                return@launch
            }
            val inTransit = trk.activePass?.isHalfRideInTransit == true
            val shouldPass = inTransit || next.payChoice == PayChoice.PASS
            val isMismatch = (shouldPass && showingNormalQr) || (!shouldPass && showingPassQr)
            val disp = trk.activePass?.displayRemaining ?: "—"

            val hudText = when {
                isMismatch && shouldPass -> "⚠️ 拿错码！请切【计次票码】(余$disp) · ${next.fromStation}→${next.toStation}"
                isMismatch && !shouldPass -> "⚠️ 拿错码！本趟¥${next.fareYuan}请切【单人票普通码】"
                inTransit -> "🚇 在途出站刷【计次票】· 余$disp · →${next.toStation}"
                shouldPass -> "🟢 对码正确【计次票·余$disp】· ${next.fromStation}→${next.toStation}"
                else -> "🔵 本趟刷【普通单人码 ¥${next.fareYuan}】· ${next.fromStation}→${next.toStation}"
            }

            hud.showOrUpdate(text = hudText, isMismatchAlert = isMismatch, isPassMode = shouldPass)

            if (isMismatch && prof.wrongCodeVibrateAlert && nowMs - lastWrongVibrateMs > 4_000L) {
                lastWrongVibrateMs = nowMs
                vibrateWarning()
            }
        }
    }

    private fun collectAllMetroTexts(): List<String> {
        val out = ArrayList<String>(48)
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 24) return
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1)
            }
        }
        runCatching {
            val root = rootInActiveWindow
            if (root != null && root.packageName?.toString() in MetroQuickLauncher.METRO_PACKAGES) {
                walk(root, 0)
            }
        }
        return out
    }

    private suspend fun refreshAll(repo: StoreRepository) {
        val (p, t) = repo.snapshot()
        ShenTieWidgetUpdater.updateAll(applicationContext)
        ShenTieLiveIslandManager.sync(applicationContext, p, t)
        CommuteReminderManager.scheduleOrCancel(applicationContext, p, t)
    }

    private fun vibrateWarning() {
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 140, 80, 180), -1))
        }
    }

    private fun triggerAlert(title: String, body: String) {
        CommuteReminderManager.ensureChannel(applicationContext)
        vibrateWarning()
        val pi = PendingIntent.getActivity(
            applicationContext,
            9901,
            Intent(applicationContext, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(applicationContext, CommuteReminderManager.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(9902, n) }
    }
}
