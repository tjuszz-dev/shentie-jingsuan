package com.seansun.shentiejingsuan.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
