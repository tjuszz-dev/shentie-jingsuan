package com.seansun.shentiejingsuan.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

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
}
