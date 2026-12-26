package com.seansun.shentiejingsuan.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

object ChinaHolidayCalendar {
    data class HolidayBlock(val name: String, val start: LocalDate, val end: LocalDate)

    val blocks2027 = listOf(
        // 2026 官方法定节假日（国办发明电〔2025〕7号）
        HolidayBlock("元旦", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-03")),
        HolidayBlock("春节", LocalDate.parse("2026-02-15"), LocalDate.parse("2026-02-23")),
        HolidayBlock("清明", LocalDate.parse("2026-04-04"), LocalDate.parse("2026-04-06")),
        HolidayBlock("劳动节", LocalDate.parse("2026-05-01"), LocalDate.parse("2026-05-05")),
        HolidayBlock("端午", LocalDate.parse("2026-06-19"), LocalDate.parse("2026-06-21")),
        HolidayBlock("中秋", LocalDate.parse("2026-09-25"), LocalDate.parse("2026-09-27")),
        HolidayBlock("国庆", LocalDate.parse("2026-10-01"), LocalDate.parse("2026-10-07")),
        // 2027 官方法定节假日（国办发明电〔2026〕10号）
        HolidayBlock("元旦", LocalDate.parse("2027-01-01"), LocalDate.parse("2027-01-03")),
        HolidayBlock("春节", LocalDate.parse("2027-02-05"), LocalDate.parse("2027-02-13")),
        HolidayBlock("清明", LocalDate.parse("2027-04-03"), LocalDate.parse("2027-04-05")),
        HolidayBlock("劳动节", LocalDate.parse("2027-05-01"), LocalDate.parse("2027-05-05")),
        HolidayBlock("端午", LocalDate.parse("2027-06-09"), LocalDate.parse("2027-06-09")),
        HolidayBlock("中秋", LocalDate.parse("2027-09-15"), LocalDate.parse("2027-09-15")),
        HolidayBlock("国庆", LocalDate.parse("2027-10-01"), LocalDate.parse("2027-10-07"))
    )

    val holidays2027: Set<String> by lazy {
        val s = LinkedHashSet<String>()
        for (b in blocks2027) {
            var d = b.start
            while (!d.isAfter(b.end)) { s.add(d.toString()); d = d.plusDays(1) }
        }
        s
    }

    val makeupWorkdays2027: Set<String> = setOf(
        // 2026 调休补班
        "2026-01-04", "2026-02-14", "2026-02-28", "2026-05-09", "2026-09-20", "2026-10-10",
        // 2027 调休补班
        "2027-01-31", "2027-02-14", "2027-05-08", "2027-09-26", "2027-10-09"
    )

    data class DayCheckResult(
        val isWorkday: Boolean,
        val note: String?,
        val leg: String? = null // null/BOTH | GO | BACK
    )

    fun isWorkday(
        date: LocalDate,
        profile: CommuteProfile,
        overrides: Map<String, DayWorkOverride>,
        plannedLeaves: List<PlannedLeave> = emptyList()
    ): DayCheckResult {
        val ds = date.toString()
        when (overrides[ds]) {
            DayWorkOverride.FORCE_WORKDAY -> return DayCheckResult(true, "临时加班")
            DayWorkOverride.FORCE_REST -> return DayCheckResult(false, "请假/休息")
            else -> {}
        }

        val hitLeave = plannedLeaves.firstOrNull {
            it.startDate.isNotBlank() && it.endDate.isNotBlank() && ds >= it.startDate && ds <= it.endDate
        }
        if (hitLeave != null) {
            return DayCheckResult(false, hitLeave.note.ifBlank { "计划休假" })
        }

        val sb = profile.studentBreaks
        if (sb.enabled) {
            if (sb.winterEnabled && sb.winterStart.isNotBlank() && sb.winterEnd.isNotBlank() &&
                ds >= sb.winterStart && ds <= sb.winterEnd
            ) {
                return DayCheckResult(false, "寒假")
            }
            if (sb.summerEnabled && sb.summerStart.isNotBlank() && sb.summerEnd.isNotBlank() &&
                ds >= sb.summerStart && ds <= sb.summerEnd
            ) {
                return DayCheckResult(false, "暑假")
            }
        }

        val wd = date.dayOfWeek.value // 1=Mon .. 7=Sun
        return when (profile.workScheduleMode) {
            WorkScheduleMode.LEGAL_WITH_MAKEUP -> {
                if (holidays2027.contains(ds)) DayCheckResult(false, "法定节假日")
                else if (makeupWorkdays2027.contains(ds)) DayCheckResult(true, "调休补班")
                else if (wd >= 6) DayCheckResult(false, null)
                else DayCheckResult(true, null)
            }
            WorkScheduleMode.LEGAL_NO_MAKEUP -> {
                if (holidays2027.contains(ds)) DayCheckResult(false, "法定节假日")
                else if (wd >= 6) {
                    DayCheckResult(false, if (makeupWorkdays2027.contains(ds)) "免调休休息" else null)
                } else DayCheckResult(true, null)
            }
            WorkScheduleMode.ALTERNATING_WEEKS -> {
                if (holidays2027.contains(ds)) DayCheckResult(false, "法定节假日")
                else if (makeupWorkdays2027.contains(ds)) DayCheckResult(true, "调休补班")
                else if (wd <= 5) DayCheckResult(true, null)
                else if (wd == 6) {
                    val weekIdx = Math.floorDiv(ChronoUnit.DAYS.between(LocalDate.parse("2026-11-30"), date), 7L)
                    val satWork = if (profile.biweeklyOddSatWork) (weekIdx % 2L == 0L) else (weekIdx % 2L != 0L)
                    DayCheckResult(satWork, if (satWork) "小周班" else "大周休")
                } else DayCheckResult(false, null)
            }
            WorkScheduleMode.SINGLE_SUNDAY_OFF -> {
                if (holidays2027.contains(ds)) DayCheckResult(false, "法定节假日")
                else DayCheckResult(wd != 7, null)
            }
            WorkScheduleMode.WEEKLY_ONCE -> {
                if (profile.followLegalHolidays && holidays2027.contains(ds)) {
                    DayCheckResult(false, "法定节假日")
                } else {
                    val go = profile.weeklyOnceGoWd
                    val back = profile.weeklyOnceBackWd
                    when {
                        go == back && wd == go -> DayCheckResult(true, "周往返", "BOTH")
                        wd == go -> DayCheckResult(true, "周去程", "GO")
                        wd == back -> DayCheckResult(true, "周返程", "BACK")
                        else -> DayCheckResult(false, null)
                    }
                }
            }
            WorkScheduleMode.CUSTOM -> {
                if (profile.followLegalHolidays && holidays2027.contains(ds)) {
                    DayCheckResult(false, "法定节假日")
                } else if (profile.customSubMode == CustomScheduleSubMode.SHIFT) {
                    val wDays = profile.shiftWorkDays.coerceAtLeast(1)
                    val rDays = profile.shiftRestDays.coerceAtLeast(1)
                    val cycle = wDays + rDays
                    val anchor = runCatching { LocalDate.parse(profile.planStartDate) }.getOrDefault(LocalDate.parse("2026-12-01"))
                    val offset = Math.floorMod(ChronoUnit.DAYS.between(anchor, date).toInt(), cycle)
                    val isW = offset < wDays
                    DayCheckResult(isW, if (isW) "轮班" else "轮休")
                } else if (profile.followLegalMakeup && makeupWorkdays2027.contains(ds)) {
                    DayCheckResult(true, "调休补班")
                } else {
                    DayCheckResult(profile.customWorkdays.contains(wd), null)
                }
            }
        }
    }

    fun isWorkday(
        date: LocalDate,
        mode: WorkScheduleMode,
        overrides: Map<String, DayWorkOverride>
    ): Pair<Boolean, String?> {
        val r = isWorkday(date, CommuteProfile(workScheduleMode = mode), overrides)
        return r.isWorkday to r.note
    }
}

object UniversalMetroPlanner {

