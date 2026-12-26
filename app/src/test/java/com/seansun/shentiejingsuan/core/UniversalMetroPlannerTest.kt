package com.seansun.shentiejingsuan.core

import com.seansun.shentiejingsuan.metro.MetroNotificationParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class UniversalMetroPlannerTest {

    @Test
    fun metroNetworkDijkstra_accuratelyEstimatesShanghaiFares() {
        assertEquals(8, ShanghaiMetroNetwork.estimateFare("白银路", "陕西南路").fareYuan)
        assertEquals(4, ShanghaiMetroNetwork.estimateFare("陕西南路", "真如").fareYuan)
        assertEquals(7, ShanghaiMetroNetwork.estimateFare("真如", "白银路").fareYuan)
        assertEquals(5, ShanghaiMetroNetwork.estimateFare("白银路", "陈翔公路").fareYuan)
        assertEquals(3, ShanghaiMetroNetwork.estimateFare("人民广场", "陆家嘴").fareYuan)
    }

    @Test
    fun busTransferOpportunityCost_reversesFalsePassRecommendationFor5YuanCommute() {
        // 5 元单程地铁：若纯坐地铁，买 45 次票(4.67/次)能微省；但若早晚接驳公交（普通卡每次减1元=实付4元），买次票反而倒亏！
        val pureMetro = CommuteProfile(fareCommute = 5, busTransferMode = BusTransferMode.NONE)
        val resPure = UniversalMetroPlanner.calculate(pureMetro, UserTrackerState(), LocalDate.of(2026, 12, 1))
        assertTrue("纯5元地铁应推荐计次票", resPure.recommendPass)

        val withBus = CommuteProfile(fareCommute = 5, busTransferMode = BusTransferMode.ROUND_TRIP)
        val resBus = UniversalMetroPlanner.calculate(withBus, UserTrackerState(), LocalDate.of(2026, 12, 1))
        assertFalse("5元地铁+早晚公交换乘减1元后，不应再盲目推荐计次票", resBus.recommendPass)
    }

    @Test
    fun refundStopLossAndHolidayZeroWaste_workAccurately() {
        val profile = CommuteProfile(fareCommute = 8, workScheduleMode = WorkScheduleMode.LEGAL_NO_MAKEUP)
        // 模拟刚买 45 次票(210元)只坐了 5 趟(原价40元，可退170元)，随后连续请假到月底 -> 应强烈建议退票止损！
        val leaveMap = (6..31).associate { d ->
            "2026-12-%02d".format(d) to DayWorkOverride.FORCE_REST
        }
        val tracker = UserTrackerState(
            hasActivePass = true,
            activePass = ActivePassRecord(
                passNumber = 1, tierRides = 45, priceYuan = 210,
                isActivated = true, activatedDate = "2026-12-01", expiryDate = "2026-12-31",
                remainingRides = 40
            ),
            dayWorkOverrides = leaveMap
        )
        val res = UniversalMetroPlanner.calculate(profile, tracker, LocalDate.of(2026, 12, 5))
        val diag = res.activeDiagnostics!!
        assertEquals(170, diag.refundableYuanToday)
        assertTrue("突发长假应推荐退票止损", diag.recommendRefundStopLoss)
        assertTrue("跨春节/国庆应识别出长假零空耗天数", res.totalHolidayZeroWasteDays >= 7)
    }

    @Test
    fun studentBreaksWeeklyOnceShiftAndHighFreqSales_allWorkAccurately() {
        // 1. 住校大学生/高校老师每周往返 1 次（周日去、周五回）+ 寒暑假：绝不应误推次票
        val collegeResident = CommuteProfile(
            fareCommute = 8,
            workScheduleMode = WorkScheduleMode.WEEKLY_ONCE,
            weeklyOnceGoWd = 7,
            weeklyOnceBackWd = 5,
            studentBreaks = StudentBreaksConfig(enabled = true, preset = "COLLEGE")
        )
        val resResident = UniversalMetroPlanner.calculate(collegeResident, UserTrackerState(), LocalDate.of(2026, 12, 1))
        assertFalse("每周仅往返1次绝不能推荐买计次票", resResident.recommendPass)

        // 2. 走读中小学生启用寒暑假后，跨寒暑假零空耗天数应远大于普通上班族，且开启寒暑假外出游玩后总趟数增加
        val studentNoOut = CommuteProfile(
            fareCommute = 7,
            workScheduleMode = WorkScheduleMode.LEGAL_WITH_MAKEUP,
            studentBreaks = StudentBreaksConfig(enabled = true, preset = "K12", breakOutingEnabled = false)
        )
        val studentWithOut = studentNoOut.copy(
            studentBreaks = studentNoOut.studentBreaks.copy(breakOutingEnabled = true, breakOutingPerWeek = 2, breakOutingFareYuan = 5)
        )
        val resNoOut = UniversalMetroPlanner.calculate(studentNoOut, UserTrackerState(), LocalDate.of(2026, 12, 1))
        val resWithOut = UniversalMetroPlanner.calculate(studentWithOut, UserTrackerState(), LocalDate.of(2026, 12, 1))
        assertTrue("启用寒暑假应大幅增加零空耗衔接天数", resNoOut.totalHolidayZeroWasteDays >= 60)
        assertTrue("开启寒暑假外出游玩后应增加假期地铁趟数", resWithOut.totalTrips > resNoOut.totalTrips + 20)

        // 3. 医护/机场 做1休1 轮班制（无视法定节假日）
        val shiftWorker = CommuteProfile(
            fareCommute = 8,
            workScheduleMode = WorkScheduleMode.CUSTOM,
            customSubMode = CustomScheduleSubMode.SHIFT,
            shiftWorkDays = 1,
            shiftRestDays = 1,
            followLegalHolidays = false,
            planStartDate = "2026-12-01",
            planEndDate = "2026-12-30"
        )
        val resShift = UniversalMetroPlanner.calculate(shiftWorker, UserTrackerState(), LocalDate.of(2026, 12, 1))
        assertEquals("30天做1休1应正好15个上班日", 15, resShift.workdayCount)

        // 4. 高频跑外勤/销售（每日4趟，6元单程）：应推荐 90 次票
        val salesHighFreq = CommuteProfile(
            fareCommute = 6,
            workScheduleMode = WorkScheduleMode.LEGAL_NO_MAKEUP,
            dailyTrips = 4,
            planStartDate = "2026-12-01",
            planEndDate = "2026-12-31"
        )
        val resSales = UniversalMetroPlanner.calculate(salesHighFreq, UserTrackerState(), LocalDate.of(2026, 12, 1))
        assertTrue("高频外勤每日4趟应推荐计次票", resSales.recommendPass)
        assertEquals("高频外勤应推荐90次票", 90, resSales.recommendedPasses.first().tierRides)
    }

    @Test
    fun halfRideInTransitFormattingAndTransition_workCleanly() {
        val fresh = ActivePassRecord(tierRides = 45, remainingRides = 45, remainingHalfRides = 90)
        assertEquals("45", fresh.displayRemaining)
        assertFalse(fresh.isHalfRideInTransit)

        val entered = fresh.withHalfRides(fresh.effectiveHalfRides - 1, "进站")
        assertEquals("44.5", entered.displayRemaining)
        assertTrue(entered.isHalfRideInTransit)
        assertEquals(44, entered.wholeRidesForPlanning)

        val exited = entered.withHalfRides(entered.effectiveHalfRides - 1, null)
        assertEquals("44", exited.displayRemaining)
        assertFalse(exited.isHalfRideInTransit)
        assertEquals(44, exited.wholeRidesForPlanning)
    }

    @Test
    fun rolling365DayForwardPlanner_skipsPastTripsTodayAndReoptimizesFromNow() {
        val profile = CommuteProfile(
            homeStation = "莘庄",
            workStation = "人民广场",
            fareCommute = 5,
            commuteAmTime = "08:00",
            commutePmTime = "18:00"
        )
        // 晚间 19:30：今日早晚通勤均已过去，未来一年起止应为 2026-12-02 .. 2027-12-02，首趟从次日 08:00 起算
        val nowEvening = LocalDateTime.of(2026, 12, 2, 19, 30)
        val resEvening = UniversalMetroPlanner.calculate(profile, UserTrackerState(), nowEvening)
        assertEquals(LocalDate.of(2026, 12, 2), resEvening.startDate)
        assertEquals(LocalDate.of(2027, 12, 2), resEvening.endDate)
        assertEquals(LocalDate.of(2026, 12, 3), resEvening.trips.first().date)

        // 上午 10:00：仅早高峰已过，今日 18:00 返程仍在计划内
        val nowMorning = LocalDateTime.of(2026, 12, 2, 10, 0)
        val resMorning = UniversalMetroPlanner.calculate(profile, UserTrackerState(), nowMorning)
        assertEquals(LocalDate.of(2026, 12, 2), resMorning.trips.first().date)
        assertEquals(18, resMorning.trips.first().time.hour)
    }

    @Test
    fun metroNotificationParser_distinguishesPassExitFromSingleTicketAndPromoBanner() {
        // 1. 计次票出站同样提示「本次乘车费用预计将会在30分钟内扣除」：绝不能误判成普通码实付
        val exitPass = MetroNotificationParser.parse("出站成功-陕西南路 | 本次乘车费用预计将会在30分钟内扣除")
        assertTrue(exitPass.isExitOrComplete)
        assertEquals("陕西南路", exitPass.exitStation)
        assertNull("预计30分钟内扣除不应判成普通码实付", exitPass.actualPaidYuan)
        assertFalse(exitPass.isSingleTicketPageOrNotice)

        // 2. 单人票页带顶部横幅「11月26日开售轨道交通计次票」与底部「计次票」图标：必须识别为单人票，绝不误判为计次票
        val singleTicket = MetroNotificationParser.parse("单人票 | 11月26日开售轨道交通计次票 | 无感换乘 | 默认支付方式 | 计次票")
        assertTrue(singleTicket.isSingleTicketPageOrNotice)
        assertFalse("单人票页绝不能误判为计次票", singleTicket.isPassSignal)

        // 3. 计次票页独有「剩余:41次 + 到期时间：2026-12-31」：精准提取余次与到期日
        val passPage = MetroNotificationParser.parse("轨道交通计次票 | 剩余:41次 | 到期时间：2026-12-31")
        assertTrue(passPage.isPassSignal)
        assertFalse(passPage.isSingleTicketPageOrNotice)
        assertEquals(41.0, passPage.remainingRides!!, 0.001)
        assertEquals(LocalDate.of(2026, 12, 31), passPage.expiryDate)

        // 4. 真实普通码扣款通知：准确提取实付金额
        val realPaid = MetroNotificationParser.parse("Metro大都会 | 扣款成功 实付 ¥5.00元")
        assertEquals(5.0, realPaid.actualPaidYuan!!, 0.001)
    }

    @Test
    fun tempTripOverride_dynamicallySwitchesShortHopToNormalQr() {
        val profile = CommuteProfile(
            homeStation = "白银路",
            workStation = "陕西南路",
            fareCommute = 8,
            commuteAmTime = "08:00",
            commutePmTime = "18:00"
        )
        val baseTracker = UserTrackerState(
            hasActivePass = true,
            activePass = ActivePassRecord(
                tierRides = 45,
                priceYuan = 210,
                isActivated = true,
                activatedDate = "2026-12-01",
                expiryDate = "2026-12-31",
                remainingRides = 30,
                remainingHalfRides = 60
            )
        )
        val now = LocalDateTime.of(2026, 12, 9, 16, 0)
        // 正常 8 元行程：使用计次票
        val normalPlan = UniversalMetroPlanner.calculate(profile, baseTracker, now)
        assertEquals(PayChoice.PASS, normalPlan.trips.first().payChoice)

        // 本趟临时改站为 3 元短途（陕西南路 → 静安寺）：自动切换普通码 ¥3！
        val tempTracker = baseTracker.copy(
            tempTripOverride = TempTripOverride(
                date = "2026-12-09",
                fromStation = "陕西南路",
                toStation = "静安寺",
                fareYuan = 3
            )
        )
        val tempPlan = UniversalMetroPlanner.calculate(profile, tempTracker, now)
        assertEquals("静安寺", tempPlan.trips.first().toStation)
        assertEquals(3, tempPlan.trips.first().fareYuan)
        assertEquals(PayChoice.NORMAL_QR, tempPlan.trips.first().payChoice)
    }

    @Test
    fun offlineGpsCoordsAndAccessibilityQrDetector_workAccurately() {
        // 1. WGS-84 原生 GPS 命中白银路，GCJ-02 火星坐标命中陈翔公路
        val mBaiyin = ShanghaiStationCoords.findNearestStation(31.34694, 121.24056)!!
        assertEquals("白银路", mBaiyin.station)
        assertTrue(mBaiyin.distanceMeters < 30)

        val mChenxiang = ShanghaiStationCoords.findNearestStation(31.306484, 121.306787)!!
        assertEquals("陈翔公路", mChenxiang.station)
        assertTrue(mChenxiang.distanceMeters < 60)

        // 2. 无障碍读屏全格式解析与票种识别（大都会合并/拆分/背景单人票泄漏 + 上海交通卡 + 随申行 + 纯单人票横幅隔离）
        val daduhuiPass = listOf(
            "运营公告", "轨道交通计次票", "35次190元", "45次210元", "60次270元", "90次390元",
            "单人票", "轨道交通计次票", "剩余:41次", "到期时间：2026-12-31", "更换车票"
        )
        val snap1 = com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.extractPassSnapshot(daduhuiPass)
        assertEquals(82, snap1.remainingHalfRides)
        assertEquals(LocalDate.of(2026, 12, 31), snap1.expiryDate)
        assertEquals(false, com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.detectQrPageTicketType(daduhuiPass.joinToString("  ")))

        val splitTexts = listOf("轨道交通计次票", "剩余:", "38", "次", "到期时间：", "2026-12-31")
        val snap2 = com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.extractPassSnapshot(splitTexts)
        assertEquals(76, snap2.remainingHalfRides)
        assertEquals(LocalDate.of(2026, 12, 31), snap2.expiryDate)

        val sptccTexts = listOf("上海交通卡", "轨道交通计次票", "剩余次数", "52", "有效期：2026-12-01 至 2026-12-31")
        val snap3 = com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.extractPassSnapshot(sptccTexts)
        assertEquals(104, snap3.remainingHalfRides)
        assertEquals(LocalDate.of(2026, 12, 31), snap3.expiryDate)

        val maasTexts = listOf("随申行", "轨道交通计次票", "29/60次", "2027-01-15到期")
        val snap4 = com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.extractPassSnapshot(maasTexts)
        assertEquals(58, snap4.remainingHalfRides)
        assertEquals(60, snap4.tierRides)
        assertEquals(LocalDate.of(2027, 1, 15), snap4.expiryDate)

        val normalTexts = listOf("11月26日开售轨道交通计次票", "35次190元", "单人票", "无感换乘", "默认支付方式", "计次票")
        val snap5 = com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.extractPassSnapshot(normalTexts)
        assertNull(snap5.remainingHalfRides)
        assertNull(snap5.expiryDate)
        assertEquals(true, com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.detectQrPageTicketType(normalTexts.joinToString("  ")))

        // 3. 大都会「我的行程」历史页自动解析与两两配对（且绝不误判为单人票亮码页）
        val historyTexts = listOf(
            "白银路", "计次票", "2026-12-08 18:55:50", "50098000000000073338",
            "真如", "计次票", "2026-12-08 18:18:44", "50098000000000073338",
            "真如", "单人票", "2026-12-08 17:34:24", "卡券包", "去乘车",
            "陕西南路", "单人票", "2026-12-08 17:07:34",
            "陕西南路", "计次票", "2026-12-08 08:21:22", "50098000000000073338",
            "白银路", "计次票", "2026-12-08 07:18:16", "50098000000000073338"
        )
        val histJoined = historyTexts.joinToString("  ")
        assertTrue(com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.isTripHistoryPage(histJoined))
        assertNull(com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.detectQrPageTicketType(histJoined))
        val recs = com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.extractHistoryGateRecords(historyTexts)
        assertEquals(6, recs.size)
        val trips = com.seansun.shentiejingsuan.data.StoreRepository.pairGateRecordsToTrips(recs)
        assertEquals(3, trips.size)
        assertEquals("真如", trips[0].fromStation)
        assertEquals("白银路", trips[0].toStation)
        assertTrue(trips[0].isPass)
        assertEquals(7, trips[0].fareYuan)
        assertEquals("陕西南路", trips[1].fromStation)
        assertEquals("真如", trips[1].toStation)
        assertFalse(trips[1].isPass)
        assertEquals(4, trips[1].fareYuan)
    }

    @Test
    fun railTimetableAndOfficial2026Holidays_parseAccurately() {
        val sample = """
            # 2026-12-26	https://m.shmetro.com/
            S	1	陕西南路	往富锦路	05:31	22:56	0	0	88
            E	1	常熟路	陕西南路	120
        """.trimIndent()
        val tt = com.seansun.shentiejingsuan.metro.RailTimetable.read(sample.reader())
        assertEquals("2026-12-26", tt.date)
        assertEquals(1, tt.windows.size)
        assertEquals("00:24", tt.windows.first().extendedLast)
        assertEquals(1, tt.initialLine("陕西南路"))

        // 2026 春节与调休补班验证
        assertTrue(ChinaHolidayCalendar.holidays2027.contains("2026-02-15"))
        assertTrue(ChinaHolidayCalendar.makeupWorkdays2027.contains("2026-02-14"))
    }

    @Test
    fun official415FareTable_plannedLeavesAndExtraTripPreview_workAccurately() {
        // 1. 415站官方精确站对表 & 新旧站名自动映射
        assertEquals(8, ShanghaiMetroFares.offlinePrice("白银路", "陕西南路"))
        assertEquals(3, ShanghaiMetroFares.offlinePrice("人民广场", "陆家嘴"))
        assertEquals(ShanghaiMetroFares.offlinePrice("东昌路", "徐泾东"), ShanghaiMetroFares.offlinePrice("浦东南路（2号线）", "国家会展中心"))

        // 2. 连续请假/出差区间自动跳过工作日
        val profile = CommuteProfile(homeStation = "白银路", workStation = "陕西南路", fareCommute = 8)
        val noLeave = UniversalMetroPlanner.calculate(profile, UserTrackerState(), LocalDateTime.of(2026, 12, 26, 9, 0))
        val withLeave = UniversalMetroPlanner.calculate(
            profile,
            UserTrackerState(plannedLeaves = listOf(PlannedLeave("2027-03-01", "2027-03-19", "出差"))),
            LocalDateTime.of(2026, 12, 26, 9, 0)
        )
        assertTrue("19天连续出差应大幅减少未来总趟数", withLeave.totalTrips <= noLeave.totalTrips - 24)

        // 3. 独立「临时加乘测算」：
        // (a) 余次紧张时（20次 < 到期前28趟8元通勤）：3元短途推荐切普通码，8元长途推荐计次票
        val scarceTracker = UserTrackerState(
            hasActivePass = true,
            activePass = ActivePassRecord(
                tierRides = 45, priceYuan = 210, isActivated = true,
                activatedDate = "2026-12-20", expiryDate = "2027-01-19",
                remainingRides = 20, remainingHalfRides = 40
            )
        )
        val pShortScarce = UniversalMetroPlanner.previewExtraTrip(profile, scarceTracker, LocalDateTime.of(2026, 12, 26, 10, 0), "陕西南路", "静安寺")
        assertEquals(3, pShortScarce.fareYuan)
        assertFalse("余次紧张时，3元临时加乘应推荐切普通码", pShortScarce.recommendPass)

        // (b) 余次富余时（35次 > 到期前28趟）：3元短途自动触发临期清仓，推荐用免费富余次票白坐
        val surplusTracker = scarceTracker.copy(
            activePass = scarceTracker.activePass!!.copy(remainingRides = 35, remainingHalfRides = 70)
        )
        val pShortSurplus = UniversalMetroPlanner.previewExtraTrip(profile, surplusTracker, LocalDateTime.of(2026, 12, 26, 10, 0), "陕西南路", "静安寺")
        assertTrue("余次富余时，3元短途应推荐用免费临期次票白坐", pShortSurplus.recommendPass)

        val pLong = UniversalMetroPlanner.previewExtraTrip(profile, surplusTracker, LocalDateTime.of(2026, 12, 26, 10, 0), "白银路", "陕西南路")
        assertEquals(8, pLong.fareYuan)
        assertTrue("8元临时加乘应推荐计次票", pLong.recommendPass)
    }
}
