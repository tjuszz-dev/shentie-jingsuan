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
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.seansun.shentiejingsuan.MainActivity
import com.seansun.shentiejingsuan.R
import com.seansun.shentiejingsuan.alarm.CommuteReminderManager
import com.seansun.shentiejingsuan.alarm.ShenTieLiveIslandManager
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.SHANGHAI_PASS_TIERS
import com.seansun.shentiejingsuan.core.UniversalMetroPlanner
import com.seansun.shentiejingsuan.data.StoreRepository
import com.seansun.shentiejingsuan.widget.ShenTieWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.roundToInt

data class ParsedPassSnapshot(
    val remainingHalfRides: Int? = null,
    val expiryDate: LocalDate? = null,
    val tierRides: Int? = null
)

/**
 * 大都会 / 上海交通卡 / 随申行 无障碍实时读屏引擎 + 顶置同屏领航胶囊（v1.6.1 三家全格式精准适配版）：
 * 1) 精准区分【轨道交通计次票页】与【单人票/普通乘车码页】，彻底免疫后台 ViewPager 泄漏「单人票」及顶部「35次190元」公告横幅干扰；
 * 2) 兼容大都会合并/拆分节点、上海交通卡日期区间、随申行「29/60次」斜杠格式，一键自动同步真实余次、档位与到期日；
 * 3) 打开亮码页时顶部贴合显示领航胶囊：对码亮翠绿，拿错码瞬间变红高亮 + 震动警告；
 * 4) 自动识别「成功进站-XX / 成功出站-XX」自动记录 0.5 在途与出站完结；刚进站刷错码立即强提醒去站厅「服务中心人工窗口」取消进站。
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

        val GATE_ENTRY_REGEX = Regex("""(?:成功进站|进站成功|已进站)\s*[-—–:：]?\s*([^\s\d，。！!|]{1,12})?""")
        val GATE_EXIT_REGEX = Regex("""(?:成功出站|出站成功|已出站)\s*[-—–:：]?\s*([^\s\d，。！!|]{1,12})?""")

        private val PROMO_PRICE_NOISE_REGEX = Regex("""(?:35|45|60|90)\s*次\s*\d{2,3}\s*元""")
        private val HISTORY_TS_REGEX = Regex("""(202\d-\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2})""")
        private val ALL_SH_STATIONS: Set<String> by lazy {
            com.seansun.shentiejingsuan.core.ShanghaiMetroNetwork.allStations.toSet()
        }

        /**
         * 判断当前页面是否为「我的行程」等历史记录列表页（绝不能误判为亮码页而触发拿错码告警！）
         */
        fun isTripHistoryPage(joined: String): Boolean {
            if (joined.contains("对准闸机扫描口")) return false
            val tsCount = HISTORY_TS_REGEX.findAll(joined).count()
            if (tsCount >= 2) return true
            if (tsCount >= 1 && (joined.contains("卡券包") || joined.contains("去乘车") || joined.contains("我的行程"))) return true
            return false
        }

        private fun matchKnownStation(raw: String): String? {
            val t = raw.trim()
            if (t in ALL_SH_STATIONS) return t
            val noSuffix = t.removeSuffix("站")
            if (noSuffix in ALL_SH_STATIONS) return noSuffix
            return null
        }

        /**
         * 自动读取大都会「我的行程」列表页文本，解析所有可见进出站历史记录（站点 + 时间 + 计次票/单人票）
         */
        fun extractHistoryGateRecords(texts: List<String>): List<com.seansun.shentiejingsuan.core.ImportedGateRecord> {
            val tsIndices = texts.indices.filter { HISTORY_TS_REGEX.containsMatchIn(texts[it]) }
            if (tsIndices.isEmpty()) return emptyList()

            val results = ArrayList<com.seansun.shentiejingsuan.core.ImportedGateRecord>()
            for (k in tsIndices.indices) {
                val idx = tsIndices[k]
                val ts = HISTORY_TS_REGEX.find(texts[idx])?.groupValues?.get(1) ?: continue
                val prevTsIdx = if (k > 0) tsIndices[k - 1] else -1
                val nextTsIdx = if (k + 1 < tsIndices.size) tsIndices[k + 1] else texts.size
                val low = maxOf(prevTsIdx + 1, idx - 4)
                val high = minOf(nextTsIdx - 1, idx + 3)

                var station: String? = null
                var isPass: Boolean? = null
                val order = (idx - 1 downTo low).toList() + (idx + 1..high).toList()
                for (j in order) {
                    val token = texts[j].trim()
                    if (station == null) station = matchKnownStation(token)
                    if (isPass == null) {
                        when {
                            token == "计次票" || token.contains("轨道交通计次票") -> isPass = true
                            token == "单人票" || token.contains("公共交通乘车码") -> isPass = false
                        }
                    }
                    if (station != null && isPass != null) break
                }
                if (station != null && isPass == null) {
                    val hasCardNo = order.any { texts[it].trim().matches(Regex("""\d{16,22}""")) }
                    if (hasCardNo) isPass = true
                }
                if (station != null && isPass != null) {
                    results.add(
                        com.seansun.shentiejingsuan.core.ImportedGateRecord(
                            timestamp = ts,
                            station = station,
                            isPass = isPass
                        )
                    )
                }
            }
            return results.distinctBy { "${it.timestamp}|${it.station}" }
        }

        val QR_PASS_REM_REGEX = Regex("""(?:剩余乘车次数|剩余可用次数|剩余次数|可用次数|剩余|还剩|余次)\s*[:：]?\s*(\d{1,2}(?:\.5)?)\s*次""")
        private val QR_PASS_REM_OPTIONAL_UNIT_REGEX = Regex("""(?:剩余乘车次数|剩余可用次数|剩余次数|可用次数|余次)\s*[:：]?\s*(\d{1,2}(?:\.5)?)(?!\s*[天日年月元%])""")
        private val SLASH_TIER_REGEX = Regex("""(\d{1,2}(?:\.5)?)\s*/\s*(35|45|60|90)\s*次?""")

        private val REM_PATTERNS = listOf(
            QR_PASS_REM_REGEX,
            Regex("""(\d{1,2}(?:\.5)?)\s*次\s*(?:剩余|可用)"""),
            SLASH_TIER_REGEX,
            QR_PASS_REM_OPTIONAL_UNIT_REGEX,
            Regex("""(?:剩余|还剩)\s*[:：]\s*(\d{1,2}(?:\.5)?)(?!\s*[天日年月元%])""")
        )
        private val LABEL_ONLY_KEYWORDS = setOf("剩余次数", "可用次数", "剩余乘车次数", "剩余可用", "剩余", "还剩", "余次")
        private val PURE_NUMBER_REGEX = Regex("""^[:：]?\s*(\d{1,2}(?:\.5)?)\s*次?$""")
        private val EXP_RANGE_PATTERN = Regex("""(?:有效期|使用期限)\s*[:：]?\s*202\d[年./-]\d{1,2}[月./-]\d{1,2}日?\s*[至到~—–-]\s*(202\d)[年./-](\d{1,2})[月./-](\d{1,2})""")
        val EXP_PATTERN = Regex("""(?:到期时间|有效期[至到]?|到期[日]*|截止[至到]?)\s*[:：]?\s*(202\d)[年./-](\d{1,2})[月./-](\d{1,2})""")
        private val EXP_REVERSE_PATTERN = Regex("""(202\d)[年./-](\d{1,2})[月./-](\d{1,2})日?\s*(?:到期|截止|失效)""")
        private val PLAIN_DATE_REGEX = Regex("""(202\d)[年./-](\d{1,2})[月./-](\d{1,2})""")

        /**
         * 从乘车 App 界面文本列表中精准提取计次票余次、到期日与票面档位（同时兼容 Metro 大都会 / 上海交通卡 / 随申行）
         */
        fun extractPassSnapshot(texts: List<String>): ParsedPassSnapshot {
            val cleanedTexts = texts.map { PROMO_PRICE_NOISE_REGEX.replace(it, " ") }
            val joined = cleanedTexts.joinToString("  ")

            var detectedHalf: Int? = null
            var detectedTier: Int? = null

            SLASH_TIER_REGEX.find(joined)?.let { m ->
                val v = m.groupValues[1].toDoubleOrNull()
                val tier = m.groupValues[2].toIntOrNull()
                if (v != null && tier != null && v in 0.0..tier.toDouble()) {
                    detectedHalf = (v * 2.0).roundToInt()
                    detectedTier = tier
                }
            }

            if (detectedHalf == null) {
                for (pat in REM_PATTERNS) {
                    val m = pat.find(joined)
                    if (m != null) {
                        val v = m.groupValues[1].toDoubleOrNull()
                        if (v != null && v in 0.0..90.0) {
                            detectedHalf = (v * 2.0).roundToInt()
                            break
                        }
                    }
                }
            }

            if (detectedHalf == null) {
                for (i in 0 until cleanedTexts.size - 1) {
                    val curClean = cleanedTexts[i].replace("：", "").replace(":", "").trim()
                    if (curClean in LABEL_ONLY_KEYWORDS) {
                        val nextTrim = cleanedTexts[i + 1].trim()
                        if (nextTrim.contains("天") || nextTrim.contains("元") || nextTrim.contains("%")) continue
                        val m = PURE_NUMBER_REGEX.matchEntire(nextTrim)
                        val v = m?.groupValues?.get(1)?.toDoubleOrNull()
                        if (v != null && v in 0.0..90.0) {
                            detectedHalf = (v * 2.0).roundToInt()
                            break
                        }
                    }
                }
            }

            var detectedExp: LocalDate? = null
            val expMatch = EXP_RANGE_PATTERN.find(joined)
                ?: EXP_PATTERN.find(joined)
                ?: EXP_REVERSE_PATTERN.find(joined)
            if (expMatch != null) {
                val y = expMatch.groupValues[1].toIntOrNull()
                val mo = expMatch.groupValues[2].toIntOrNull()
                val da = expMatch.groupValues[3].toIntOrNull()
                if (y != null && mo != null && da != null) {
                    detectedExp = runCatching { LocalDate.of(y, mo, da) }.getOrNull()
                }
            }

            if (detectedExp == null) {
                for (i in 0 until cleanedTexts.size - 1) {
                    val label = cleanedTexts[i]
                    if (label.contains("到期时间") || label.contains("有效期") || label.contains("到期日")) {
                        val dm = PLAIN_DATE_REGEX.findAll(cleanedTexts[i + 1]).lastOrNull()
                        if (dm != null) {
                            val y = dm.groupValues[1].toIntOrNull()
                            val mo = dm.groupValues[2].toIntOrNull()
                            val da = dm.groupValues[3].toIntOrNull()
                            if (y != null && mo != null && da != null) {
                                detectedExp = runCatching { LocalDate.of(y, mo, da) }.getOrNull()
                                if (detectedExp != null) break
                            }
                        }
                    }
                }
            }

            return ParsedPassSnapshot(
                remainingHalfRides = detectedHalf,
                expiryDate = detectedExp,
                tierRides = detectedTier
            )
        }

        /**
         * 判断当前亮码页票种：
         * @return true = 普通单人码/公共交通乘车码, false = 轨道交通计次票码, null = 非亮码页
         */
        fun detectQrPageTicketType(joined: String): Boolean? {
            if (isTripHistoryPage(joined)) return null
            val isGateResult = joined.contains("成功进站") || joined.contains("进站成功") ||
                joined.contains("成功出站") || joined.contains("出站成功")
            if (isGateResult) return null

            val cleaned = PROMO_PRICE_NOISE_REGEX.replace(joined, " ")

            // 优先匹配计次票激活展码特征，彻底避免 ViewPager 后台缓存「单人票」文字干扰
            val isPassTicketPage = QR_PASS_REM_REGEX.containsMatchIn(cleaned) ||
                cleaned.contains("到期时间") ||
                (cleaned.contains("轨道交通计次票") && (cleaned.contains("有效期") || cleaned.contains("剩余")))
            if (isPassTicketPage) return false

            val isDaduhuiNormal = cleaned.contains("单人票") ||
                cleaned.contains("默认支付方式") ||
                cleaned.contains("无感换乘")
            if (isDaduhuiNormal) return true

            val isSptccOrMaasNormal = cleaned.contains("上海公共交通乘车码") ||
                cleaned.contains("上海轨道交通乘车码") ||
                cleaned.contains("上海城市出行码") ||
                cleaned.contains("随申码") ||
                cleaned.contains("标准乘车码") ||
                (cleaned.contains("车票管理") && cleaned.contains("更换车票") && !cleaned.contains("轨道交通计次票"))
            if (isSptccOrMaasNormal) return true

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
        val hud = hudOverlay

        // 1. 绝不在自家 App 或其他非乘车 App 触发无障碍主线程 Binder IPC，彻底避免主线程卡死！
        if (pkg == packageName) {
            if (hud?.isCurrentlyShowing() == true) hud.hideImmediate(resetDismiss = true)
            return
        }
        if (pkg != null && pkg !in MetroQuickLauncher.METRO_PACKAGES) {
            if (hud?.isCurrentlyShowing() == true && pkg != "com.android.systemui" && pkg != "android") {
                hud.hideImmediate(resetDismiss = true)
            }
            return
        }

        val activeHud = hud ?: ShenTieRideHudOverlay(this).also { hudOverlay = it }

        val nowMs = System.currentTimeMillis()
        val isWindowSwitch = event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!isWindowSwitch && nowMs - lastCheckMs < 180L) return
        lastCheckMs = nowMs

        val texts = collectAllMetroTexts()
        if (texts.isEmpty()) return
        val joined = texts.joinToString("  ")

        scope.launch {
            val hud = activeHud
            val repo = StoreRepository(applicationContext)
            val (prof, trk) = repo.snapshot()
            if (!prof.privacyAccepted) return@launch

            // 0. 「我的行程」历史页自动导入真实乘车记录，并避免误判亮码页触发拿错码告警
            if (isTripHistoryPage(joined)) {
                val recs = extractHistoryGateRecords(texts)
                if (recs.isNotEmpty()) {
                    val added = repo.mergeImportedGateRecords(recs, prof.fareCommute)
                    if (added > 0) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(applicationContext, "✅ 已自动导入 $added 趟真实乘车记录", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                hud.hideImmediate(resetDismiss = false)
                return@launch
            }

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

            // 3. 三家 App 全格式自动同步余次、档位与到期日（仅非在途时覆盖）
            var justSyncedMsg: String? = null
            val isGateScreen = joined.contains("成功进站") || joined.contains("成功出站")
            if (!isGateScreen && !showingNormalQr && !joined.contains("立即购买")) {
                val snap = extractPassSnapshot(texts)
                if (snap.remainingHalfRides != null) {
                    val whole = snap.remainingHalfRides / 2
                    val cur = trk.activePass
                    val inTransitNow = cur?.isHalfRideInTransit == true
                    if (!inTransitNow) {
                        val tierRides = snap.tierRides
                            ?: cur?.tierRides
                            ?: SHANGHAI_PASS_TIERS.firstOrNull { it.rides >= whole }?.rides
                            ?: 45
                        val tierPrice = SHANGHAI_PASS_TIERS.firstOrNull { it.rides == tierRides }?.priceYuan
                            ?: cur?.priceYuan
                            ?: 210
                        val expDate = snap.expiryDate
                            ?: cur?.expiryDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                            ?: LocalDate.now().plusDays(30)

                        val changed = cur == null ||
                            whole != cur.remainingRides ||
                            tierRides != cur.tierRides ||
                            expDate.toString() != cur.expiryDate
                        if (changed || MetroQuickLauncher.isInActiveSyncWindow(nowMs)) {
                            repo.calibrateActivePass(
                                tierRides = tierRides,
                                priceYuan = tierPrice,
                                remainingRides = whole,
                                activatedDate = expDate.minusDays(30),
                                expiryDate = expDate,
                                sourceLabel = "读屏自动同步(${whole}/${tierRides}次)"
                            )
                            refreshAll(repo)
                            MetroQuickLauncher.clearActiveSyncWindow()
                            justSyncedMsg = "✅ 已同步计次票：剩 ${whole}/${tierRides} 次 · $expDate 到期"
                            withContext(Dispatchers.Main) {
                                Toast.makeText(applicationContext, justSyncedMsg, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }

            // 若刚从申铁精算点「一键同步余次」跳来但乘车 App 停在单人票页，主动提示切换
            if (MetroQuickLauncher.isInActiveSyncWindow(nowMs) && showingNormalQr && justSyncedMsg == null && !MetroQuickLauncher.syncSessionHintShown) {
                MetroQuickLauncher.syncSessionHintShown = true
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        applicationContext,
                        "💡 点「更换车票」切到计次票二维码页，申铁精算将自动同步剩余次数与到期日",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }

            // 4. 同屏顶置领航胶囊 + 拿错码震动警告
            if (!prof.rideHudOverlayEnabled || (next == null && justSyncedMsg == null)) {
                hud.hideImmediate(resetDismiss = false)
                return@launch
            }
            if (justSyncedMsg != null) {
                hud.showOrUpdate(text = justSyncedMsg, isMismatchAlert = false, isPassMode = true)
                return@launch
            }

            val nt = next ?: return@launch
            val inTransit = trk.activePass?.isHalfRideInTransit == true
            val shouldPass = inTransit || nt.payChoice == PayChoice.PASS
            val isMismatch = (shouldPass && showingNormalQr) || (!shouldPass && showingPassQr)
            val disp = trk.activePass?.displayRemaining ?: "—"

            val hudText = when {
                isMismatch && shouldPass -> "⚠️ 拿错码！请切【计次票码】(余$disp) · ${nt.fromStation}→${nt.toStation}"
                isMismatch && !shouldPass -> "⚠️ 拿错码！本趟¥${nt.fareYuan}请切【单人票普通码】"
                inTransit -> "🚇 在途出站刷【计次票】· 余$disp · →${nt.toStation}"
                shouldPass -> "🟢 对码正确【计次票·余$disp】· ${nt.fromStation}→${nt.toStation}"
                else -> "🔵 本趟刷【普通单人码 ¥${nt.fareYuan}】· ${nt.fromStation}→${nt.toStation}"
            }

            hud.showOrUpdate(text = hudText, isMismatchAlert = isMismatch, isPassMode = shouldPass)

            if (isMismatch && prof.wrongCodeVibrateAlert && nowMs - lastWrongVibrateMs > 4_000L) {
                lastWrongVibrateMs = nowMs
                vibrateWarning()
            }
        }
    }

    private fun collectAllMetroTexts(): List<String> {
        val roots = ArrayList<AccessibilityNodeInfo>()
        runCatching {
            for (win in windows) {
                val r = win.root ?: continue
                if (r.packageName?.toString() in MetroQuickLauncher.METRO_PACKAGES) roots.add(r)
            }
        }
        val active = runCatching { rootInActiveWindow }.getOrNull()
        if (active != null && active.packageName?.toString() in MetroQuickLauncher.METRO_PACKAGES && roots.none { it == active }) {
            roots.add(active)
        }

        fun walk(node: AccessibilityNodeInfo?, out: MutableList<String>, visibleOnly: Boolean, depth: Int) {
            if (node == null || depth > 24) return
            if (visibleOnly && !node.isVisibleToUser) return
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i), out, visibleOnly, depth + 1)
            }
        }

        val visibleOut = ArrayList<String>(120)
        for (r in roots) walk(r, visibleOut, visibleOnly = true, depth = 0)
        if (visibleOut.size >= 3) return visibleOut

        val allOut = ArrayList<String>(120)
        for (r in roots) walk(r, allOut, visibleOnly = false, depth = 0)
        return allOut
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