    data class ExtraTripPreviewResult(
        val fromStation: String,
        val toStation: String,
        val fareYuan: Int,
        val routeSummary: String,
        val recommendPass: Boolean,
        val passTotalDeltaYuan: Double,
        val qrTotalDeltaYuan: Double,
        val savingYuan: Double,
        val advice: String
    )

    /**
     * 独立「临时加乘测算」：不替换原通勤计划，单独对比今天多坐一趟 A→B 用计次票 vs 用普通码的未来一年总花费差额。
     */
    fun previewExtraTrip(
        profile: CommuteProfile,
        tracker: UserTrackerState,
        now: LocalDateTime,
        fromStation: String,
        toStation: String
    ): ExtraTripPreviewResult {
        val est = ShanghaiMetroNetwork.estimateFare(fromStation, toStation)
        val fare = est.fareYuan
        val base = calculate(profile, tracker, now)
        val qrEff = (fare.toDouble() - profile.qrPromoDiscountYuan.coerceAtLeast(0.0)).coerceAtLeast(0.0)
        val ap = if (tracker.hasActivePass) tracker.activePass else null

        if (ap == null || ap.wholeRidesForPlanning <= 0 || now.toLocalDate().isAfter(LocalDate.parse(ap.expiryDate))) {
            return ExtraTripPreviewResult(
                fromStation = fromStation,
                toStation = toStation,
                fareYuan = fare,
                routeSummary = est.routeSummary,
                recommendPass = false,
                passTotalDeltaYuan = qrEff,
                qrTotalDeltaYuan = qrEff,
                savingYuan = 0.0,
                advice = "当前无可用计次票，本趟临时加乘请直接刷普通单人码（¥$fare）。"
            )
        }

        val afterPassTracker = tracker.copy(
            activePass = ap.withHalfRides((ap.effectiveHalfRides - 2).coerceAtLeast(0))
        )
        val afterPassPlan = calculate(profile, afterPassTracker, now)
        val rawDpDelta = (afterPassPlan.futureComboCostYuan - base.futureComboCostYuan).coerceAtLeast(0.0)
        val hasSurplusOnCurrentPass = (base.activeDiagnostics?.surplusWastedRides ?: 0) > 0
        val effectivePassMarginal = if (hasSurplusOnCurrentPass) {
            rawDpDelta
        } else {
            maxOf(rawDpDelta, ap.priceYuan.toDouble() / ap.tierRides.coerceAtLeast(1))
        }
        val passDelta = Math.round(effectivePassMarginal * 10.0) / 10.0
        val qrDelta = Math.round(qrEff * 10.0) / 10.0
        val recPass = passDelta < qrDelta - 0.05
        val saving = Math.round(kotlin.math.abs(qrDelta - passDelta) * 10.0) / 10.0
        val advice = if (recPass) {
            "🟢 推荐刷【计次票码】！消耗 1 次后对后续影响仅 ¥$passDelta，比刷普通码（¥$qrDelta）省 ¥$saving。"
        } else {
            "🔵 推荐切【普通单人码 ¥$fare】！若扣计次票将导致后续补票多花 ¥$passDelta，切普通码反而省 ¥$saving。"
        }
        return ExtraTripPreviewResult(
            fromStation = fromStation,
            toStation = toStation,
            fareYuan = fare,
            routeSummary = est.routeSummary,
            recommendPass = recPass,
            passTotalDeltaYuan = passDelta,
            qrTotalDeltaYuan = qrDelta,
            savingYuan = saving,
            advice = advice
        )
    }

    /**
     * 实时前向精算入口：始终从当前时刻 `now` 开始，向未来滚动精算整整 365 天（跳过今日已过时段的行程，过去不可变更）。
     */
    fun calculate(
        profile: CommuteProfile,
        tracker: UserTrackerState,
        now: LocalDateTime,
        tiers: List<PassTier> = SHANGHAI_PASS_TIERS
    ): PlanComparisonResult {
        val startDay = now.toLocalDate()
        val planEnd = startDay.plusDays(365)
        return calculateInternal(
            profile = profile,
            tracker = tracker,
            startDay = startDay,
            planEnd = planEnd,
            cutoffTimeOnStartDay = now.toLocalTime(),
            tiers = tiers
        )
    }

    /**
     * 按指定日期起算（兼容单测显式设定区间；若未超出配置终点则按配置终点，否则自动滚动 365 天）。
     */
    fun calculate(
        profile: CommuteProfile,
        tracker: UserTrackerState,
        fromDate: LocalDate = LocalDate.now(),
        tiers: List<PassTier> = SHANGHAI_PASS_TIERS
    ): PlanComparisonResult {
        val configuredEnd = runCatching { LocalDate.parse(profile.planEndDate) }.getOrNull()
        val planEnd = if (configuredEnd != null && !fromDate.isAfter(configuredEnd)) {
            configuredEnd
        } else {
            fromDate.plusDays(365)
        }
        return calculateInternal(
            profile = profile,
            tracker = tracker,
            startDay = fromDate,
            planEnd = planEnd,
            cutoffTimeOnStartDay = null,
            tiers = tiers
        )
    }

