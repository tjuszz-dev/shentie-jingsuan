package com.seansun.shentiejingsuan.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import com.seansun.shentiejingsuan.data.SystemCalendarOption
import com.seansun.shentiejingsuan.data.SystemCalendarSyncHelper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.seansun.shentiejingsuan.core.DaySchedule
import com.seansun.shentiejingsuan.core.DayWorkOverride
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.ui.AppUiState
import com.seansun.shentiejingsuan.ui.AppViewModel
import java.time.YearMonth

@Composable
fun ScheduleTabScreen(state: AppUiState, viewModel: AppViewModel) {
    val result = state.result ?: return
    val profile = state.profile
    val importedByDate = remember(state.tracker.importedTrips) {
        state.tracker.importedTrips.groupBy { it.date }
    }
    val allDaysMerged = remember(result.days, importedByDate) {
        val existingDates = result.days.map { it.date.toString() }.toSet()
        val histOnlyDays = importedByDate.keys
            .filter { it !in existingDates }
            .mapNotNull { ds -> runCatching { java.time.LocalDate.parse(ds) }.getOrNull() }
            .sorted()
            .map { d ->
                DaySchedule(
                    date = d,
                    isWorkday = d.dayOfWeek.value <= 5,
                    isHolidayOrMakeupNote = "历史记录",
                    hasStopErrand = false,
                    hasWeekendErrand = false,
                    trips = emptyList()
                )
            }
        histOnlyDays + result.days
    }

    val months = remember(allDaysMerged) { allDaysMerged.map { YearMonth.from(it.date) }.distinct() }
    var monthIdx by remember(months.size) { mutableIntStateOf(0) }
    val safeIdx = monthIdx.coerceIn(0, (months.size - 1).coerceAtLeast(0))
    val curYm = months.getOrNull(safeIdx)
    val monthDays = remember(allDaysMerged, curYm) { allDaysMerged.filter { YearMonth.from(it.date) == curYm } }
    val monthSummary = result.monthRows.find { it.yearMonth == curYm?.toString() }

    val context = LocalContext.current
    var editingDay by remember { mutableStateOf<DaySchedule?>(null) }
    var calendarOptions by remember { mutableStateOf<List<SystemCalendarOption>?>(null) }
    var showLeaveDialog by remember { mutableStateOf(false) }

    val calPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val ok = res[Manifest.permission.READ_CALENDAR] == true && res[Manifest.permission.WRITE_CALENDAR] == true
        if (ok) {
            val cals = SystemCalendarSyncHelper.listWritableCalendars(context)
            if (cals.isEmpty()) viewModel.showToast("未找到可写入的系统/Google 日历")
            else calendarOptions = cals
        } else {
            viewModel.showToast("未授予日历权限，可改用「导出 .ics」")
        }
    }

    fun onTriggerSystemCalSync() {
        if (!SystemCalendarSyncHelper.hasCalendarPermission(context)) {
            calPermLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
        } else {
            val cals = SystemCalendarSyncHelper.listWritableCalendars(context)
            if (cals.isEmpty()) viewModel.showToast("未找到可写入的系统/Google 日历")
            else calendarOptions = cals
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. 推荐购票时间轴总表
        if (result.recommendedPasses.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("推荐购票时间表（${result.recommendedPasses.size} 张）", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Row {
                                TextButton(onClick = { onTriggerSystemCalSync() }) { Text("同步系统日历", fontSize = 12.sp) }
                                TextButton(onClick = { viewModel.exportIcs() }) { Text("导出.ics", fontSize = 12.sp) }
                            }
                        }
                        result.recommendedPasses.forEachIndexed { idx, p ->
                            if (idx > 0) HorizontalDivider(Modifier.padding(vertical = 5.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    val tag = if (p.isCurrentOwned) "（当前已持）" else "（${p.priceYuan}元）"
                                    Text("第 ${p.passNumber} 张 · ${p.tierRides} 次票$tag", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("${p.activateDate} 激活 → ${p.expiryDate} 到期", fontSize = 12.sp, color = Color(0xFF64748B))
                                    p.holidayZeroWasteNote?.let { note ->
                                        Text("✨ $note", fontSize = 11.sp, color = Color(0xFFD97706), fontWeight = FontWeight.Medium)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("用 ${p.usedRides}/${p.tierRides} 次", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                                    Text("净省 ${"%.0f".format(p.savedVsNormalYuan)}元", fontSize = 11.sp, color = Color(0xFF16A34A))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. 月份切换与单日排期（点任意日期可请假/加班）
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(onClick = { if (safeIdx > 0) monthIdx = safeIdx - 1 }, enabled = safeIdx > 0) { Text("上一月") }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(curYm?.toString() ?: "-", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            monthSummary?.let {
                                Text(
                                    text = "本月最优 ${"%.0f".format(it.comboTotalYuan)}元（纯普通码 ${"%.0f".format(it.pureNormalTotalYuan)}元）",
                                    fontSize = 11.sp,
                                    color = Color(0xFF475569)
                                )
                            }
                        }
                        OutlinedButton(onClick = { if (safeIdx < months.size - 1) monthIdx = safeIdx + 1 }, enabled = safeIdx < months.size - 1) { Text("下一月") }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("点击下方日期单日调休，或批量添加连续休假：", fontSize = 11.sp, color = Color(0xFF64748B), modifier = Modifier.weight(1f))
                        TextButton(onClick = { showLeaveDialog = true }) {
                            Text("批量请假/出差(${state.tracker.plannedLeaves.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (state.tracker.plannedLeaves.isNotEmpty()) {
                        state.tracker.plannedLeaves.forEach { lv ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("🏖️ ${lv.startDate} ~ ${lv.endDate} ${lv.note}", fontSize = 11.sp, color = Color(0xFF0F766E))
                                TextButton(onClick = { viewModel.removePlannedLeave(lv) }) { Text("删除", fontSize = 11.sp) }
                            }
                        }
                    }
                }
            }
        }

        items(monthDays, key = { it.date.toString() }) { day ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (day.isWorkday) Color.White else Color(0xFFF8FAFC)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { editingDay = day }
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val wd = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[day.date.dayOfWeek.value - 1]
                            Text("${day.date.monthValue}/${day.date.dayOfMonth} $wd", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Spacer(Modifier.width(8.dp))
                            val tag = day.isHolidayOrMakeupNote ?: if (day.isWorkday) "工作日" else "休息"
                            Text(
                                text = tag,
                                fontSize = 11.sp,
                                color = if (day.isHolidayOrMakeupNote != null) Color(0xFFB45309) else Color(0xFF64748B),
                                modifier = Modifier
                                    .background(Color(0xFFE2E8F0), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text("点此调休", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                    }

                    importedByDate[day.date.toString()]?.forEach { h ->
                        Spacer(Modifier.height(4.dp))
                        val hTag = if (h.isPass) "计次票(原¥${h.fareYuan})" else "单人票 ¥${h.fareYuan}"
                        Text(
                            text = "✅ ${h.entryTime.take(5)}-${h.exitTime.take(5)} ${h.fromStation}→${h.toStation} · $hTag",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (h.isPass) Color(0xFF0F766E) else Color(0xFF1D4ED8)
                        )
                    }

                    day.trips.forEach { t ->
                        Spacer(Modifier.height(4.dp))
                        val badge = if (t.payChoice == PayChoice.PASS) {
                            "${profile.passChannel.passBadge}(#${t.passNumber}剩${t.passRemainingAfter})"
                        } else {
                            "${profile.passChannel.qrBadge}(${t.fareYuan}元)"
                        }
                        val alert = when {
                            t.triggersNewPass != null -> " 【买/激活${t.triggersNewPass.tierRides}次票】"
                            t.isIntentionalSkipPass -> " 【主动切普通码保通勤】"
                            else -> ""
                        }
                        Text(
                            text = "${t.time} ${t.fromStation}→${t.toStation} · $badge$alert",
                            fontSize = 12.sp,
                            color = when {
                                t.isIntentionalSkipPass -> Color(0xFFB45309)
                                t.payChoice == PayChoice.PASS -> Color(0xFF166534)
                                else -> Color(0xFF1D4ED8)
                            }
                        )
                    }
                }
            }
        }
    }

    editingDay?.let { day ->
        AlertDialog(
            onDismissRequest = { editingDay = null },
            title = { Text("调整 ${day.date} 出行状态") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { viewModel.setDayOverride(day.date, DayWorkOverride.FORCE_REST); editingDay = null },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("标记这天「请假 / 居家（不坐地铁通勤）」") }

                    FilledTonalButton(
                        onClick = { viewModel.setDayOverride(day.date, DayWorkOverride.FORCE_WORKDAY); editingDay = null },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("标记这天「临时加班（需往返通勤）」") }

                    Button(
                        onClick = { viewModel.setDayOverride(day.date, DayWorkOverride.DEFAULT); editingDay = null },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("恢复此日默认作息") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { editingDay = null }) { Text("关闭") } }
        )
    }

    calendarOptions?.let { cals ->
        AlertDialog(
            onDismissRequest = { calendarOptions = null },
            title = { Text("选择要同步的手机 / Google 日历") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("将同步全部已导入历史实乘记录 + 未来一年排期与购票提醒（自动去重）：", fontSize = 12.sp, color = Color(0xFF64748B))
                    cals.forEach { cal ->
                        val label = if (cal.isGoogle) "☁️ Google日历：${cal.displayName}" else "📅 本地日历：${cal.displayName}"
                        FilledTonalButton(
                            onClick = {
                                viewModel.syncToSystemCalendar(cal.id, cal.displayName)
                                calendarOptions = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(label, fontSize = 12.sp) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { calendarOptions = null }) { Text("取消") } }
        )
    }

    if (showLeaveDialog) {
        val today = java.time.LocalDate.now()
        var startStr by remember { mutableStateOf(today.plusDays(1).toString()) }
        var endStr by remember { mutableStateOf(today.plusDays(5).toString()) }
        var noteStr by remember { mutableStateOf("年假/出差") }
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text("添加连续请假 / 出差区间") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("整段区间将自动跳过通勤，并重新规划购票日与退票止损：", fontSize = 12.sp, color = Color(0xFF64748B))
                    OutlinedTextField(value = startStr, onValueChange = { startStr = it.trim() }, label = { Text("开始日期 (YYYY-MM-DD)") }, singleLine = true)
                    OutlinedTextField(value = endStr, onValueChange = { endStr = it.trim() }, label = { Text("结束日期 (YYYY-MM-DD)") }, singleLine = true)
                    OutlinedTextField(value = noteStr, onValueChange = { noteStr = it }, label = { Text("备注（如：年假、出差）") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val s = runCatching { java.time.LocalDate.parse(startStr) }.getOrNull()
                    val e = runCatching { java.time.LocalDate.parse(endStr) }.getOrNull()
                    if (s == null || e == null || e.isBefore(s)) {
                        viewModel.showToast("请输入有效的起止日期 (YYYY-MM-DD)")
                    } else {
                        viewModel.addPlannedLeave(s.toString(), e.toString(), noteStr)
                        showLeaveDialog = false
                    }
                }) { Text("保存并重算") }
            },
            dismissButton = { TextButton(onClick = { showLeaveDialog = false }) { Text("取消") } }
        )
    }
}
