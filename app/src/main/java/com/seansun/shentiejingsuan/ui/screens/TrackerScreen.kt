package com.seansun.shentiejingsuan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.seansun.shentiejingsuan.core.DayWorkOverride
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.SHANGHAI_PASS_TIERS
import com.seansun.shentiejingsuan.core.ShanghaiMetroNetwork
import com.seansun.shentiejingsuan.metro.MetroQuickLauncher
import com.seansun.shentiejingsuan.ui.AppUiState
import com.seansun.shentiejingsuan.ui.AppViewModel
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@Composable
fun TrackerScreen(state: AppUiState, viewModel: AppViewModel) {
    val profile = state.profile
    val tracker = state.tracker
    val result = state.result ?: return
    val context = LocalContext.current

    var showCalibrateDialog by remember { mutableStateOf(false) }
    var showBuyNewDialog by remember { mutableStateOf(false) }
    var showMisPassDialog by remember { mutableStateOf(false) }
    var showMisNormalDialog by remember { mutableStateOf(false) }
    var showTempTripDialog by remember { mutableStateOf(false) }
    var showTimetableDialog by remember { mutableStateOf(false) }
    var showExtraTripDialog by remember { mutableStateOf(false) }

    val now = LocalDateTime.now()
    val nextTrip = result.trips.firstOrNull {
        !LocalDateTime.of(it.date, it.time).isBefore(now.minusMinutes(25))
    } ?: result.trips.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 下一趟刷码行动提示卡
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (nextTrip == null) {
                        Text("暂无待执行行程", color = Color.White, fontWeight = FontWeight.Bold)
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "下一趟 · ${nextTrip.date} ${nextTrip.time} (${nextTrip.label})",
                                color = Color(0xFF94A3B8),
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            val hasTemp = tracker.tempTripOverride?.date == LocalDate.now().toString()
                            if (hasTemp) {
                                Text(
                                    text = "恢复常规",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { viewModel.clearTempTripOverride() }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "首末班",
                                color = Color(0xFF34D399),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { showTimetableDialog = true }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                            Text(
                                text = "临时改站",
                                color = Color(0xFF60A5FA),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { showTempTripDialog = true }
                                    .padding(start = 6.dp, top = 2.dp, bottom = 2.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${nextTrip.fromStation} → ${nextTrip.toStation}（单程 ${nextTrip.fareYuan} 元）",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(10.dp))

                        nextTrip.triggersNewPass?.let { p ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFF59E0B), RoundedCornerShape(10.dp))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "⚡ 本趟进站前请购买并激活 ${p.tierRides} 次票（${p.priceYuan} 元，预计有效期至 ${p.expiryDate}）",
                                    color = Color(0xFF451A03),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }

                        if (nextTrip.isIntentionalSkipPass) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFFEF3C7), RoundedCornerShape(10.dp))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "⚠️ 注意切码：本趟票价仅 ${nextTrip.fareYuan} 元，请主动切回「普通乘车码」，把计次票留给高价通勤更省钱！",
                                    color = Color(0xFF92400E),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }

                        val usePass = nextTrip.payChoice == PayChoice.PASS
                        val badgeBg = if (usePass) Color(0xFF065F46) else Color(0xFF1E40AF)
                        val badgeText = if (usePass) {
                            "推荐刷：${profile.passChannel.passBadge}（本趟后预计剩 ${nextTrip.passRemainingAfter} 次）"
                        } else {
                            "推荐刷：${profile.passChannel.qrBadge}（${nextTrip.fareYuan} 元）"
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(badgeBg, RoundedCornerShape(10.dp))
                                .padding(12.dp)
                        ) {
                            Text(badgeText, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { MetroQuickLauncher.launchMetroWithTip(context, profile, nextTrip) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                                modifier = Modifier.weight(1f)
                            ) { Text("⚡ 打开大都会亮码") }

                            if (tracker.hasActivePass && usePass) {
                                Button(
                                    onClick = { viewModel.consumeNormalRide("${nextTrip.fromStation}→${nextTrip.toStation}") },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                    modifier = Modifier.weight(1f)
                                ) { Text("已乘车(扣1次)") }
                            }
                        }
                    }
                }
            }
        }

        // 2. 当前持有计次票实时状态卡
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("当前计次票状态", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        if (tracker.hasActivePass) {
                            TextButton(onClick = { viewModel.clearActivePass() }) { Text("切回未持票测算") }
                        }
                    }

                    if (!tracker.hasActivePass || tracker.activePass == null) {
                        Text(
                            text = "当前未录入已生效计次票（按 ${profile.planStartDate} 起全周期理想排期测算）。若您已购买计次票，点下方录入即可开启实盘错刷重算：",
                            fontSize = 13.sp,
                            color = Color(0xFF475569)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showCalibrateDialog = true }, modifier = Modifier.weight(1f)) {
                                Text("录入已有次票余次")
                            }
                            FilledTonalButton(onClick = { showBuyNewDialog = true }, modifier = Modifier.weight(1f)) {
                                Text("今天新买一张")
                            }
                        }
                    } else {
                        val p = tracker.activePass
                        val exp = LocalDate.parse(p.expiryDate)
                        val daysLeft = ChronoUnit.DAYS.between(LocalDate.now(), exp)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(p.displayRemaining, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                            Text(" / ${p.tierRides} 次剩余", fontSize = 15.sp, color = Color(0xFF475569), modifier = Modifier.padding(bottom = 5.dp))
                            if (p.isHalfRideInTransit) {
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .padding(bottom = 5.dp)
                                        .background(Color(0xFFFEF3C7), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text("进站乘车中", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF92400E))
                                }
                            }
                        }
                        Text("有效期至 ${p.expiryDate}（还剩 $daysLeft 天）", fontSize = 13.sp, color = Color(0xFF334155))
                        if (!p.isActivated) {
                            val actDeadline = runCatching { LocalDate.parse(p.purchasedDate).plusDays(7) }.getOrNull()
                            if (actDeadline != null) {
                                val actDaysLeft = ChronoUnit.DAYS.between(LocalDate.now(), actDeadline)
                                if (actDaysLeft in 0..2) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFFFEF3C7), RoundedCornerShape(8.dp))
                                            .padding(8.dp)
                                    ) {
                                        Text(
                                            text = "⚠️ 购后 7 天内未激活将自动退款！请于 $actDeadline 前在大都会手动激活。",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF92400E)
                                        )
                                    }
                                }
                            }
                        }
                        tracker.lastMetroSyncSummary?.let { syncSum ->
                            Text("最近同步：$syncSum", fontSize = 11.sp, color = Color(0xFF0F766E))
                        }

                        result.activeDiagnostics?.let { diag ->
                            val progressTxt = if (diag.isBreakEvenReached) {
                                "🎉 已回本！已坐 ${diag.usedSoFar} 趟（回本线 ${diag.breakEvenRides} 趟），当前净赚 +¥${diag.currentNetEarnedYuan}"
                            } else {
                                "回本进度：已坐 ${diag.usedSoFar} / ${diag.breakEvenRides} 趟（再坐 ${diag.breakEvenRides - diag.usedSoFar} 趟即回本）"
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (diag.isBreakEvenReached) Color(0xFFDCFCE7) else Color(0xFFF1F5F9), RoundedCornerShape(8.dp))
                                    .padding(8.dp)
                            ) {
                                Text(progressTxt, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                            }

                            if (diag.surplusWastedRides > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFFEDE9FE), RoundedCornerShape(8.dp))
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = "🔄 临期清仓反转：到期前计划仅剩 ${diag.scheduledTripsBeforeExpiry} 趟，预计富余 ${diag.surplusWastedRides} 次！近期所有 3~4 元短途出行也请一律刷【计次票码】白坐消耗！",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF5B21B6)
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (diag.recommendRefundStopLoss) Color(0xFFFEF2F2) else Color(0xFFF8FAFC), RoundedCornerShape(8.dp))
                                    .padding(10.dp)
                            ) {
                                Column {
                                    Text(
                                        text = "突发请假/出差 · 退票止损测算（今日可退 ¥${diag.refundableYuanToday}）",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (diag.recommendRefundStopLoss) Color(0xFFB91C1C) else Color(0xFF334155)
                                    )
                                    Text(diag.refundAdviceText, fontSize = 11.sp, color = Color(0xFF475569))
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showCalibrateDialog = true }, modifier = Modifier.weight(1f)) {
                                Text("手动对齐余次", fontSize = 12.sp)
                            }
                            FilledTonalButton(
                                onClick = {
                                    if (!com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.isEnabled(context)) {
                                        viewModel.showToast("请先开启「无障碍读屏防错码」，即可一键自动同步余次")
                                        com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService.openAccessibilitySettings(context)
                                    } else {
                                        MetroQuickLauncher.beginActiveSyncWindow()
                                        MetroQuickLauncher.launchMetroWithTip(context, profile, nextTrip)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("🔄 一键同步余次", fontSize = 12.sp)
                            }
                        }
                        FilledTonalButton(onClick = { showBuyNewDialog = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("用完换购新计次票", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 3. 核心卖点：错刷与临时变动一键纠偏重算专区
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("错刷与临时出行变动 · 一键重算", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        text = "忘记切码刷错了，或者临时坐地铁去别处、请假居家？点一下对应情况，引擎立即根据最新余次和到期日重新规划最优方案：",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                if (!tracker.hasActivePass) {
                                    viewModel.showToast("请先在上方录入当前持有的计次票")
                                } else {
                                    showMisPassDialog = true
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("错刷了计次票", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("或临时多坐1趟 (余次-1)", fontSize = 11.sp)
                            }
                        }

                        FilledTonalButton(
                            onClick = { showMisNormalDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("误刷了普通码", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("忘切次票码 (次票未扣)", fontSize = 11.sp)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.setDayOverride(LocalDate.now(), DayWorkOverride.FORCE_REST) },
                            modifier = Modifier.weight(1f)
                        ) { Text("今天请假不通勤", fontSize = 13.sp) }

                        OutlinedButton(
                            onClick = { viewModel.setDayOverride(LocalDate.now(), DayWorkOverride.FORCE_WORKDAY) },
                            modifier = Modifier.weight(1f)
                        ) { Text("今天临时加班通勤", fontSize = 13.sp) }
                    }

                    FilledTonalButton(
                        onClick = { showExtraTripDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("➕ 独立测算「临时加乘一趟」刷次票还是普通码", fontSize = 12.sp) }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFF0FDF4), RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "实时重算结果：从当前状态到 ${result.endDate} 预计还需支出 ${"%.0f".format(result.futureComboCostYuan)} 元（含 ${result.intentionalSkipCount} 趟短途智能切回普通码）。",
                            fontSize = 12.sp,
                            color = Color(0xFF166534),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // 3.5 已自动导入的大都会真实乘车行程账单
        if (tracker.importedTrips.isNotEmpty()) {
            val passCnt = tracker.importedTrips.count { it.isPass }
            val normalSum = tracker.importedTrips.filter { !it.isPass }.sumOf { it.fareYuan }
            item {
                Text(
                    text = "已同步真实乘车记录（共 ${tracker.importedTrips.size} 趟 · 次票 ${passCnt} 趟 / 普通码 ¥${normalSum}）",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color(0xFF0F766E)
                )
            }
            items(tracker.importedTrips.take(10)) { trip ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${trip.fromStation} → ${trip.toStation}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("${trip.date}  ${trip.entryTime.take(5)}-${trip.exitTime.take(5)}", fontSize = 11.sp, color = Color(0xFF64748B))
                        }
                        Text(
                            text = if (trip.isPass) "计次票 (原¥${trip.fareYuan})" else "单人票 ¥${trip.fareYuan}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (trip.isPass) Color(0xFF065F46) else Color(0xFF1D4ED8)
                        )
                    }
                }
            }
        }

        // 4. 纠偏与变动记录
        if (tracker.logs.isNotEmpty()) {
            item {
                Text("最近纠偏与重算记录", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF475569))
            }
            items(tracker.logs.take(12)) { item ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(item.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(item.time, fontSize = 11.sp, color = Color(0xFF94A3B8))
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(item.impactNote, fontSize = 12.sp, color = Color(0xFF64748B))
                    }
                }
            }
        }
    }

    // 校准当前次票弹窗
    if (showCalibrateDialog) {
        val cur = tracker.activePass
        var selTierIdx by remember {
            mutableIntStateOf(SHANGHAI_PASS_TIERS.indexOfFirst { it.rides == (cur?.tierRides ?: 45) }.coerceAtLeast(1))
        }
        val tier = SHANGHAI_PASS_TIERS[selTierIdx]
        var remStr by remember(selTierIdx) { mutableStateOf((cur?.remainingRides ?: tier.rides).toString()) }
        var expStr by remember { mutableStateOf(cur?.expiryDate ?: LocalDate.now().plusDays(30).toString()) }

        AlertDialog(
            onDismissRequest = { showCalibrateDialog = false },
            title = { Text("校准当前计次票余次与到期日") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("直接对照大都会 / 云闪付 App 显示的剩余次数和有效期填写：", fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SHANGHAI_PASS_TIERS.forEachIndexed { idx, t ->
                            FilterChip(
                                selected = selTierIdx == idx,
                                onClick = { selTierIdx = idx; remStr = t.rides.toString() },
                                label = { Text("${t.rides}次") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = remStr,
                        onValueChange = { remStr = it.filter(Char::isDigit) },
                        label = { Text("当前剩余次数") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = expStr,
                        onValueChange = { expStr = it.trim() },
                        label = { Text("到期日 (YYYY-MM-DD)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val rem = remStr.toIntOrNull() ?: tier.rides
                    val exp = runCatching { LocalDate.parse(expStr) }.getOrNull()
                    if (exp == null) {
                        viewModel.showToast("到期日格式应为 YYYY-MM-DD")
                    } else {
                        viewModel.calibratePass(tier.rides, tier.priceYuan, rem, exp.minusDays(30), exp)
                        showCalibrateDialog = false
                    }
                }) { Text("保存并重算") }
            },
            dismissButton = {
                TextButton(onClick = { showCalibrateDialog = false }) { Text("取消") }
            }
        )
    }

    if (showBuyNewDialog) {
        AlertDialog(
            onDismissRequest = { showBuyNewDialog = false },
            title = { Text("今天新买并激活计次票") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SHANGHAI_PASS_TIERS.forEach { t ->
                        FilledTonalButton(
                            onClick = {
                                viewModel.buyNewPass(t.rides, t.priceYuan, LocalDate.now())
                                showBuyNewDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("${t.rides} 次票 · ${t.priceYuan} 元（折合 ${"%.2f".format(t.unitPrice)} 元/次）")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showBuyNewDialog = false }) { Text("关闭") } }
        )
    }

    if (showMisPassDialog) {
        AlertDialog(
            onDismissRequest = { showMisPassDialog = false },
            title = { Text("错刷计次票 · 急救最优解") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFDCFCE7), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "① 首选 0 损失：若刚进站未乘车，立刻找站厅「服务中心人工窗口」，说明“我刚刷错码进站了，请帮我取消本次进站记录”，撤销后出闸重刷普通单人码！",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF166534)
                        )
                    }
                    Text(
                        text = "② 若已乘车/出站或人工无法撤销：点击下方「无法取消，从此刻重算」，扣减 1 次并从现在起重新规划未来一年最优方案。",
                        fontSize = 12.sp,
                        color = Color(0xFF475569)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.recordExtraPassSwipe("错刷计次票(无法取消)")
                    showMisPassDialog = false
                }) { Text("无法取消，从此刻重算") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.recordServiceDeskCancellation(
                        nextTrip?.fromStation ?: "站厅服务中心",
                        "错刷计次票后找人工取消进站"
                    )
                    showMisPassDialog = false
                }) { Text("已找人工取消(记台账)") }
            }
        )
    }

    if (showMisNormalDialog) {
        var fareInput by remember { mutableStateOf(profile.fareCommute.toString()) }
        AlertDialog(
            onDismissRequest = { showMisNormalDialog = false },
            title = { Text("误刷普通码 · 急救最优解") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFDCFCE7), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "① 首选 0 损失：若刚进站未乘车，立刻找站厅「服务中心人工窗口」，说明“我刚刷错码进站了，请帮我取消本次进站记录”，撤销后重刷计次票码！",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF166534)
                        )
                    }
                    Text("② 若已乘车/出站无法取消：输入该趟扣费金额，省下的 1 次次票将从此刻起自动重排未来一年最优行程：", fontSize = 12.sp, color = Color(0xFF475569))
                    OutlinedTextField(
                        value = fareInput,
                        onValueChange = { fareInput = it.filter(Char::isDigit) },
                        label = { Text("误刷扣费金额（元）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val f = fareInput.toIntOrNull() ?: profile.fareCommute
                    viewModel.recordAccidentalNormalSwipe(f)
                    showMisNormalDialog = false
                }) { Text("无法取消，从此刻重算") }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.recordServiceDeskCancellation(
                        nextTrip?.fromStation ?: "站厅服务中心",
                        "误刷普通码后找人工取消进站"
                    )
                    showMisNormalDialog = false
                }) { Text("已找人工取消(记台账)") }
            }
        )
    }

    if (showTempTripDialog) {
        var tempFrom by remember { mutableStateOf(nextTrip?.fromStation ?: profile.homeStation.ifBlank { "人民广场" }) }
        var tempTo by remember { mutableStateOf(nextTrip?.toStation ?: profile.workStation.ifBlank { "静安寺" }) }
        var pickingField by remember { mutableStateOf<String?>(null) } // "FROM" | "TO"
        var query by remember { mutableStateOf("") }
        val est = remember(tempFrom, tempTo) { ShanghaiMetroNetwork.estimateFare(tempFrom, tempTo) }

        if (pickingField != null) {
            val matches = remember(query) {
                if (query.isBlank()) ShanghaiMetroNetwork.allStations.take(40)
                else ShanghaiMetroNetwork.allStations.filter { it.contains(query.trim(), ignoreCase = true) }.take(40)
            }
            AlertDialog(
                onDismissRequest = { pickingField = null; query = "" },
                title = { Text(if (pickingField == "FROM") "选择本趟进站起点" else "选择本趟出站终点") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("输入站名搜索（如：静安寺、徐家汇）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Column(
                            modifier = Modifier
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            matches.forEach { st ->
                                Text(
                                    text = st,
                                    fontSize = 15.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (pickingField == "FROM") tempFrom = st else tempTo = st
                                            pickingField = null
                                            query = ""
                                        }
                                        .padding(vertical = 10.dp, horizontal = 4.dp)
                                )
                                HorizontalDivider(color = Color(0xFFF1F5F9))
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { pickingField = null; query = "" }) { Text("返回") } }
            )
        } else {
            AlertDialog(
                onDismissRequest = { showTempTripDialog = false },
                title = { Text("本趟临时改站（实时重算刷码）") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("仅修改下一趟行程的进出站，引擎自动算出票价并判断本趟刷计次票还是切普通码：", fontSize = 12.sp, color = Color(0xFF64748B))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { pickingField = "FROM" }, modifier = Modifier.weight(1f)) {
                                Text("起点：$tempFrom", fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(onClick = { pickingField = "TO" }, modifier = Modifier.weight(1f)) {
                                Text("终点：$tempTo", fontSize = 12.sp, maxLines = 1)
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                val near = com.seansun.shentiejingsuan.metro.ShenTieLocationGuard.queryNearestStationNow(context)
                                if (near != null) {
                                    tempFrom = near.station
                                    viewModel.showToast("已定位：${near.displayLabel}（约 ${near.distanceMeters}m）")
                                } else {
                                    viewModel.showToast("请先在「规则设置」开启定位权限后再一键定位")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("📍 GPS 一键定位当前起点站", fontSize = 12.sp) }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = "预估单程票价：¥${est.fareYuan}（${est.routeSummary}）",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF0F172A)
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        viewModel.setTempTripOverride(tempFrom, tempTo)
                        showTempTripDialog = false
                    }) { Text("应用并重算") }
                },
                dismissButton = {
                    TextButton(onClick = { showTempTripDialog = false }) { Text("取消") }
                }
            )
        }
    }

    if (showTimetableDialog) {
        TimetableDialog(
            initialStation = nextTrip?.fromStation ?: profile.homeStation.ifBlank { "人民广场" },
            onClose = { showTimetableDialog = false }
        )
    }

    if (showExtraTripDialog) {
        var exFrom by remember { mutableStateOf(nextTrip?.fromStation ?: profile.homeStation.ifBlank { "人民广场" }) }
        var exTo by remember { mutableStateOf("静安寺") }
        var pickingEx by remember { mutableStateOf<String?>(null) }
        var exQuery by remember { mutableStateOf("") }
        val preview = remember(exFrom, exTo, profile, tracker) {
            com.seansun.shentiejingsuan.core.UniversalMetroPlanner.previewExtraTrip(
                profile = profile,
                tracker = tracker,
                now = LocalDateTime.now(),
                fromStation = exFrom,
                toStation = exTo
            )
        }

        if (pickingEx != null) {
            val matches = remember(exQuery) {
                if (exQuery.isBlank()) ShanghaiMetroNetwork.allStations.take(40)
                else ShanghaiMetroNetwork.allStations.filter { it.contains(exQuery.trim(), ignoreCase = true) }.take(40)
            }
            AlertDialog(
                onDismissRequest = { pickingEx = null; exQuery = "" },
                title = { Text(if (pickingEx == "FROM") "选择加乘起点站" else "选择加乘终点站") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = exQuery,
                            onValueChange = { exQuery = it },
                            label = { Text("输入站名搜索") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Column(
                            modifier = Modifier
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            matches.forEach { st ->
                                Text(
                                    text = st,
                                    fontSize = 15.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (pickingEx == "FROM") exFrom = st else exTo = st
                                            pickingEx = null
                                            exQuery = ""
                                        }
                                        .padding(vertical = 10.dp, horizontal = 4.dp)
                                )
                                HorizontalDivider(color = Color(0xFFF1F5F9))
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { pickingEx = null; exQuery = "" }) { Text("返回") } }
            )
        } else {
            AlertDialog(
                onDismissRequest = { showExtraTripDialog = false },
                title = { Text("临时加乘一趟 · 最优刷码测算") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("不改动常规通勤计划，单独测算今天临时多坐一趟该刷计次票还是普通码：", fontSize = 12.sp, color = Color(0xFF64748B))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { pickingEx = "FROM" }, modifier = Modifier.weight(1f)) {
                                Text("起点：$exFrom", fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(onClick = { pickingEx = "TO" }, modifier = Modifier.weight(1f)) {
                                Text("终点：$exTo", fontSize = 12.sp, maxLines = 1)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (preview.recommendPass) Color(0xFFDCFCE7) else Color(0xFFDBEAFE),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "官方精确单程票价：¥${preview.fareYuan}（${preview.routeSummary}）",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF0F172A)
                                )
                                Text(
                                    text = preview.advice,
                                    fontSize = 12.sp,
                                    color = if (preview.recommendPass) Color(0xFF166534) else Color(0xFF1E40AF)
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        showExtraTripDialog = false
                        MetroQuickLauncher.launchMetroWithTip(context, profile, nextTrip)
                    }) { Text("去亮码") }
                },
                dismissButton = { TextButton(onClick = { showExtraTripDialog = false }) { Text("关闭") } }
            )
        }
    }
}