    private fun calculateInternal(
        profile: CommuteProfile,
        tracker: UserTrackerState,
        startDay: LocalDate,
        planEnd: LocalDate,
        cutoffTimeOnStartDay: LocalTime?,
        tiers: List<PassTier>
    ): PlanComparisonResult {
        if (startDay.isAfter(planEnd)) {
            return emptyResult(startDay, planEnd, tracker)
        }

        val amTime = runCatching { LocalTime.parse(profile.commuteAmTime) }.getOrDefault(LocalTime.of(8, 0))
        val pmTime = runCatching { LocalTime.parse(profile.commutePmTime) }.getOrDefault(LocalTime.of(18, 0))
        val wkGoTime = runCatching { LocalTime.parse(profile.weekendGoTime) }.getOrDefault(LocalTime.of(10, 0))
        val wkBackTime = runCatching { LocalTime.parse(profile.weekendBackTime) }.getOrDefault(LocalTime.of(11, 0))

        val side = profile.sideTrip
        val busLegs = profile.busTransferMode.legsPerDay
        val promo = profile.qrPromoDiscountYuan.coerceAtLeast(0.0)

        fun effCost(fare: Int, hasBus: Boolean): Double {
            val busDeduct = if (hasBus) 1.0 else 0.0
            return (fare.toDouble() - busDeduct - promo).coerceAtLeast(0.01)
        }

        val rawTrips = ArrayList<PlannedTrip>(750)
        data class RawDayInfo(
            val date: LocalDate,
            val isWorkday: Boolean,
            val note: String?,
            val hasStop: Boolean,
            val hasWeekendErrand: Boolean,
            val tripIndices: List<Int>
        )
        val rawDays = ArrayList<RawDayInfo>(410)

        var workdaySeq = 0
        var sundaySeq = 0
        var stock = side.currentStockUnits

        var d = startDay
        val homeLabel = profile.homeStation.ifBlank { "起点站" }
        val workLabel = profile.workStation.ifBlank { "终点站" }
        while (!d.isAfter(planEnd)) {
            val dayCheck = ChinaHolidayCalendar.isWorkday(d, profile, tracker.dayWorkOverrides, tracker.plannedLeaves)
            val work = dayCheck.isWorkday
            val note = dayCheck.note
            val leg = dayCheck.leg
            val indices = ArrayList<Int>(4)
            var doStop = false
            var doWeekend = false

            if (side.enabled && side.triggerMode == ErrandTriggerMode.STOCK_REPLENISH) {
                val isHoliday = ChinaHolidayCalendar.holidays2027.contains(d.toString())
                if (!work && note != "寒假" && note != "暑假" && side.weekendTripEnabled) {
                    if (d.dayOfWeek == DayOfWeek.SUNDAY && stock <= side.weekendLowStockThreshold) {
                        doWeekend = true
                    } else if (isHoliday && d.dayOfWeek != DayOfWeek.SUNDAY) {
                        var nextOpp = d.plusDays(1)
                        while (true) {
                            val prevW = ChinaHolidayCalendar.isWorkday(nextOpp.minusDays(1), profile, tracker.dayWorkOverrides).isWorkday
                            val nextHol = ChinaHolidayCalendar.holidays2027.contains(nextOpp.toString())
                            if (nextHol || nextOpp.dayOfWeek == DayOfWeek.SUNDAY || prevW) break
                            nextOpp = nextOpp.plusDays(1)
                        }
                        val spanDays = ChronoUnit.DAYS.between(d, nextOpp).toInt().coerceAtLeast(1)
                        if (stock < spanDays * side.dailyConsumeUnits) doWeekend = true
                    }
                }
                if (doWeekend) stock += side.buyUnitsPerTrip
                stock = (stock - side.dailyConsumeUnits).coerceAtLeast(0)
                if (work && leg != "GO" && side.workdayStopEnabled && stock < side.dailyConsumeUnits) {
                    doStop = true
                    stock += side.buyUnitsPerTrip
                }
            } else if (side.enabled) {
                if (work && leg != "GO" && side.workdayStopEnabled) {
                    workdaySeq++
                    doStop = when (side.triggerMode) {
                        ErrandTriggerMode.WEEKLY_FIXED_DAYS -> side.fixedWeekdays.contains(d.dayOfWeek.value)
                        ErrandTriggerMode.EVERY_N_WORKDAYS -> (workdaySeq % side.everyNWorkdays.coerceAtLeast(1)) == 0
                        ErrandTriggerMode.STOCK_REPLENISH -> false
                    }
                }
                if (!work && note != "寒假" && note != "暑假" && side.weekendTripEnabled && d.dayOfWeek == DayOfWeek.SUNDAY) {
                    sundaySeq++
                    doWeekend = !side.everyOtherSundayOnly || (sundaySeq % 2 == 1)
                }
            }

            if (work) {
                val amBus = busLegs >= 1
                val pmBus = busLegs >= 2
                if (leg != "BACK") {
                    val amIdx = rawTrips.size
                    rawTrips.add(
                        PlannedTrip(
                            index = amIdx, date = d, time = amTime, kind = TripKind.AM_COMMUTE,
                            fromStation = homeLabel, toStation = workLabel,
                            label = if (leg == "GO") "周去程" else "上班通勤", fareYuan = profile.fareCommute,
                            effectiveQrCost = effCost(profile.fareCommute, amBus),
                            hasBusTransferDiscount = amBus
                        )
                    )
                    indices.add(amIdx)
                }

                if (leg != "GO") {
                    if (doStop) {
                        val stopName = side.workdayStopName.ifBlank { "中途站" }
                        val s1 = rawTrips.size
                        rawTrips.add(
                            PlannedTrip(
                                index = s1, date = d, time = pmTime, kind = TripKind.WORK_TO_STOP,
                                fromStation = workLabel, toStation = stopName,
                                label = "下班→${side.workdayStopLabel}", fareYuan = side.fareWorkToStop,
                                effectiveQrCost = effCost(side.fareWorkToStop, false)
                            )
                        )
                        indices.add(s1)

                        val s2 = rawTrips.size
                        rawTrips.add(
                            PlannedTrip(
                                index = s2, date = d, time = pmTime.plusMinutes(40), kind = TripKind.STOP_TO_HOME,
                                fromStation = stopName, toStation = homeLabel,
                                label = "${side.workdayStopLabel}→回家", fareYuan = side.fareStopToHome,
                                effectiveQrCost = effCost(side.fareStopToHome, pmBus),
                                hasBusTransferDiscount = pmBus
                            )
                        )
                        indices.add(s2)
                    } else {
                        val pmIdx = rawTrips.size
                        rawTrips.add(
                            PlannedTrip(
                                index = pmIdx, date = d, time = pmTime, kind = TripKind.PM_COMMUTE,
                                fromStation = workLabel, toStation = homeLabel,
                                label = if (leg == "BACK") "周返程" else "下班通勤", fareYuan = profile.fareCommute,
                                effectiveQrCost = effCost(profile.fareCommute, pmBus),
                                hasBusTransferDiscount = pmBus
                            )
                        )
                        indices.add(pmIdx)
                    }
                }

                val extraDaily = if (leg != "GO" && leg != "BACK") (profile.dailyTrips - 2).coerceIn(0, 4) else 0
                for (ex in 0 until extraDaily) {
                    val exIdx = rawTrips.size
                    rawTrips.add(
                        PlannedTrip(
                            index = exIdx, date = d, time = LocalTime.of(13 + ex * 2, 30), kind = TripKind.PM_COMMUTE,
                            fromStation = workLabel, toStation = homeLabel,
                            label = "日间外勤${ex + 1}", fareYuan = profile.fareCommute,
                            effectiveQrCost = effCost(profile.fareCommute, false)
                        )
                    )
                    indices.add(exIdx)
                }
            }

            // 寒暑假外出游玩 / 辅导班坐地铁
            val sbOut = profile.studentBreaks
            if (!work && (note == "寒假" || note == "暑假") && sbOut.enabled && sbOut.breakOutingEnabled) {
                val outDays = when (sbOut.breakOutingPerWeek) {
                    1 -> setOf(6)
                    2 -> setOf(3, 6)
                    else -> setOf(2, 4, 6)
                }
                if (outDays.contains(d.dayOfWeek.value)) {
                    val bf = sbOut.breakOutingFareYuan.coerceAtLeast(3)
                    val gIdx = rawTrips.size
                    rawTrips.add(
                        PlannedTrip(
                            index = gIdx, date = d, time = LocalTime.of(10, 30), kind = TripKind.WEEKEND_GO,
                            fromStation = homeLabel, toStation = "假期外出",
                            label = "${note}外出去程", fareYuan = bf,
                            effectiveQrCost = effCost(bf, false)
                        )
                    )
                    indices.add(gIdx)
                    val bIdx = rawTrips.size
                    rawTrips.add(
                        PlannedTrip(
                            index = bIdx, date = d, time = LocalTime.of(17, 0), kind = TripKind.WEEKEND_BACK,
                            fromStation = "假期外出", toStation = homeLabel,
                            label = "${note}外出返程", fareYuan = bf,
                            effectiveQrCost = effCost(bf, false)
                        )
                    )
                    indices.add(bIdx)
                }
            }

            if (doWeekend) {
                val gIdx = rawTrips.size
                rawTrips.add(
                    PlannedTrip(
                        index = gIdx, date = d, time = wkGoTime, kind = TripKind.WEEKEND_GO,
                        fromStation = profile.homeStation, toStation = side.weekendDestName,
                        label = "${side.weekendDestLabel}去程", fareYuan = side.fareHomeToWeekendDest,
                        effectiveQrCost = effCost(side.fareHomeToWeekendDest, false)
                    )
                )
                indices.add(gIdx)

                val bIdx = rawTrips.size
                rawTrips.add(
                    PlannedTrip(
                        index = bIdx, date = d, time = wkBackTime, kind = TripKind.WEEKEND_BACK,
                        fromStation = side.weekendDestName, toStation = profile.homeStation,
                        label = "${side.weekendDestLabel}回程", fareYuan = side.fareHomeToWeekendDest,
                        effectiveQrCost = effCost(side.fareHomeToWeekendDest, false)
                    )
                )
                indices.add(bIdx)
            }

            if (cutoffTimeOnStartDay != null && d == startDay && indices.isNotEmpty()) {
                val keptIndices = ArrayList<Int>(indices.size)
                for (idx in indices) {
                    val tr = rawTrips[idx]
                    if (!tr.time.isBefore(cutoffTimeOnStartDay)) {
                        keptIndices.add(idx)
                    }
                }
                if (keptIndices.size != indices.size) {
                    val keptTrips = keptIndices.map { rawTrips[it] }
                    val firstDayIdx = indices.first()
                    while (rawTrips.size > firstDayIdx) rawTrips.removeAt(rawTrips.lastIndex)
                    indices.clear()
                    for (tr in keptTrips) {
                        val newIdx = rawTrips.size
                        rawTrips.add(tr.copy(index = newIdx))
                        indices.add(newIdx)
                    }
                }
            }

            rawDays.add(RawDayInfo(d, work, note, doStop, doWeekend, indices))
            d = d.plusDays(1)
        }

        // 本趟临时改站覆盖：仅覆盖下一趟行程的起终点与票价，由全局 DP 实时决定本趟刷计次票还是切普通码
        val tempOv = tracker.tempTripOverride
        if (tempOv != null && tempOv.date == startDay.toString() && rawTrips.isNotEmpty()) {
            val f0 = rawTrips[0]
            val cleanFare = tempOv.fareYuan.coerceAtLeast(3)
            rawTrips[0] = f0.copy(
                fromStation = tempOv.fromStation.ifBlank { f0.fromStation },
                toStation = tempOv.toStation.ifBlank { f0.toStation },
                label = "临时改站",
                fareYuan = cleanFare,
                effectiveQrCost = effCost(cleanFare, f0.hasBusTransferDiscount)
            )
        }

        // 方案 A：未来全程普通码（含满90元9折 + 公交联乘立减1元 + 乘车券，纯前向对比，不受历史沉没成本干扰）
        val pureNormalFuture = computeNormalWithDiscounts(rawTrips, promo)
        val pureNormalTotal = Math.round(pureNormalFuture * 100.0) / 100.0

        // 方案 B/C：全局 DP（基于真实机会成本 effectiveQrCost 优化！）
        val active = if (tracker.hasActivePass) tracker.activePass else null
        val (resolvedTrips, rawPasses) = solveOptimalPassPlan(rawTrips, active, tiers)

        // 第一性原理增强 4：跨长假 / 寒暑假零损耗卡点识别
        val (annotatedPasses, holidayInsights, zeroWasteDays) = annotateHolidayZeroWaste(rawPasses, profile.studentBreaks)

        val qrTrips = resolvedTrips.filter { it.payChoice == PayChoice.NORMAL_QR }
        val comboQrFuture = computeNormalWithDiscounts(qrTrips, promo)
        val newPassCashFuture = annotatedPasses.filter { !it.isCurrentOwned }.sumOf { it.priceYuan }

        val futureComboTotal = Math.round((newPassCashFuture + comboQrFuture) * 100.0) / 100.0
        val fullComboComparisonTotal = futureComboTotal

        val recommendPass = annotatedPasses.isNotEmpty() && fullComboComparisonTotal < pureNormalTotal - 0.5
        val bestTotal = if (recommendPass) fullComboComparisonTotal else pureNormalTotal
        val saved = Math.round((pureNormalTotal - bestTotal).coerceAtLeast(0.0) * 10.0) / 10.0

        // 第一性原理增强 2 & 3：回本进度 + 临期清仓反转 + 突发退票止损诊断
        val diagnostics = active?.let { buildActiveDiagnostics(it, profile, rawTrips, resolvedTrips, promo) }

        val skipCount = resolvedTrips.count { it.isIntentionalSkipPass }
        val finalDays = rawDays.map { rd ->
            DaySchedule(
                date = rd.date,
                isWorkday = rd.isWorkday,
                isHolidayOrMakeupNote = rd.note,
                hasStopErrand = rd.hasStop,
                hasWeekendErrand = rd.hasWeekendErrand,
                trips = rd.tripIndices.map { resolvedTrips[it] }
            )
        }

        val monthRows = buildMonthRows(finalDays, annotatedPasses, qrTrips, rawTrips, promo)
        val monthsCount = monthRows.size.coerceAtLeast(1)

        val (headline, sub) = if (!recommendPass) {
            val reason = when {
                busLegs > 0 -> "计入公交换乘减1元及满90九折后，直接刷普通卡/随申码更省钱！"
                promo > 0.0 -> "计入单趟乘车券优惠后，直接刷普通码比买计次票更划算！"
                else -> "您的单程票价较低，叠加以月满 90 元打 9 折后无需购买计次票。"
            }
            "直接刷普通码/交通卡最划算" to "$reason 全程预计 ${"%.0f".format(pureNormalTotal)} 元。"
        } else {
            val mainTier = annotatedPasses.groupingBy { it.tierRides }.eachCount().maxByOrNull { it.value }?.key ?: 45
            val mixNote = if (skipCount > 0) "，含 $skipCount 趟短途智能切普通码" else ""
            val holNote = if (zeroWasteDays > 0) "，精准避开 ${zeroWasteDays} 天长假空耗" else ""
            "推荐主力买 ${mainTier} 次票 · 净省 ${"%.0f".format(saved)} 元" to
                "最优组合约 ${"%.0f".format(bestTotal)} 元（普通码 ${"%.0f".format(pureNormalTotal)} 元）$mixNote$holNote。"
        }

        val shareReport = buildShareReport(profile, bestTotal, pureNormalTotal, saved, recommendPass, annotatedPasses, zeroWasteDays)

        return PlanComparisonResult(
            startDate = startDay,
            endDate = planEnd,
            totalDays = finalDays.size,
            workdayCount = finalDays.count { it.isWorkday },
            totalTrips = resolvedTrips.size,
            pureNormalTotalYuan = pureNormalTotal,
            optimalComboTotalYuan = bestTotal,
            futureComboCostYuan = if (recommendPass) futureComboTotal else pureNormalFuture,
            totalSavedYuan = saved,
            monthlyAvgSavedYuan = Math.round((saved / monthsCount) * 10.0) / 10.0,
            recommendPass = recommendPass,
            headlineAdvice = headline,
            subAdvice = sub,
            recommendedPasses = if (recommendPass) annotatedPasses else emptyList(),
            days = finalDays,
            trips = resolvedTrips,
            monthRows = monthRows,
            intentionalSkipCount = skipCount,
            totalHolidayZeroWasteDays = zeroWasteDays,
            holidayInsights = holidayInsights,
            activeDiagnostics = diagnostics,
            shareReportText = shareReport
        )
    }

