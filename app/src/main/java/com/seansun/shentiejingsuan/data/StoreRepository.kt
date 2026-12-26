package com.seansun.shentiejingsuan.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.seansun.shentiejingsuan.core.ActivePassRecord
import com.seansun.shentiejingsuan.core.AdjustmentLog
import com.seansun.shentiejingsuan.core.CommuteProfile
import com.seansun.shentiejingsuan.core.DayWorkOverride
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.PlanComparisonResult
import com.seansun.shentiejingsuan.core.UserTrackerState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val Context.store by preferencesDataStore(name = "shentie_jingsuan_store")

class StoreRepository(private val appContext: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val keyProfile = stringPreferencesKey("commute_profile_v1")
    private val keyTracker = stringPreferencesKey("tracker_state_v1")

    val profileFlow: Flow<CommuteProfile> = appContext.store.data.map { p ->
        p[keyProfile]?.let { runCatching { json.decodeFromString<CommuteProfile>(it) }.getOrNull() }
            ?: CommuteProfile()
    }

    val trackerFlow: Flow<UserTrackerState> = appContext.store.data.map { p ->
        p[keyTracker]?.let { runCatching { json.decodeFromString<UserTrackerState>(it) }.getOrNull() }
            ?: UserTrackerState()
    }

    suspend fun snapshot(): Pair<CommuteProfile, UserTrackerState> =
        profileFlow.first() to trackerFlow.first()

    suspend fun updateProfile(transform: (CommuteProfile) -> CommuteProfile) {
        appContext.store.edit { p ->
            val cur = p[keyProfile]?.let { runCatching { json.decodeFromString<CommuteProfile>(it) }.getOrNull() }
                ?: CommuteProfile()
            p[keyProfile] = json.encodeToString(transform(cur))
        }
    }

    suspend fun updateTracker(transform: (UserTrackerState) -> UserTrackerState) {
        appContext.store.edit { p ->
            val cur = p[keyTracker]?.let { runCatching { json.decodeFromString<UserTrackerState>(it) }.getOrNull() }
                ?: UserTrackerState()
            p[keyTracker] = json.encodeToString(transform(cur))
        }
    }

    suspend fun wipeAllData() {
        appContext.store.edit { it.clear() }
    }

    private fun stamp(): String =
        LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))

    private fun addLog(logs: List<AdjustmentLog>, title: String, note: String): List<AdjustmentLog> =
        (listOf(AdjustmentLog(stamp(), title, note)) + logs).take(50)

    /**
     * 错刷纠偏 1：本该刷普通码却刷成了计次票，或临时坐了计划外地铁 -> 计次票余次 -1，立即重算后续方案
     */
    suspend fun recordExtraPassSwipe(reason: String = "错刷计次票 / 临时乘车") {
        updateTracker { st ->
            val p = st.activePass ?: return@updateTracker st
            val updated = p.withHalfRides(p.effectiveHalfRides - 2, null)
            st.copy(
                activePass = updated,
                logs = addLog(st.logs, "$reason（余次 -1）", "当前第 ${p.passNumber} 张剩 ${updated.displayRemaining}/${p.tierRides} 次，已自动重算后续混刷与续票节点")
            )
        }
    }

    /**
     * 错刷纠偏 2：本该用计次票却误刷了普通乘车码 -> 记入普通码花费，保留次票余次覆盖后续行程
     */
    suspend fun recordAccidentalNormalSwipe(farePaid: Int) {
        updateTracker { st ->
            val p = st.activePass
            val remNote = if (p != null) "次票余次保留为 ${p.displayRemaining} 次，已自动用于抵扣后续行程" else "已记入普通码支出"
            st.copy(
                sunkNormalCostYuan = st.sunkNormalCostYuan + farePaid,
                logs = addLog(st.logs, "误刷普通码（支出 ${farePaid} 元）", remNote)
            )
        }
    }

    suspend fun recordRealNormalFarePaid(yuan: Double, reason: String) {
        updateTracker { st ->
            st.copy(
                sunkNormalCostYuan = st.sunkNormalCostYuan + yuan,
                lastMetroSyncSummary = "${stamp()} $reason",
                logs = addLog(st.logs, reason, "已自动计入普通码月度累计与满90九折")
            )
        }
    }

    suspend fun recordCapturedMetroNotification(rawText: String) {
        updateTracker { st ->
            val nextCap = (listOf(AdjustmentLog(stamp(), "捕获通知", rawText)) + st.capturedMetroNotifications).take(12)
            st.copy(capturedMetroNotifications = nextCap)
        }
    }

    /**
     * 收到进站通知（无出站字样）：先记为乘车中（扣 0.5 次），等出站通知再扣剩余 0.5 次，绝不提前扣满或重复扣！
     */
    suspend fun onGateEntryHalfRide(note: String = "进站乘车中") {
        updateTracker { st ->
            val p = st.activePass ?: return@updateTracker st
            if (p.isHalfRideInTransit) return@updateTracker st
            val updated = p.withHalfRides(p.effectiveHalfRides - 1, note)
            st.copy(
                activePass = updated,
                lastMetroSyncSummary = "${stamp()} 已识别进站（余 ${updated.displayRemaining} 次 · 乘车中）",
                logs = addLog(st.logs, "进站半程记录（-0.5次）", "当前乘车中，剩 ${updated.displayRemaining}/${p.tierRides} 次")
            )
        }
    }

    /**
     * 正常完成一趟计次票行程扣减（若已在乘车中 0.5 次状态，仅补扣剩余 0.5 次；否则直接扣满 1 次）
     */
    suspend fun consumeOnePassRide(routeLabel: String) {
        updateTracker { st ->
            val p = st.activePass ?: return@updateTracker st
            val deltaHalf = if (p.isHalfRideInTransit) 1 else 2
            val updated = p.withHalfRides(p.effectiveHalfRides - deltaHalf, null)
            st.copy(
                activePass = updated,
                lastMetroSyncSummary = "${stamp()} $routeLabel（余 ${updated.displayRemaining}/${p.tierRides} 次）",
                logs = addLog(st.logs, "乘车完结（$routeLabel）", "剩余 ${updated.displayRemaining}/${p.tierRides} 次")
            )
        }
    }

    /**
     * 直接校准当前计次票剩余次数与到期日（对齐大都会/云闪付 App 真实显示）
     */
    suspend fun calibrateActivePass(
        tierRides: Int,
        priceYuan: Int,
        remainingRides: Int,
        activatedDate: LocalDate,
        expiryDate: LocalDate,
        isActivated: Boolean = true,
        sourceLabel: String = "校准当前计次票状态"
    ) {
        updateTracker { st ->
            val num = st.activePass?.passNumber ?: 1
            val cleanRem = remainingRides.coerceIn(0, tierRides)
            val rec = ActivePassRecord(
                passNumber = num,
                tierRides = tierRides,
                priceYuan = priceYuan,
                isActivated = isActivated,
                activatedDate = activatedDate.toString(),
                expiryDate = expiryDate.toString(),
                remainingRides = cleanRem,
                remainingHalfRides = cleanRem * 2,
                purchasedDate = activatedDate.toString()
            )
            st.copy(
                hasActivePass = true,
                activePass = rec,
                lastMetroSyncSummary = "${stamp()} $sourceLabel（余 $cleanRem/${tierRides} 次）",
                logs = addLog(st.logs, sourceLabel, "${tierRides}次票 · 剩 $cleanRem 次 · ${expiryDate} 到期")
            )
        }
    }

    suspend fun buyAndActivateNewPass(tierRides: Int, priceYuan: Int, activateDate: LocalDate) {
        updateTracker { st ->
            val prevCost = if (st.hasActivePass && st.activePass != null) st.activePass.priceYuan else 0
            val nextNum = (st.activePass?.passNumber ?: 0) + 1
            val exp = activateDate.plusDays(30)
            val rec = ActivePassRecord(
                passNumber = nextNum,
                tierRides = tierRides,
                priceYuan = priceYuan,
                isActivated = true,
                activatedDate = activateDate.toString(),
                expiryDate = exp.toString(),
                remainingRides = tierRides,
                remainingHalfRides = tierRides * 2,
                purchasedDate = activateDate.toString()
            )
            st.copy(
                hasActivePass = true,
                activePass = rec,
                sunkPassCostYuan = st.sunkPassCostYuan + prevCost,
                logs = addLog(st.logs, "新购并激活第 $nextNum 张 $tierRides 次票", "花费 $priceYuan 元，有效期至 $exp")
            )
        }
    }

    suspend fun clearActivePass() {
        updateTracker { st ->
            st.copy(
                hasActivePass = false,
                activePass = null,
                logs = addLog(st.logs, "设为当前暂无计次票", "从零重新规划购票日期")
            )
        }
    }

    suspend fun setDayOverride(date: LocalDate, override: DayWorkOverride) {
        updateTracker { st ->
            val k = date.toString()
            val map = if (override == DayWorkOverride.DEFAULT) st.dayWorkOverrides - k else st.dayWorkOverrides + (k to override)
            val txt = when (override) {
                DayWorkOverride.DEFAULT -> "恢复默认作息"
                DayWorkOverride.FORCE_WORKDAY -> "标记为临时加班通勤"
                DayWorkOverride.FORCE_REST -> "标记为请假/居家不通勤"
            }
            st.copy(
                dayWorkOverrides = map,
                logs = addLog(st.logs, "$k $txt", "后续计次票周期已联动重算")
            )
        }
    }

    suspend fun setTempTripOverride(fromStation: String, toStation: String, fareYuan: Int) {
        updateTracker { st ->
            val today = LocalDate.now().toString()
            st.copy(
                tempTripOverride = com.seansun.shentiejingsuan.core.TempTripOverride(
                    date = today,
                    fromStation = fromStation,
                    toStation = toStation,
                    fareYuan = fareYuan.coerceAtLeast(3)
                ),
                logs = addLog(st.logs, "本趟临时改站：$fromStation→$toStation", "估算票价 ¥$fareYuan，已实时重算最优刷码方式")
            )
        }
    }

    suspend fun restoreTrackerSnapshot(prev: UserTrackerState) {
        updateTracker { prev }
    }

    suspend fun addPlannedLeave(startDate: String, endDate: String, note: String) {
        updateTracker { st ->
            val item = com.seansun.shentiejingsuan.core.PlannedLeave(startDate, endDate, note.trim())
            val next = (st.plannedLeaves + item).distinctBy { "${it.startDate}_${it.endDate}" }.sortedBy { it.startDate }
            st.copy(
                plannedLeaves = next,
                logs = addLog(st.logs, "新增休假区间 $startDate~$endDate", note.ifBlank { "已跳过该段通勤并重算购票日" })
            )
        }
    }

    suspend fun removePlannedLeave(leave: com.seansun.shentiejingsuan.core.PlannedLeave) {
        updateTracker { st ->
            st.copy(
                plannedLeaves = st.plannedLeaves.filterNot { it == leave },
                logs = addLog(st.logs, "删除休假区间 ${leave.startDate}~${leave.endDate}", "已恢复默认作息并重算")
            )
        }
    }

    suspend fun recordServiceDeskCancellation(station: String, note: String) {
        updateTracker { st ->
            val now = java.time.LocalDateTime.now()
            val entry = com.seansun.shentiejingsuan.core.ServiceDeskExit(
                date = now.toLocalDate().toString(),
                time = now.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")),
                station = station.ifBlank { "站厅服务中心" },
                note = note
            )
            st.copy(
                serviceDeskExits = (listOf(entry) + st.serviceDeskExits).take(40),
                logs = addLog(st.logs, "服务台撤销进站（0损失）", "${entry.station} · $note（不扣次不计费）")
            )
        }
    }

    suspend fun clearTempTripOverride() {
        updateTracker { st ->
            st.copy(
                tempTripOverride = null,
                logs = addLog(st.logs, "恢复常规通勤路线", "已清除本趟临时改站")
            )
        }
    }

    suspend fun mergeImportedGateRecords(
        newRecords: List<com.seansun.shentiejingsuan.core.ImportedGateRecord>,
        defaultFare: Int = 5
    ): Int {
        if (newRecords.isEmpty()) return 0
        var addedTrips = 0
        updateTracker { st ->
            val mergedRecords = (st.importedGateRecords + newRecords)
                .distinctBy { "${it.timestamp}|${it.station}" }
                .sortedByDescending { it.timestamp }
                .take(400)
            val newTrips = pairGateRecordsToTrips(mergedRecords, defaultFare)
            addedTrips = (newTrips.size - st.importedTrips.size).coerceAtLeast(0)
            if (addedTrips > 0 || mergedRecords.size != st.importedGateRecords.size) {
                st.copy(
                    importedGateRecords = mergedRecords,
                    importedTrips = newTrips,
                    lastMetroSyncSummary = if (addedTrips > 0) "${stamp()} 自动导入 $addedTrips 趟历史行程" else st.lastMetroSyncSummary,
                    logs = if (addedTrips > 0) addLog(st.logs, "导入大都会历史行程 +$addedTrips 趟", "累计已同步 ${newTrips.size} 趟真实乘车记录") else st.logs
                )
            } else st
        }
        return addedTrips
    }

    companion object {
        fun pairGateRecordsToTrips(
            records: List<com.seansun.shentiejingsuan.core.ImportedGateRecord>,
            defaultFare: Int = 5
        ): List<com.seansun.shentiejingsuan.core.ImportedMetroTrip> {
            val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            val sorted = records
                .distinctBy { "${it.timestamp}|${it.station}" }
                .sortedBy { it.timestamp }
            val trips = ArrayList<com.seansun.shentiejingsuan.core.ImportedMetroTrip>()
            var i = 0
            while (i < sorted.size) {
                if (i + 1 < sorted.size) {
                    val a = sorted[i]
                    val b = sorted[i + 1]
                    val t1 = runCatching { java.time.LocalDateTime.parse(a.timestamp, fmt) }.getOrNull()
                    val t2 = runCatching { java.time.LocalDateTime.parse(b.timestamp, fmt) }.getOrNull()
                    val diffMin = if (t1 != null && t2 != null) {
                        java.time.Duration.between(t1, t2).toMinutes()
                    } else -1L
                    if (a.isPass == b.isPass && diffMin in 1L..210L && a.station != b.station) {
                        val fare = runCatching {
                            com.seansun.shentiejingsuan.core.ShanghaiMetroNetwork.estimateFare(a.station, b.station).fareYuan
                        }.getOrDefault(defaultFare)
                        trips.add(
                            com.seansun.shentiejingsuan.core.ImportedMetroTrip(
                                date = a.timestamp.take(10),
                                entryTime = a.timestamp.takeLast(8),
                                exitTime = b.timestamp.takeLast(8),
                                fromStation = a.station,
                                toStation = b.station,
                                isPass = a.isPass,
                                fareYuan = fare
                            )
                        )
                        i += 2
                        continue
                    }
                }
                i += 1
            }
            return trips.sortedByDescending { "${it.date} ${it.exitTime}" }
        }
    }
}

