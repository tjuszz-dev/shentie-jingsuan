package com.seansun.shentiejingsuan.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalTime

@Serializable
data class PassTier(
    val rides: Int,
    val priceYuan: Int
) {
    val unitPrice: Double get() = priceYuan.toDouble() / rides
}

val SHANGHAI_PASS_TIERS = listOf(
    PassTier(35, 190),
    PassTier(45, 210),
    PassTier(60, 270),
    PassTier(90, 390)
)

@Serializable
enum class PassChannel(val label: String, val passBadge: String, val qrBadge: String, val switchTip: String) {
    METRO_DADUHUI(
        label = "Metro大都会 App（同App切码）",
        passBadge = "大都会·计次票码",
        qrBadge = "大都会·普通乘车码(单人票)",
        switchTip = "进站前在「乘车」页底部核对当前是「计次票码」还是「单人票普通码」"
    ),
    SH_TRANSIT_CARD(
        label = "上海交通卡 App（同App切码）",
        passBadge = "上海交通卡·计次票码",
        qrBadge = "上海交通卡·普通乘车码",
        switchTip = "进站前在上海交通卡 App 内确认当前已切换到「计次票码」或「普通乘车码」"
    ),
    SUISHENXING(
        label = "随申行 App（同App切码）",
        passBadge = "随申行·计次票码",
        qrBadge = "随申行·一码通行普通码",
        switchTip = "进站前在随申行 App 内确认当前已切换到「计次票码」或「普通乘车码」"
    ),
    UNIONPAY_NFC(
        label = "银联手机Pay NFC + 大都会普通码",
        passBadge = "银联手机Pay (NFC刷卡)",
        qrBadge = "Metro大都会·普通乘车码",
        switchTip = "用次票直接刷手机NFC，刷普通码打开大都会扫码，物理隔离不易混扣"
    )
}

@Serializable
enum class WorkScheduleMode(val title: String, val subtitle: String) {
    LEGAL_WITH_MAKEUP("双休+法定调休", "周末双休，法定假休息，调休周末补班"),
    LEGAL_NO_MAKEUP("双休免补班（外企/弹性）", "周六周日固定休，法定假休，免补班"),
    ALTERNATING_WEEKS("大小周（互联网/制造）", "单周六上班、双周双休交替"),
    SINGLE_SUNDAY_OFF("单休制（周日休）", "周一至周六上班，周日及法定假休"),
    WEEKLY_ONCE("每周往返1次（住校生/高校老师）", "去程日进校、返程日回家，每周仅1个往返"),
    CUSTOM("自定义（星期多选 / 做N休M轮班）", "自由勾选通勤日或医护/机场轮班，支持每日多趟")
}

@Serializable
enum class CustomScheduleSubMode { WEEKDAYS, SHIFT }

@Serializable
data class StudentBreaksConfig(
    val enabled: Boolean = false,
    val preset: String = "K12", // K12 | COLLEGE | CUSTOM
    val winterEnabled: Boolean = true,
    val winterStart: String = "2027-01-23",
    val winterEnd: String = "2027-02-21",
    val summerEnabled: Boolean = true,
    val summerStart: String = "2027-07-01",
    val summerEnd: String = "2027-08-31",
    val breakOutingEnabled: Boolean = false,
    val breakOutingPerWeek: Int = 2,
    val breakOutingFareYuan: Int = 5
)

@Serializable
enum class BusTransferMode(val legsPerDay: Int, val title: String, val desc: String) {
    NONE(0, "无公交换乘", "纯地铁进出站"),
    ONE_WAY(1, "单程接驳公交 (-1元/天)", "早或晚单程120分钟内公交换乘地铁（普通卡减1元，次票不享）"),
    ROUND_TRIP(2, "早晚往返接驳公交 (-2元/天)", "早晚均公交+地铁联乘（普通卡每天省2元，次票不享）")
}

@Serializable
enum class ErrandTriggerMode(val title: String) {
    WEEKLY_FIXED_DAYS("按每周固定星期几"),
    EVERY_N_WORKDAYS("每隔 N 个工作日顺路去一次"),
    STOCK_REPLENISH("按消耗品库存触发（如鲜奶/日用品）")
}

@Serializable
data class SideTripConfig(
    val enabled: Boolean = false,
    val workdayStopEnabled: Boolean = false,
    val workdayStopName: String = "",
    val workdayStopLabel: String = "中途出站",
    val fareWorkToStop: Int = 4,
    val fareStopToHome: Int = 4,
    val triggerMode: ErrandTriggerMode = ErrandTriggerMode.WEEKLY_FIXED_DAYS,
    val fixedWeekdays: Set<Int> = emptySet(),
    val everyNWorkdays: Int = 4,
    val weekendTripEnabled: Boolean = false,
    val weekendDestName: String = "",
    val weekendDestLabel: String = "休息日往返",
    val fareHomeToWeekendDest: Int = 4,
    val everyOtherSundayOnly: Boolean = false,
    val dailyConsumeUnits: Int = 3,
    val buyUnitsPerTrip: Int = 16,
    val currentStockUnits: Int = 8,
    val weekendLowStockThreshold: Int = 5
)