    private fun computeNormalWithDiscounts(trips: List<PlannedTrip>, promoYuan: Double): Double {
        val metroAccMap = HashMap<YearMonth, Double>()
        var sum = 0.0
        for (t in trips) {
            val ym = YearMonth.from(t.date)
            val acc = metroAccMap[ym] ?: 0.0
            val metroCost = if (acc >= 90.0) t.fareYuan * 0.9 else t.fareYuan.toDouble()
            metroAccMap[ym] = acc + metroCost
            val busSave = if (t.hasBusTransferDiscount) 1.0 else 0.0
            val net = (metroCost - busSave - promoYuan).coerceAtLeast(0.0)
            sum += net
        }
        return Math.round(sum * 100.0) / 100.0
    }

    private data class WindowChoice(
        val nextIdx: Int,
        val tierRides: Int,
        val priceYuan: Int,
        val isOwned: Boolean,
        val actDate: LocalDate,
        val lastUsedDate: LocalDate,
        val expDate: LocalDate,
        val usedIndices: Set<Int>,
        val skippedInsideIndices: Set<Int>
    )

    private fun solveOptimalPassPlan(
        trips: List<PlannedTrip>,
        activePass: ActivePassRecord?,
        tiers: List<PassTier>
    ): Pair<List<PlannedTrip>, List<RecommendedPass>> {
        val n = trips.size
        if (n == 0) return emptyList<PlannedTrip>() to emptyList()

        // 放大 100 倍转为整数分，支持 0.5 元乘车券等小数机会成本精确 DP
        val dpCents = IntArray(n + 1)
        val bestStep = arrayOfNulls<WindowChoice>(n + 1)
        dpCents[n] = 0

        for (i in n - 1 downTo 0) {
            val t = trips[i]
            var minCost = (t.effectiveQrCost * 100).toInt() + dpCents[i + 1]
            var chosen: WindowChoice? = null

            if (t.effectiveQrCost >= 4.4) {
                val actDate = t.date
                val expDate = actDate.plusDays(30)
                for (tier in tiers) {
                    val cand = evalPassWindow(
                        trips = trips,
                        startIdx = i,
                        capacity = tier.rides,
                        marginalCostCents = tier.priceYuan * 100,
                        facePrice = tier.priceYuan,
                        tierRides = tier.rides,
                        isOwned = false,
                        actDate = actDate,
                        expDate = expDate,
                        requireFirstUsed = true,
                        dpCents = dpCents
                    )
                    if (cand != null && cand.first < minCost) {
                        minCost = cand.first
                        chosen = cand.second
                    }
                }
            }
            dpCents[i] = minCost
            bestStep[i] = chosen
        }

        val chosenWindows = ArrayList<WindowChoice>()
        var curIdx = 0
        var seqNum = activePass?.passNumber ?: 1

        if (activePass != null && activePass.remainingRides > 0) {
            if (activePass.isActivated) {
                val exp = LocalDate.parse(activePass.expiryDate)
                val act = LocalDate.parse(activePass.activatedDate)
                if (!trips[0].date.isAfter(exp)) {
                    val cand = evalPassWindow(
                        trips = trips,
                        startIdx = 0,
                        capacity = activePass.remainingRides,
                        marginalCostCents = 0,
                        facePrice = activePass.priceYuan,
                        tierRides = activePass.tierRides,
                        isOwned = true,
                        actDate = act,
                        expDate = exp,
                        requireFirstUsed = false,
                        dpCents = dpCents
                    )
                    if (cand != null) {
                        chosenWindows.add(cand.second)
                        curIdx = cand.second.nextIdx
                        seqNum = activePass.passNumber + 1
                    }
                } else {
                    seqNum = activePass.passNumber + 1
                }
            } else {
                val deadline = LocalDate.parse(activePass.purchasedDate).plusDays(7)
                    .let { if (it.isBefore(trips[0].date)) trips[0].date else it }
                var bestOwnedCost = Int.MAX_VALUE
                var bestOwnedChoice: WindowChoice? = null
                var prefixCost = 0
                for (i in 0 until n) {
                    if (trips[i].date.isAfter(deadline)) break
                    if (trips[i].effectiveQrCost >= 4.4) {
                        val cand = evalPassWindow(
                            trips = trips,
                            startIdx = i,
                            capacity = activePass.remainingRides,
                            marginalCostCents = 0,
                            facePrice = activePass.priceYuan,
                            tierRides = activePass.tierRides,
                            isOwned = true,
                            actDate = trips[i].date,
                            expDate = trips[i].date.plusDays(30),
                            requireFirstUsed = true,
                            dpCents = dpCents
                        )
                        if (cand != null && prefixCost + cand.first < bestOwnedCost) {
                            bestOwnedCost = prefixCost + cand.first
                            bestOwnedChoice = cand.second
                        }
                    }
                    prefixCost += (trips[i].effectiveQrCost * 100).toInt()
                }
                if (bestOwnedChoice != null) {
                    chosenWindows.add(bestOwnedChoice)
                    curIdx = bestOwnedChoice.nextIdx
                    seqNum = activePass.passNumber + 1
                }
            }
        }

        while (curIdx < n) {
            val w = bestStep[curIdx]
            if (w == null) curIdx++ else { chosenWindows.add(w); curIdx = w.nextIdx }
        }

        val outTrips = trips.toMutableList()
        val outPasses = ArrayList<RecommendedPass>(chosenWindows.size)
        var runningNum = activePass?.passNumber ?: 1

        for ((idx, w) in chosenWindows.withIndex()) {
            val num = if (idx == 0 && w.isOwned && activePass != null) activePass.passNumber
            else if (idx == 0) seqNum else runningNum
            runningNum = num + 1

            val coveredEffSum = w.usedIndices.sumOf { trips[it].effectiveQrCost }
            val passObj = RecommendedPass(
                passNumber = num,
                tierRides = w.tierRides,
                priceYuan = w.priceYuan,
                isCurrentOwned = w.isOwned,
                activateDate = w.actDate,
                lastUsedDate = w.lastUsedDate,
                expiryDate = w.expDate,
                usedRides = w.usedIndices.size,
                savedVsNormalYuan = (coveredEffSum - w.priceYuan).coerceAtLeast(0.0)
            )
            outPasses.add(passObj)

            val sortedUsed = w.usedIndices.sorted()
            val startCap = if (w.isOwned && activePass != null) activePass.remainingRides else w.tierRides
            for ((step, tIdx) in sortedUsed.withIndex()) {
                val remAfter = startCap - (step + 1)
                val triggers = (step == 0 && (!w.isOwned || activePass?.isActivated == false))
                outTrips[tIdx] = outTrips[tIdx].copy(
                    payChoice = PayChoice.PASS,
                    passNumber = num,
                    passRemainingAfter = remAfter,
                    triggersNewPass = if (triggers) passObj else null
                )
            }
            for (skIdx in w.skippedInsideIndices) {
                outTrips[skIdx] = outTrips[skIdx].copy(isIntentionalSkipPass = true)
            }
        }

        return outTrips to outPasses
    }