object IcsShareHelper {
    private val fmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    fun exportScheduleIcs(
        context: Context,
        profile: CommuteProfile,
        result: PlanComparisonResult,
        importedTrips: List<com.seansun.shentiejingsuan.core.ImportedMetroTrip> = emptyList()
    ): Result<File> = runCatching {
        val lines = ArrayList<String>((result.trips.size + importedTrips.size) * 14 + 20)
        lines += listOf(
            "BEGIN:VCALENDAR",
            "VERSION:2.0",
            "PRODID:-//ShenTieJingSuan//CN",
            "CALSCALE:GREGORIAN",
            "METHOD:PUBLISH",
            "X-WR-CALNAME:申铁精算·通勤与历史行程",
            "X-WR-TIMEZONE:Asia/Shanghai"
        )
        // 1. 写入已同步的真实历史乘车记录
        val dtParseFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        for ((idx, h) in importedTrips.withIndex()) {
            val st = runCatching { LocalDateTime.parse("${h.date} ${h.entryTime}", dtParseFmt) }.getOrNull() ?: continue
            val en = runCatching { LocalDateTime.parse("${h.date} ${h.exitTime}", dtParseFmt) }.getOrDefault(st.plusMinutes(20))
            val tag = if (h.isPass) "计次票(原¥${h.fareYuan})" else "单人票 ¥${h.fareYuan}"
            val summary = "✅[实际行程] ${h.fromStation}→${h.toStation}｜$tag"
            val desc = "大都会实际进出站记录：${h.entryTime} ${h.fromStation}进站 → ${h.exitTime} ${h.toStation}出站（$tag）"
            lines += listOf(
                "BEGIN:VEVENT",
                "UID:stjs-hist-${h.date}-${h.entryTime.replace(":", "")}-$idx@shentiejingsuan",
                "DTSTAMP:20261128T120000Z",
                "DTSTART;TZID=Asia/Shanghai:${st.format(fmt)}",
                "DTEND;TZID=Asia/Shanghai:${en.format(fmt)}",
                "TRANSP:TRANSPARENT",
                "SUMMARY:${esc(summary)}",
                "DESCRIPTION:${esc(desc)}",
                "END:VEVENT"
            )
        }
        // 2. 写入未来一年规划行程与购票提醒
        for (t in result.trips) {
            val st = LocalDateTime.of(t.date, t.time)
            val en = st.plusMinutes(5)
            val badge = if (t.payChoice == PayChoice.PASS) profile.passChannel.passBadge else profile.passChannel.qrBadge
            val buyPrefix = t.triggersNewPass?.let { "【买并激活${it.tierRides}次票(${it.priceYuan}元)】" } ?: ""
            val skipPrefix = if (t.isIntentionalSkipPass) "【注意切普通码】" else ""
            val summary = "$buyPrefix$skipPrefix${t.fromStation}→${t.toStation}｜$badge"
            val desc = buildString {
                if (t.triggersNewPass != null) {
                    appendLine("进站前请确认上一张次票已用完或到期，购买并激活 ${t.triggersNewPass.tierRides} 次票（${t.triggersNewPass.priceYuan} 元），预计有效期至 ${t.triggersNewPass.expiryDate}。")
                }
                if (t.isIntentionalSkipPass) {
                    appendLine("本趟票价较低（${t.fareYuan}元），主动切回普通乘车码支付，将计次票留给高价通勤更省钱！")
                }
                appendLine("乘车方式：$badge（标准单程 ${t.fareYuan} 元）")
                append(profile.passChannel.switchTip)
            }
            lines += listOf(
                "BEGIN:VEVENT",
                "UID:stjs-${t.date}-${t.index}@shentiejingsuan",
                "DTSTAMP:20261128T120000Z",
                "DTSTART;TZID=Asia/Shanghai:${st.format(fmt)}",
                "DTEND;TZID=Asia/Shanghai:${en.format(fmt)}",
                "TRANSP:TRANSPARENT",
                "SUMMARY:${esc(summary)}",
                "DESCRIPTION:${esc(desc)}",
                "BEGIN:VALARM",
                "ACTION:DISPLAY",
                "DESCRIPTION:${esc(summary)}",
                "TRIGGER:PT0M",
                "END:VALARM",
                "END:VEVENT"
            )
        }
        lines += "END:VCALENDAR"

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "申铁精算_通勤方案.ics")
        file.writeText(lines.joinToString("\r\n") + "\r\n", Charsets.UTF_8)

        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/calendar"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "导出日历文件 (.ics)").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        file
    }

    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")
}
