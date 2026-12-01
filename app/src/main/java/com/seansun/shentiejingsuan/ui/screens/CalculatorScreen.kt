package com.seansun.shentiejingsuan.ui.screens

import com.seansun.shentiejingsuan.core.CustomScheduleSubMode
import com.seansun.shentiejingsuan.core.UserRole
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import com.seansun.shentiejingsuan.core.BusTransferMode
import com.seansun.shentiejingsuan.core.ErrandTriggerMode
import com.seansun.shentiejingsuan.core.PassChannel
import com.seansun.shentiejingsuan.core.ShanghaiMetroNetwork
import com.seansun.shentiejingsuan.core.WorkScheduleMode
import com.seansun.shentiejingsuan.ui.AppUiState
import com.seansun.shentiejingsuan.ui.AppViewModel

private enum class StationPickTarget {
    HOME, WORK, STOP_ERRAND, WEEKEND_DEST
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalculatorScreen(
    state: AppUiState,
    viewModel: AppViewModel,
    onJumpToTracker: () -> Unit
) {
    val profile = state.profile
    val result = state.result ?: return
    val side = profile.sideTrip
    val context = LocalContext.current

    var pickingTarget by remember { mutableStateOf<StationPickTarget?>(null) }
    var showSharePoster by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 精算结论大看板
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (result.recommendPass) Color(0xFF1E3A8A) else Color(0xFF0F766E)
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "测算周期：${result.startDate} 至 ${result.endDate}（${result.workdayCount} 个工作日 / ${result.totalTrips} 趟）",
                        color = Color(0xFFBFDBFE),
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = result.headlineAdvice,
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(text = result.subAdvice, color = Color(0xFFE2E8F0), fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetricCol("最优方案总计", "${"%.0f".format(result.optimalComboTotalYuan)}元")
                        MetricCol("全程普通码(含9折)", "${"%.0f".format(result.pureNormalTotalYuan)}元")
                        MetricCol("月均节省", "${result.monthlyAvgSavedYuan}元/月")
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (result.recommendPass) {
                            Button(
                                onClick = onJumpToTracker,
                                modifier = Modifier.weight(1.3f)
                            ) {
                                Text("去跟票 / 错刷重算", fontSize = 13.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = { showSharePoster = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("生成省钱战报", color = Color.White, fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // 1. 身份选择：上班族 / 学生 / 老师
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("一、你的身份", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        UserRole.entries.forEach { role ->
                            FilterChip(
                                selected = profile.userRole == role,
                                onClick = {
                                    viewModel.updateProfile { p ->
                                        when (role) {
                                            UserRole.COMMUTER -> p.copy(
                                                userRole = role,
                                                studentBreaks = p.studentBreaks.copy(enabled = false)
                                            )
                                            UserRole.STUDENT -> p.copy(
                                                userRole = role,
                                                studentBreaks = p.studentBreaks.copy(enabled = true)
                                            )
                                            UserRole.TEACHER -> p.copy(
                                                userRole = role,
                                                studentBreaks = p.studentBreaks.copy(
                                                    enabled = true, preset = "COLLEGE",
                                                    winterStart = "2027-01-16", winterEnd = "2027-02-28",
                                                    summerStart = "2027-07-06", summerEnd = "2027-09-05"
                                                )
                                            )
                                        }
                                    }
                                },
                                label = { Text(role.title, fontSize = 13.sp) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // 2. 上班/上学路线选站与精准票价微调
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("二、${profile.userRole.actionLabel}路线（1~18号线选站）", fontWeight = FontWeight.Bold, fontSize = 16.sp)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        StationSelectButton(
                            label = "家（起点）",
                            station = profile.homeStation.ifBlank { "点击选站" },
                            modifier = Modifier.weight(1f),
                            onClick = { pickingTarget = StationPickTarget.HOME }
                        )
                        Text("⇄", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        StationSelectButton(
                            label = "${profile.userRole.destLabel}（终点）",
                            station = profile.workStation.ifBlank { "点击选站" },
                            modifier = Modifier.weight(1f),
                            onClick = { pickingTarget = StationPickTarget.WORK }
                        )
                    }

                    Text("估算路线：${profile.routeHint}", fontSize = 12.sp, color = Color(0xFF64748B))

                    Text("单程标准票价（点击可按官方实际票价精准微调）：", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    FareChipRow(
                        selectedFare = profile.fareCommute,
                        onSelectFare = { f -> viewModel.updateProfile { it.copy(fareCommute = f) } }
                    )
                }
            }
        }

        // 3. 作息制度与刷码介质选择
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("二、作息制度与寒暑假", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        WorkScheduleMode.entries.forEach { mode ->
                            FilterChip(
                                selected = profile.workScheduleMode == mode,
                                onClick = { viewModel.updateProfile { it.copy(workScheduleMode = mode) } },
                                label = { Text(mode.title.substringBefore("（"), fontSize = 12.sp) }
                            )
                        }
                    }

                    if (profile.workScheduleMode == WorkScheduleMode.ALTERNATING_WEEKS) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = profile.biweeklyOddSatWork,
                                onClick = { viewModel.updateProfile { it.copy(biweeklyOddSatWork = true) } },
                                label = { Text("单周六上班 / 双周双休", fontSize = 12.sp) }
                            )
                            FilterChip(
                                selected = !profile.biweeklyOddSatWork,
                                onClick = { viewModel.updateProfile { it.copy(biweeklyOddSatWork = false) } },
                                label = { Text("双周六上班 / 单周双休", fontSize = 12.sp) }
                            )
                        }
                    }

                    if (profile.workScheduleMode == WorkScheduleMode.WEEKLY_ONCE) {
                        val wdNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
                        Text("去程日（家→校/公司）：", fontSize = 12.sp, color = Color(0xFF64748B))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            wdNames.forEachIndexed { idx, lb ->
                                FilterChip(
                                    selected = profile.weeklyOnceGoWd == idx + 1,
                                    onClick = { viewModel.updateProfile { it.copy(weeklyOnceGoWd = idx + 1) } },
                                    label = { Text(lb, fontSize = 11.sp) }
                                )
                            }
                        }
                        Text("返程日（校/公司→家）：", fontSize = 12.sp, color = Color(0xFF64748B))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            wdNames.forEachIndexed { idx, lb ->
                                FilterChip(
                                    selected = profile.weeklyOnceBackWd == idx + 1,
                                    onClick = { viewModel.updateProfile { it.copy(weeklyOnceBackWd = idx + 1) } },
                                    label = { Text(lb, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    if (profile.workScheduleMode == WorkScheduleMode.CUSTOM) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = profile.customSubMode == CustomScheduleSubMode.WEEKDAYS,
                                onClick = { viewModel.updateProfile { it.copy(customSubMode = CustomScheduleSubMode.WEEKDAYS) } },
                                label = { Text("按星期多选", fontSize = 12.sp) }
                            )
                            FilterChip(
                                selected = profile.customSubMode == CustomScheduleSubMode.SHIFT,
                                onClick = { viewModel.updateProfile { it.copy(customSubMode = CustomScheduleSubMode.SHIFT, followLegalHolidays = false) } },
                                label = { Text("轮班(做N休M)", fontSize = 12.sp) }
                            )
                        }
                        if (profile.customSubMode == CustomScheduleSubMode.WEEKDAYS) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { idx, lb ->
                                    val wd = idx + 1
                                    val on = profile.customWorkdays.contains(wd)
                                    FilterChip(
                                        selected = on,
                                        onClick = {
                                            viewModel.updateProfile { p ->
                                                val next = if (on) p.customWorkdays - wd else p.customWorkdays + wd
                                                p.copy(customWorkdays = next)
                                            }
                                        },
                                        label = { Text("周$lb", fontSize = 11.sp) }
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("法定假休", fontSize = 12.sp)
                                    Switch(checked = profile.followLegalHolidays, onCheckedChange = { v -> viewModel.updateProfile { it.copy(followLegalHolidays = v) } })
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("调休补班", fontSize = 12.sp)
                                    Switch(checked = profile.followLegalMakeup, onCheckedChange = { v -> viewModel.updateProfile { it.copy(followLegalMakeup = v) } })
                                }
                            }
                        } else {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1 to 1, 2 to 2, 4 to 2, 5 to 2).forEach { (w, r) ->
                                    FilterChip(
                                        selected = profile.shiftWorkDays == w && profile.shiftRestDays == r,
                                        onClick = { viewModel.updateProfile { it.copy(shiftWorkDays = w, shiftRestDays = r, followLegalHolidays = false) } },
                                        label = { Text("做${w}休${r}", fontSize = 12.sp) }
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("遇法定节假日休息", fontSize = 12.sp)
                                Switch(checked = profile.followLegalHolidays, onCheckedChange = { v -> viewModel.updateProfile { it.copy(followLegalHolidays = v) } })
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(2 to "每日2趟", 3 to "每日3趟", 4 to "每日4趟(高频)").forEach { (cnt, lb) ->
                                FilterChip(
                                    selected = profile.dailyTrips == cnt,
                                    onClick = { viewModel.updateProfile { it.copy(dailyTrips = cnt) } },
                                    label = { Text(lb, fontSize = 12.sp) }
                                )
                            }
                        }
                    }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    val sb = profile.studentBreaks
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("寒暑假免通勤（学生 / 教师）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Switch(
                            checked = sb.enabled,
                            onCheckedChange = { v -> viewModel.updateProfile { it.copy(studentBreaks = it.studentBreaks.copy(enabled = v)) } }
                        )
                    }
                    if (sb.enabled) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = sb.preset == "K12",
                                onClick = {
                                    viewModel.updateProfile {
                                        it.copy(studentBreaks = it.studentBreaks.copy(preset = "K12", winterEnabled = true, winterStart = "2027-01-23", winterEnd = "2027-02-21", summerEnabled = true, summerStart = "2027-07-01", summerEnd = "2027-08-31"))
                                    }
                                },
                                label = { Text("中小学预设", fontSize = 12.sp) }
                            )
                            FilterChip(
                                selected = sb.preset == "COLLEGE",
                                onClick = {
                                    viewModel.updateProfile {
                                        it.copy(studentBreaks = it.studentBreaks.copy(preset = "COLLEGE", winterEnabled = true, winterStart = "2027-01-16", winterEnd = "2027-02-28", summerEnabled = true, summerStart = "2027-07-06", summerEnd = "2027-09-05"))
                                    }
                                },
                                label = { Text("高校师生预设", fontSize = 12.sp) }
                            )
                        }
                        Text("寒假：${if (sb.winterEnabled) "${sb.winterStart} ~ ${sb.winterEnd}" else "未启用"}  |  暑假：${if (sb.summerEnabled) "${sb.summerStart} ~ ${sb.summerEnd}" else "未启用"}", fontSize = 11.sp, color = Color(0xFF475569))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("寒暑假外出游玩坐地铁", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Switch(
                                checked = sb.breakOutingEnabled,
                                onCheckedChange = { v -> viewModel.updateProfile { it.copy(studentBreaks = it.studentBreaks.copy(breakOutingEnabled = v)) } }
                            )
                        }
                        if (sb.breakOutingEnabled) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1, 2, 3).forEach { pw ->
                                    FilterChip(
                                        selected = sb.breakOutingPerWeek == pw,
                                        onClick = { viewModel.updateProfile { it.copy(studentBreaks = it.studentBreaks.copy(breakOutingPerWeek = pw)) } },
                                        label = { Text("每周${pw}次往返", fontSize = 11.sp) }
                                    )
                                }
                                listOf(4, 5, 6, 7).forEach { bf ->
                                    FilterChip(
                                        selected = sb.breakOutingFareYuan == bf,
                                        onClick = { viewModel.updateProfile { it.copy(studentBreaks = it.studentBreaks.copy(breakOutingFareYuan = bf)) } },
                                        label = { Text("均${bf}元", fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text("三、购票与乘车渠道偏好", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    PassChannel.entries.forEach { ch ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.updateProfile { it.copy(passChannel = ch) } }
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = profile.passChannel == ch,
                                onClick = { viewModel.updateProfile { it.copy(passChannel = ch) } }
                            )
                            Column {
                                Text(ch.label, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                Text(ch.switchTip, fontSize = 11.sp, color = Color(0xFF64748B))
                            }
                        }
                    }

                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text("四、公交联乘与乘车券机会成本（第一性原理精算）", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("计次票不享受公交换乘立减1元。若您早晚需坐公交接驳地铁，务必勾选以防误判倒亏：", fontSize = 11.sp, color = Color(0xFF64748B))
                    BusTransferMode.entries.forEach { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.updateProfile { it.copy(busTransferMode = bm) } }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = profile.busTransferMode == bm,
                                onClick = { viewModel.updateProfile { it.copy(busTransferMode = bm) } }
                            )
                            Column {
                                Text(bm.title, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                Text(bm.desc, fontSize = 11.sp, color = Color(0xFF64748B))
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("普通码单趟乘车券均减（云闪付/银行立减券）：", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0.0 to "无券", 0.5 to "-0.5元", 1.0 to "-1元", 1.5 to "-1.5元", 2.0 to "-2元").forEach { (v, lb) ->
                            FilterChip(
                                selected = profile.qrPromoDiscountYuan == v,
                                onClick = { viewModel.updateProfile { it.copy(qrPromoDiscountYuan = v) } },
                                label = { Text(lb) }
                            )
                        }
                    }
                }
            }
        }

        // 4. 进阶模式：顺路中途停留 / 周末固定短途（双码混刷省钱大法）
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("四、顺路停留 / 周末支线（双码混刷进阶）", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("如下班顺路健身、买菜、采购或周末固定短途，自动算哪段切普通码更省", fontSize = 12.sp, color = Color(0xFF64748B))
                        }
                        Switch(
                            checked = side.enabled,
                            onCheckedChange = { en ->
                                viewModel.updateProfile { it.copy(sideTrip = side.copy(enabled = en)) }
                            }
                        )
                    }

                    if (side.enabled) {
                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("A. 工作日下班顺路出站停留", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Switch(
                                checked = side.workdayStopEnabled,
                                onCheckedChange = { en ->
                                    viewModel.updateProfile { it.copy(sideTrip = side.copy(workdayStopEnabled = en)) }
                                }
                            )
                        }
                        if (side.workdayStopEnabled) {
                            StationSelectButton(
                                label = "下班中途停留站（自动算两段票价）",
                                station = side.workdayStopName,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { pickingTarget = StationPickTarget.STOP_ERRAND }
                            )
                            Text("第一段 ${profile.workStation}→${side.workdayStopName} 单程价：", fontSize = 12.sp)
                            FareChipRow(side.fareWorkToStop) { f ->
                                viewModel.updateProfile { it.copy(sideTrip = side.copy(fareWorkToStop = f)) }
                            }
                            Text("第二段 ${side.workdayStopName}→${profile.homeStation} 单程价：", fontSize = 12.sp)
                            FareChipRow(side.fareStopToHome) { f ->
                                viewModel.updateProfile { it.copy(sideTrip = side.copy(fareStopToHome = f)) }
                            }

                            Text("触发频率：", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            ErrandTriggerMode.entries.forEach { tm ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.clickable {
                                        viewModel.updateProfile { it.copy(sideTrip = side.copy(triggerMode = tm)) }
                                    }
                                ) {
                                    RadioButton(
                                        selected = side.triggerMode == tm,
                                        onClick = { viewModel.updateProfile { it.copy(sideTrip = side.copy(triggerMode = tm)) } }
                                    )
                                    Text(tm.title, fontSize = 13.sp)
                                }
                            }

                            if (side.triggerMode == ErrandTriggerMode.WEEKLY_FIXED_DAYS) {
                                val dayNames = listOf(1 to "周一", 2 to "周二", 3 to "周三", 4 to "周四", 5 to "周五")
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    dayNames.forEach { (wd, lb) ->
                                        val sel = side.fixedWeekdays.contains(wd)
                                        FilterChip(
                                            selected = sel,
                                            onClick = {
                                                val next = if (sel) side.fixedWeekdays - wd else side.fixedWeekdays + wd
                                                viewModel.updateProfile { it.copy(sideTrip = side.copy(fixedWeekdays = next)) }
                                            },
                                            label = { Text(lb) }
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("B. 休息日/周末固定短途往返", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Switch(
                                checked = side.weekendTripEnabled,
                                onCheckedChange = { en ->
                                    viewModel.updateProfile { it.copy(sideTrip = side.copy(weekendTripEnabled = en)) }
                                }
                            )
                        }
                        if (side.weekendTripEnabled) {
                            StationSelectButton(
                                label = "休息日目的站（由居住站往返）",
                                station = side.weekendDestName,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { pickingTarget = StationPickTarget.WEEKEND_DEST }
                            )
                            Text("${profile.homeStation}⇄${side.weekendDestName} 单程价：", fontSize = 12.sp)
                            FareChipRow(side.fareHomeToWeekendDest) { f ->
                                viewModel.updateProfile { it.copy(sideTrip = side.copy(fareHomeToWeekendDest = f)) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(
                                    selected = !side.everyOtherSundayOnly,
                                    onClick = { viewModel.updateProfile { it.copy(sideTrip = side.copy(everyOtherSundayOnly = false)) } },
                                    label = { Text("每周日往返") }
                                )
                                Spacer(Modifier.width(8.dp))
                                FilterChip(
                                    selected = side.everyOtherSundayOnly,
                                    onClick = { viewModel.updateProfile { it.copy(sideTrip = side.copy(everyOtherSundayOnly = true)) } },
                                    label = { Text("隔周日往返") }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSharePoster) {
        AlertDialog(
            onDismissRequest = { showSharePoster = false },
            title = { Text("上海地铁通勤省钱处方单", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF1F5F9), RoundedCornerShape(12.dp))
                        .padding(14.dp)
                ) {
                    Text(result.shareReportText, fontSize = 13.sp, lineHeight = 20.sp, color = Color(0xFF0F172A))
                }
            },
            confirmButton = {
                Button(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, result.shareReportText)
                    }
                    context.startActivity(Intent.createChooser(send, "分享通勤省钱处方单"))
                    showSharePoster = false
                }) { Text("一键分享给好友/群聊") }
            },
            dismissButton = {
                TextButton(onClick = { showSharePoster = false }) { Text("关闭") }
            }
        )
    }

    pickingTarget?.let { target ->
        MetroStationPickerDialog(
            onDismiss = { pickingTarget = null },
            onPick = { picked ->
                when (target) {
                    StationPickTarget.HOME -> {
                        val est = ShanghaiMetroNetwork.estimateFare(picked, profile.workStation)
                        val stop2 = ShanghaiMetroNetwork.estimateFare(side.workdayStopName, picked)
                        val wk = ShanghaiMetroNetwork.estimateFare(picked, side.weekendDestName)
                        viewModel.updateProfile("已按站点自动估算票价") {
                            it.copy(
                                homeStation = picked,
                                fareCommute = est.fareYuan,
                                routeHint = est.routeSummary,
                                sideTrip = side.copy(
                                    fareStopToHome = stop2.fareYuan,
                                    fareHomeToWeekendDest = wk.fareYuan
                                )
                            )
                        }
                    }
                    StationPickTarget.WORK -> {
                        val est = ShanghaiMetroNetwork.estimateFare(profile.homeStation, picked)
                        val stop1 = ShanghaiMetroNetwork.estimateFare(picked, side.workdayStopName)
                        viewModel.updateProfile("已按站点自动估算票价") {
                            it.copy(
                                workStation = picked,
                                fareCommute = est.fareYuan,
                                routeHint = est.routeSummary,
                                sideTrip = side.copy(fareWorkToStop = stop1.fareYuan)
                            )
                        }
                    }
                    StationPickTarget.STOP_ERRAND -> {
                        val s1 = ShanghaiMetroNetwork.estimateFare(profile.workStation, picked)
                        val s2 = ShanghaiMetroNetwork.estimateFare(picked, profile.homeStation)
                        viewModel.updateProfile("已更新顺路站两段票价") {
                            it.copy(
                                sideTrip = side.copy(
                                    workdayStopName = picked,
                                    fareWorkToStop = s1.fareYuan,
                                    fareStopToHome = s2.fareYuan
                                )
                            )
                        }
                    }
                    StationPickTarget.WEEKEND_DEST -> {
                        val wk = ShanghaiMetroNetwork.estimateFare(profile.homeStation, picked)
                        viewModel.updateProfile("已更新休息日短途票价") {
                            it.copy(
                                sideTrip = side.copy(
                                    weekendDestName = picked,
                                    fareHomeToWeekendDest = wk.fareYuan
                                )
                            )
                        }
                    }
                }
                pickingTarget = null
            }
        )
    }
}

@Composable
private fun MetricCol(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(label, color = Color(0xFFCBD5E1), fontSize = 11.sp)
    }
}

@Composable
private fun StationSelectButton(label: String, station: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 11.sp, color = Color(0xFF64748B))
            Text(station, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0F172A))
        }
    }
}

@Composable
private fun FareChipRow(selectedFare: Int, onSelectFare: (Int) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items((3..14).toList()) { fare ->
            FilterChip(
                selected = selectedFare == fare,
                onClick = { onSelectFare(fare) },
                label = { Text("${fare}元") }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MetroStationPickerDialog(
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedLineIdx by remember { mutableIntStateOf(10) } // 默认展示 11 号线或 1 号线均可
    val lines = ShanghaiMetroNetwork.lines

    val displayedStations = remember(query, selectedLineIdx) {
        if (query.isNotBlank()) {
            ShanghaiMetroNetwork.searchStations(query)
        } else {
            lines.getOrNull(selectedLineIdx)?.stations.orEmpty()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择上海地铁站点（1~18号线）", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(modifier = Modifier.height(420.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("搜索站名（如：人民广场 / 徐家汇 / 陆家嘴）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                if (query.isBlank()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(lines.indices.toList()) { idx ->
                            val ln = lines[idx]
                            FilterChip(
                                selected = selectedLineIdx == idx,
                                onClick = { selectedLineIdx = idx },
                                label = { Text(ln.name) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            displayedStations.forEach { st ->
                                Box(
                                    modifier = Modifier
                                        .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp))
                                        .clickable { onPick(st) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(st, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