    private fun evalPassWindow(
        trips: List<PlannedTrip>,
        startIdx: Int,
        capacity: Int,
        marginalCostCents: Int,
        facePrice: Int,
        tierRides: Int,
        isOwned: Boolean,
        actDate: LocalDate,
        expDate: LocalDate,
        requireFirstUsed: Boolean,
        dpCents: IntArray
    ): Pair<Int, WindowChoice>? {
        val n = trips.size
        var endW = startIdx
        val windowIndices = ArrayList<Int>(68)
        while (endW < n && !trips[endW].date.isAfter(expDate)) {
            windowIndices.add(endW)
            endW++
        }
        if (windowIndices.isEmpty()) return null

        var bestCost = Int.MAX_VALUE
        var bestChoice: WindowChoice? = null

        val unitPrice = facePrice.toDouble() / tierRides
        // 高于次票均价的行程优先用次票；但若为已购剩余次票（边际成本为0）且临期过剩，则所有行程均可白坐清仓！
        val highIndices = windowIndices.filter { trips[it].effectiveQrCost >= unitPrice - 0.1 }

        if (windowIndices.size <= capacity) {
            // 窗口内全部行程（含 3~4 元短途）都用不完剩余次数 -> 180° 清仓反转：全部刷计次票白坐！
            val used = windowIndices.toHashSet()
            val total = marginalCostCents + dpCents[endW]
            bestCost = total
            bestChoice = WindowChoice(
                nextIdx = endW,
                tierRides = tierRides,
                priceYuan = facePrice,
                isOwned = isOwned,
                actDate = actDate,
                lastUsedDate = trips[windowIndices.last()].date,
                expDate = expDate,
                usedIndices = used,
                skippedInsideIndices = emptySet()
            )
        } else if (highIndices.size <= capacity) {
            val extras = windowIndices.filter { trips[it].effectiveQrCost < unitPrice - 0.1 }
                .sortedWith(compareByDescending<Int> { trips[it].effectiveQrCost }.thenBy { it })
                .take(capacity - highIndices.size)
            val used = (highIndices + extras).toHashSet()
            var qrCents = 0
            for (idx in startIdx until endW) {
                if (!used.contains(idx)) qrCents += (trips[idx].effectiveQrCost * 100).toInt()
            }
            val total = marginalCostCents + qrCents + dpCents[endW]
            bestCost = total
            val maxUsedIdx = used.maxOrNull() ?: startIdx
            bestChoice = WindowChoice(
                nextIdx = endW,
                tierRides = tierRides,
                priceYuan = facePrice,
                isOwned = isOwned,
                actDate = actDate,
                lastUsedDate = trips[maxUsedIdx].date,
                expDate = expDate,
                usedIndices = used,
                skippedInsideIndices = emptySet()
            )
        }

        if (highIndices.size >= capacity) {
            for (p in (capacity - 1) until highIndices.size) {
                val lastIdx = highIndices[p]
                val used = HashSet<Int>(capacity * 2)
                used.add(lastIdx)

                val pool: List<Int>
                val need: Int
                if (requireFirstUsed) {
                    if (highIndices[0] != startIdx) continue
                    used.add(startIdx)
                    pool = if (p > 1) highIndices.subList(1, p) else emptyList()
                    need = capacity - 2
                } else {
                    pool = if (p > 0) highIndices.subList(0, p) else emptyList()
                    need = capacity - 1
                }
                if (need < 0 || pool.size < need) continue

                val sortedPool = pool.sortedWith(compareByDescending<Int> { trips[it].effectiveQrCost }.thenBy { it })
                for (k in 0 until need) used.add(sortedPool[k])

                val skipped = HashSet<Int>()
                var qrCents = 0
                for (idx in startIdx..lastIdx) {
                    if (!used.contains(idx)) {
                        qrCents += (trips[idx].effectiveQrCost * 100).toInt()
                        if (trips[idx].effectiveQrCost >= unitPrice - 0.1) skipped.add(idx)
                    }
                }

                val total = marginalCostCents + qrCents + dpCents[lastIdx + 1]
                if (total < bestCost) {
                    bestCost = total
                    bestChoice = WindowChoice(
                        nextIdx = lastIdx + 1,
                        tierRides = tierRides,
                        priceYuan = facePrice,
                        isOwned = isOwned,
                        actDate = actDate,
                        lastUsedDate = trips[lastIdx].date,
                        expDate = expDate,
                        usedIndices = used,
                        skippedInsideIndices = skipped
                    )
                }
            }
        }

        return bestChoice?.let { bestCost to it }
    }