@Serializable
enum class UserRole(val title: String, val destLabel: String, val actionLabel: String) {
    COMMUTER("💼 上班族", "公司", "上班"),
    STUDENT("🎓 学生", "学校", "上学"),
    TEACHER("👩‍🏫 老师", "学校", "到校")
}

@Serializable
data class CommuteProfile(
    val userRole: UserRole = UserRole.COMMUTER,
    val homeStation: String = "",
    val workStation: String = "",
    val routeHint: String = "点击上方选择常坐起终点地铁站",
    val fareCommute: Int = 5,
    val workScheduleMode: WorkScheduleMode = WorkScheduleMode.LEGAL_WITH_MAKEUP,
    val biweeklyOddSatWork: Boolean = true,
    val weeklyOnceGoWd: Int = 1,
    val weeklyOnceBackWd: Int = 5,
    val customSubMode: CustomScheduleSubMode = CustomScheduleSubMode.WEEKDAYS,
    val customWorkdays: Set<Int> = setOf(1, 2, 3, 4, 5),
    val shiftWorkDays: Int = 2,
    val shiftRestDays: Int = 2,
    val dailyTrips: Int = 2,
    val followLegalHolidays: Boolean = true,
    val followLegalMakeup: Boolean = true,
    val studentBreaks: StudentBreaksConfig = StudentBreaksConfig(),
    val passChannel: PassChannel = PassChannel.METRO_DADUHUI,
    // 第一性原理增强 1：公交换乘 1 元机会成本
    val busTransferMode: BusTransferMode = BusTransferMode.NONE,
    // 第一性原理增强 5：普通码支付渠道乘车券均减金额（元/趟，如 0 / 0.5 / 1.0 / 2.0）
    val qrPromoDiscountYuan: Double = 0.0,
    val commuteAmTime: String = "08:00",
    val commutePmTime: String = "18:00",
    val weekendGoTime: String = "10:00",
    val weekendBackTime: String = "11:00",
    val planStartDate: String = "2026-12-01",
    val planEndDate: String = "2027-12-31",
    val sideTrip: SideTripConfig = SideTripConfig(),
    val remindersEnabled: Boolean = false,
    val liveIslandEnabled: Boolean = false,
    val rideHudOverlayEnabled: Boolean = true,
    val wrongCodeVibrateAlert: Boolean = true,
    val locationReminderEnabled: Boolean = true,
    val privacyAccepted: Boolean = false
)

@Serializable
enum class DayWorkOverride {
    DEFAULT,
    FORCE_WORKDAY,
    FORCE_REST
}

fun formatHalfRides(halfRides: Int): String {
    val safe = halfRides.coerceAtLeast(0)
    return if (safe % 2 == 0) "${safe / 2}" else "${safe / 2}.5"
}

@Serializable
data class ActivePassRecord(
    val passNumber: Int = 1,
    val tierRides: Int = 45,
    val priceYuan: Int = 210,
    val isActivated: Boolean = true,
    val activatedDate: String = "2026-12-01",
    val expiryDate: String = "2026-12-31",
    val remainingRides: Int = 45,
    val remainingHalfRides: Int = -1,
    val inTransitNote: String? = null,
    val purchasedDate: String = "2026-12-01"
) {
    val effectiveHalfRides: Int
        get() = if (remainingHalfRides >= 0) remainingHalfRides else remainingRides * 2

    val wholeRidesForPlanning: Int
        get() = effectiveHalfRides / 2

    val displayRemaining: String
        get() = formatHalfRides(effectiveHalfRides)

    val isHalfRideInTransit: Boolean
        get() = effectiveHalfRides % 2 == 1

    fun withHalfRides(newHalf: Int, transitNote: String? = inTransitNote): ActivePassRecord {
        val clamped = newHalf.coerceIn(0, tierRides * 2)
        return copy(
            remainingHalfRides = clamped,
            remainingRides = clamped / 2,
            inTransitNote = if (clamped % 2 == 1) transitNote else null
        )
    }

    fun isUsableOn(date: LocalDate): Boolean {
        if (!isActivated || effectiveHalfRides <= 0) return false
        return !date.isAfter(LocalDate.parse(expiryDate))
    }
}

@Serializable
data class AdjustmentLog(
    val time: String,
    val title: String,
    val impactNote: String
)

@Serializable
data class ImportedGateRecord(
    val timestamp: String,
    val station: String,
    val isPass: Boolean
)

@Serializable
data class ImportedMetroTrip(
    val date: String,
    val entryTime: String,
    val exitTime: String,
    val fromStation: String,
    val toStation: String,
    val isPass: Boolean,
    val fareYuan: Int
)