    private fun annotateHolidayZeroWaste(
        passes: List<RecommendedPass>,
        studentBreaks: StudentBreaksConfig = StudentBreaksConfig()
    ): Triple<List<RecommendedPass>, List<String>, Int> {
        if (passes.size < 2) return Triple(passes, emptyList(), 0)
        val out = passes.toMutableList()
        val insights = ArrayList<String>()
        var totalSavedDays = 0
        val allBlocks = ChinaHolidayCalendar.blocks2027.toMutableList()
        if (studentBreaks.enabled) {
            if (studentBreaks.winterEnabled) {
                runCatching {
                    allBlocks.add(ChinaHolidayCalendar.HolidayBlock("寒假", LocalDate.parse(studentBreaks.winterStart), LocalDate.parse(studentBreaks.winterEnd)))
                }
            }
            if (studentBreaks.summerEnabled) {
                runCatching {
                    allBlocks.add(ChinaHolidayCalendar.HolidayBlock("暑假", LocalDate.parse(studentBreaks.summerStart), LocalDate.parse(studentBreaks.summerEnd)))
                }
            }
        }

        for (i in 0 until out.size - 1) {
            val prevEnd = out[i].lastUsedDate
            val nextStart = out[i + 1].activateDate
            val gapDays = ChronoUnit.DAYS.between(prevEnd, nextStart).toInt() - 1
            if (gapDays >= 2) {
                val hitBlocks = allBlocks.filter { b ->
                    !b.end.isBefore(prevEnd.plusDays(1)) && !b.start.isAfter(nextStart.minusDays(1))
                }
                val label = if (hitBlocks.isNotEmpty()) {
                    val names = hitBlocks.map { it.name }.distinct().joinToString("/")
                    "避开${names}长假，省下 $gapDays 天有效期零空耗"
                } else {
                    "衔接空档省下 $gapDays 天无通勤期"
                }
                out[i] = out[i].copy(holidayZeroWasteNote = label)
                insights.add("第${out[i].passNumber}→${out[i + 1].passNumber}张（$prevEnd 用完 → $nextStart 续买）：$label")
                totalSavedDays += gapDays
            }
        }
        return Triple(out, insights, totalSavedDays)
    }

    private fun buildActiveDiagnostics(
        ap: ActivePassRecord,
        profile: CommuteProfile,
        rawTrips: List<PlannedTrip>,
        resolvedTrips: List<PlannedTrip>,
        promoYuan: Double
    ): ActivePassDiagnostics {
        val usedSoFar = (ap.tierRides - ap.remainingRides).coerceAtLeast(0)
        val singleFare = profile.fareCommute.coerceAtLeast(3)
        val breakEven = ceil(ap.priceYuan.toDouble() / singleFare).toInt()
        val consumedOrig = usedSoFar * singleFare
        val netEarned = consumedOrig - ap.priceYuan

        val exp = LocalDate.parse(ap.expiryDate)
        val tripsInWin = rawTrips.filter { !it.date.isAfter(exp) }
        val resolvedInWin = resolvedTrips.filter { !it.date.isAfter(exp) }
        val scheduledCount = tripsInWin.size
        val surplus = (ap.remainingRides - scheduledCount).coerceAtLeast(0)

        // 官方退票规则：可退金额 = max(0, 购票价 - 已乘车次按原标准票价累计)
        val refundable = (ap.priceYuan - consumedOrig).coerceAtLeast(0)
        val qrIfRefundAll = computeNormalWithDiscounts(tripsInWin, promoYuan)
        val qrIfKeepPass = computeNormalWithDiscounts(resolvedInWin.filter { it.payChoice == PayChoice.NORMAL_QR }, promoYuan)
        val netGainFromRefund = Math.round((refundable - (qrIfRefundAll - qrIfKeepPass)) * 10.0) / 10.0
        val recommendRefund = ap.isActivated && refundable > 0 && netGainFromRefund >= 5.0

        val advice = when {
            !ap.isActivated -> "当前次票尚未激活：购后7日内不手动激活将自动原路全额退款 ${ap.priceYuan} 元。"
            recommendRefund -> "💡 建议立即退票止损！现申请退票预计可退回 ¥$refundable，扣除到期前改刷普通码车费仍净挽回 ¥$netGainFromRefund（注意每年限退3次）。"
            refundable == 0 -> "已坐满 $usedSoFar 趟（原价累计 ¥$consumedOrig ≥ 票价 ¥${ap.priceYuan}），本张票已回本，退票可退金额为 0 元，请继续安心使用。"
            else -> "当前退票可退 ¥$refundable，但继续用到期比退票更划算（多省 ¥${"%.0f".format(-netGainFromRefund)}），无需退票。"
        }

        return ActivePassDiagnostics(
            usedSoFar = usedSoFar,
            breakEvenRides = breakEven,
            isBreakEvenReached = usedSoFar >= breakEven,
            currentNetEarnedYuan = netEarned,
            scheduledTripsBeforeExpiry = scheduledCount,
            surplusWastedRides = surplus,
            refundableYuanToday = refundable,
            netGainIfRefundToday = netGainFromRefund,
            recommendRefundStopLoss = recommendRefund,
            refundAdviceText = advice
        )
    }