@Serializable
data class PlannedLeave(
    val startDate: String,
    val endDate: String,
    val note: String = ""
)

@Serializable
data class ServiceDeskExit(
    val date: String,
    val time: String,
    val station: String,
    val note: String
)

@Serializable
data class TempTripOverride(
    val date: String,
    val fromStation: String,
    val toStation: String,
    val fareYuan: Int
)

@Serializable
data class UserTrackerState(
    val hasActivePass: Boolean = false,
    val activePass: ActivePassRecord? = null,
    val sunkPassCostYuan: Int = 0,
    val sunkNormalCostYuan: Double = 0.0,
    val lastMetroSyncSummary: String? = null,
    val capturedMetroNotifications: List<AdjustmentLog> = emptyList(),
    val dayWorkOverrides: Map<String, DayWorkOverride> = emptyMap(),
    val plannedLeaves: List<PlannedLeave> = emptyList(),
    val serviceDeskExits: List<ServiceDeskExit> = emptyList(),
    val tempTripOverride: TempTripOverride? = null,
    val importedGateRecords: List<ImportedGateRecord> = emptyList(),
    val importedTrips: List<ImportedMetroTrip> = emptyList(),
    val logs: List<AdjustmentLog> = emptyList()
)

enum class TripKind {
    AM_COMMUTE,
    PM_COMMUTE,
    WORK_TO_STOP,
    STOP_TO_HOME,
    WEEKEND_GO,
    WEEKEND_BACK
}

enum class PayChoice {
    PASS,
    NORMAL_QR
}

data class PlannedTrip(
    val index: Int,
    val date: LocalDate,
    val time: LocalTime,
    val kind: TripKind,
    val fromStation: String,
    val toStation: String,
    val label: String,
    val fareYuan: Int,
    val effectiveQrCost: Double = fareYuan.toDouble(), // 扣除公交联乘1元及乘车券后的真实普通码机会成本
    val hasBusTransferDiscount: Boolean = false,
    val payChoice: PayChoice = PayChoice.NORMAL_QR,
    val passNumber: Int? = null,
    val passRemainingAfter: Int? = null,
    val triggersNewPass: RecommendedPass? = null,
    val isIntentionalSkipPass: Boolean = false
)

data class RecommendedPass(
    val passNumber: Int,
    val tierRides: Int,
    val priceYuan: Int,
    val isCurrentOwned: Boolean,
    val activateDate: LocalDate,
    val lastUsedDate: LocalDate,
    val expiryDate: LocalDate,
    val usedRides: Int,
    val savedVsNormalYuan: Double,
    val holidayZeroWasteNote: String? = null // 跨长假零损耗卡点提示
)

/**
 * 第一性原理增强 2 & 3：当前持有计次票的「回本进度 + 临期清仓反转 + 突发退票止损」全景诊断
 */
data class ActivePassDiagnostics(
    val usedSoFar: Int,
    val breakEvenRides: Int,
    val isBreakEvenReached: Boolean,
    val currentNetEarnedYuan: Int,
    val scheduledTripsBeforeExpiry: Int,
    val surplusWastedRides: Int,         // >0 时触发 180° 临期清仓反转提醒
    val refundableYuanToday: Int,        // 今日申请退票官方可退金额 = max(0, 购票款 - 已乘原价累计)
    val netGainIfRefundToday: Double,    // >5 元时强烈建议动用年度退票权止损
    val recommendRefundStopLoss: Boolean,
    val refundAdviceText: String
)

data class DaySchedule(
    val date: LocalDate,
    val isWorkday: Boolean,
    val isHolidayOrMakeupNote: String?,
    val hasStopErrand: Boolean,
    val hasWeekendErrand: Boolean,
    val trips: List<PlannedTrip>
)

data class MonthSummaryRow(
    val yearMonth: String,
    val workdayCount: Int,
    val tripCount: Int,
    val passCostYuan: Int,
    val normalQrCostYuan: Double,
    val comboTotalYuan: Double,
    val pureNormalTotalYuan: Double
)

data class PlanComparisonResult(
    val startDate: LocalDate,
    val endDate: LocalDate,
    val totalDays: Int,
    val workdayCount: Int,
    val totalTrips: Int,
    val pureNormalTotalYuan: Double,
    val optimalComboTotalYuan: Double,
    val futureComboCostYuan: Double,
    val totalSavedYuan: Double,
    val monthlyAvgSavedYuan: Double,
    val recommendPass: Boolean,
    val headlineAdvice: String,
    val subAdvice: String,
    val recommendedPasses: List<RecommendedPass>,
    val days: List<DaySchedule>,
    val trips: List<PlannedTrip>,
    val monthRows: List<MonthSummaryRow>,
    val intentionalSkipCount: Int,
    val totalHolidayZeroWasteDays: Int,
    val holidayInsights: List<String>,
    val activeDiagnostics: ActivePassDiagnostics?,
    val shareReportText: String
)