    private fun buildShareReport(
        profile: CommuteProfile,
        bestTotal: Double,
        pureNormal: Double,
        saved: Double,
        recommendPass: Boolean,
        passes: List<RecommendedPass>,
        zeroWasteDays: Int
    ): String {
        val coffees = (saved / 15.0).toInt().coerceAtLeast(1)
        return buildString {
            appendLine("📊【我的上海地铁通勤省钱处方单 · 申铁精算】")
            appendLine("🚇 通勤路线：${profile.homeStation} ⇄ ${profile.workStation}（单程 ${profile.fareCommute} 元）")
            if (profile.busTransferMode != BusTransferMode.NONE) {
                appendLine("🚌 公交联乘：${profile.busTransferMode.title}")
            }
            if (recommendPass) {
                val tierSummary = passes.groupingBy { it.tierRides }.eachCount()
                    .entries.joinToString(" + ") { "${it.value}张${it.key}次票" }
                appendLine("✅ 最佳方案：$tierSummary")
                appendLine("💰 预计总花费：¥${"%.0f".format(bestTotal)}（纯刷普通码 ¥${"%.0f".format(pureNormal)}）")
                appendLine("🎉 净省金额：¥${"%.0f".format(saved)}（相当于白喝 $coffees 杯咖啡☕）")
                if (zeroWasteDays > 0) {
                    appendLine("✨ 滚动卡点：精准跳过春节/国庆等共 $zeroWasteDays 天长假零空耗！")
                }
            } else {
                appendLine("✅ 最佳方案：直接刷普通码/交通卡（享满90打9折${if (profile.busTransferMode != BusTransferMode.NONE) "+公交换乘立减" else ""}）")
                appendLine("💰 预计总花费：¥${"%.0f".format(pureNormal)}（比盲目买计次票更省钱！）")
            }
        }.trim()
    }

    private fun buildMonthRows(
        days: List<DaySchedule>,
        passes: List<RecommendedPass>,
        qrTrips: List<PlannedTrip>,
        allTrips: List<PlannedTrip>,
        promoYuan: Double
    ): List<MonthSummaryRow> {
        val passMap = passes.groupBy { YearMonth.from(it.activateDate) }
        fun monthlyQrMap(list: List<PlannedTrip>): Map<YearMonth, Double> {
            val acc = HashMap<YearMonth, Double>()
            val res = HashMap<YearMonth, Double>()
            for (t in list) {
                val ym = YearMonth.from(t.date)
                val cur = acc[ym] ?: 0.0
                val metroC = if (cur >= 90.0) t.fareYuan * 0.9 else t.fareYuan.toDouble()
                acc[ym] = cur + metroC
                val busSave = if (t.hasBusTransferDiscount) 1.0 else 0.0
                val net = (metroC - busSave - promoYuan).coerceAtLeast(0.0)
                res[ym] = (res[ym] ?: 0.0) + net
            }
            return res
        }
        val comboQrMap = monthlyQrMap(qrTrips)
        val pureQrMap = monthlyQrMap(allTrips)

        return days.groupBy { YearMonth.from(it.date) }.toSortedMap().map { (ym, mDays) ->
            val pCost = passMap[ym]?.sumOf { it.priceYuan } ?: 0
            val qCost = Math.round((comboQrMap[ym] ?: 0.0) * 100.0) / 100.0
            val pureCost = Math.round((pureQrMap[ym] ?: 0.0) * 100.0) / 100.0
            MonthSummaryRow(
                yearMonth = ym.toString(),
                workdayCount = mDays.count { it.isWorkday },
                tripCount = mDays.sumOf { it.trips.size },
                passCostYuan = pCost,
                normalQrCostYuan = qCost,
                comboTotalYuan = Math.round((pCost + qCost) * 100.0) / 100.0,
                pureNormalTotalYuan = pureCost
            )
        }
    }

    private fun emptyResult(start: LocalDate, end: LocalDate, tracker: UserTrackerState) = PlanComparisonResult(
        startDate = start, endDate = end, totalDays = 0, workdayCount = 0, totalTrips = 0,
        pureNormalTotalYuan = tracker.sunkPassCostYuan + tracker.sunkNormalCostYuan,
        optimalComboTotalYuan = tracker.sunkPassCostYuan + tracker.sunkNormalCostYuan,
        futureComboCostYuan = 0.0, totalSavedYuan = 0.0, monthlyAvgSavedYuan = 0.0,
        recommendPass = false, headlineAdvice = "计划区间已结束", subAdvice = "可在设置中延长测算结束日期。",
        recommendedPasses = emptyList(), days = emptyList(), trips = emptyList(), monthRows = emptyList(),
        intentionalSkipCount = 0, totalHolidayZeroWasteDays = 0, holidayInsights = emptyList(),
        activeDiagnostics = null, shareReportText = ""
    )
}
