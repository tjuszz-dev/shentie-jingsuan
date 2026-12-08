package com.seansun.shentiejingsuan.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.seansun.shentiejingsuan.BuildConfig
import com.seansun.shentiejingsuan.core.PassChannel
import com.seansun.shentiejingsuan.metro.MetroQuickLauncher
import com.seansun.shentiejingsuan.metro.ShenTieLocationGuard
import com.seansun.shentiejingsuan.metro.ShenTieScreenSyncService
import com.seansun.shentiejingsuan.metro.WidgetPinHelper
import com.seansun.shentiejingsuan.ui.AppUiState
import com.seansun.shentiejingsuan.ui.AppViewModel

const val LEGAL_PRIVACY_TEXT = """《申铁精算隐私政策》
更新与生效日期：2026年11月28日

我们深知个人信息对您的重要性，并严格遵守《中华人民共和国个人信息保护法》及移动应用商店安全合规规范。

一、我们如何收集与使用信息
1. 本应用（「申铁精算」）是一款纯离线单机运行的轨道交通出行费用测算与计次票记录工具。
2. 本应用不申请互联网访问权限（无 INTERNET 权限），无账号注册、无云端服务器、未接入任何第三方广告或统计 SDK。
3. 本应用不会收集、读取或上传您的姓名、手机号码、地理位置、通讯录、相册、设备唯一标识符（IMEI/OAID/Android ID）或应用安装列表。
4. 您在应用内输入的通勤站点、单程票价、作息偏好及计次票余次数据，100% 仅保存在您手机本地应用专属存储目录中。

二、设备权限调用说明
1. 通知权限（POST_NOTIFICATIONS）与精确闹钟（SCHEDULE_EXACT_ALARM）：仅在您于「规则设置」页主动打开「进站前乘车刷码提醒」开关时申请，用于在上下班进站前弹出刷码方式提示。若您拒绝授权，完全不影响费用精算、跟票纠偏等全部核心功能的使用。
2. 通知使用权（BIND_NOTIFICATION_LISTENER_SERVICE，默认关闭）：仅在您主动前往系统设置开启「大都会出站通知自动扣次」时，用于在本地匹配 Metro 大都会出站通知中的剩余次数并自动扣减，绝不读取、存储或上传任何无关聊天或私人通知内容。
3. 开机广播（RECEIVE_BOOT_COMPLETED）：仅用于在您已开启本地乘车提醒的前提下，手机重启后自动恢复本地闹钟。

三、数据管理与彻底删除
您可随时在「规则设置」页面点击「清除全部本地数据」，一键删除保存在设备本地的所有设置与跟票记录；卸载本应用亦会由系统彻底清除所有本地数据。

四、联系我们
如您对本隐私政策有任何疑问或建议，可通过应用商店开发者反馈邮箱（tjuszz@gmail.com）与开发者联系。"""

const val LEGAL_TERMS_TEXT = """《申铁精算用户服务协议》
生效日期：2026年11月28日

1. 服务性质与免责声明
「申铁精算」为独立个人开发者编写的便民费用测算工具，非上海申通地铁集团有限公司或任何官方票务平台出品。

2. 票价与规则说明
应用内的里程估算、阶梯票价、满额九折及轨道交通计次票（35/45/60/90次）测算结果，均基于公开的上海市轨道交通票价与优惠政策进行数学推演，仅供个人出行预算参考。实际进出站扣费金额、计次票激活期限（购后7日内手动激活）及有效期限（激活当日及之后30个自然日）请以官方闸机及「Metro大都会」「云闪付」等官方 App 实时显示为准。

3. 知识产权与使用规范
本应用仅供个人非商业出行规划参考使用。"""

@Composable
fun AboutComplianceScreen(state: AppUiState, viewModel: AppViewModel) {
    val profile = state.profile
    val context = LocalContext.current

    var amInput by remember(profile.commuteAmTime) { mutableStateOf(profile.commuteAmTime) }
    var pmInput by remember(profile.commutePmTime) { mutableStateOf(profile.commutePmTime) }
    var showPermExplainDialog by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }
    var docModal by remember { mutableStateOf<Pair<String, String>?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.updateProfile("已开启进站前刷码提醒") { it.copy(remindersEnabled = true) }
        } else {
            viewModel.showToast("未授予通知权限，提醒未开启（不影响精算使用）")
        }
    }

    val locLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val ok = res[Manifest.permission.ACCESS_FINE_LOCATION] == true || res[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (ok) {
            ShenTieLocationGuard.ensureMonitoring(context)
            viewModel.updateProfile("已开启地铁站 GPS 靠近提醒") { it.copy(locationReminderEnabled = true) }
        } else {
            viewModel.showToast("未授予定位权限，可在临时改站手动选站")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 乘车准点提醒（严格遵循小米商店“申请权限前同步告知目的”规范）
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("进站前刷码与续票本地提醒", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("在上下班时间弹出本趟应刷计次票还是普通码，防止忘切码误刷", fontSize = 12.sp, color = Color(0xFF64748B))
                        }
                        Switch(
                            checked = profile.remindersEnabled,
                            onCheckedChange = { wantEnable ->
                                if (!wantEnable) {
                                    viewModel.updateProfile("已关闭乘车提醒") { it.copy(remindersEnabled = false) }
                                } else {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        showPermExplainDialog = true
                                    } else {
                                        viewModel.updateProfile("已开启乘车提醒") { it.copy(remindersEnabled = true) }
                                    }
                                }
                            }
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = amInput,
                            onValueChange = { amInput = it },
                            label = { Text("早通勤时间 (HH:mm)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = pmInput,
                            onValueChange = { pmInput = it },
                            label = { Text("晚通勤时间 (HH:mm)") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (amInput.matches(Regex("\\d{2}:\\d{2}")) && pmInput.matches(Regex("\\d{2}:\\d{2}"))) {
                                viewModel.updateProfile("通勤时间已更新") {
                                    it.copy(commuteAmTime = amInput, commutePmTime = pmInput)
                                }
                            } else {
                                viewModel.showToast("时间格式应为 HH:mm，如 08:00")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("保存通勤提醒时间") }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text("默认亮码 App 切换（仅拉起所选应用）", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = profile.passChannel == PassChannel.METRO_DADUHUI || profile.passChannel == PassChannel.UNIONPAY_NFC,
                            onClick = {
                                viewModel.updateProfile("默认亮码已切换为 Metro 大都会") {
                                    it.copy(passChannel = PassChannel.METRO_DADUHUI)
                                }
                            },
                            label = { Text("大都会", fontSize = 12.sp) }
                        )
                        FilterChip(
                            selected = profile.passChannel == PassChannel.SH_TRANSIT_CARD,
                            onClick = {
                                viewModel.updateProfile("默认亮码已切换为上海交通卡") {
                                    it.copy(passChannel = PassChannel.SH_TRANSIT_CARD)
                                }
                            },
                            label = { Text("上海交通卡", fontSize = 12.sp) }
                        )
                        FilterChip(
                            selected = profile.passChannel == PassChannel.SUISHENXING,
                            onClick = {
                                viewModel.updateProfile("默认亮码已切换为随申行") {
                                    it.copy(passChannel = PassChannel.SUISHENXING)
                                }
                            },
                            label = { Text("随申行", fontSize = 12.sp) }
                        )
                    }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("灵动岛 / 实时刷码胶囊", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("在状态栏/超级岛/锁屏常驻显示「计次票·余XX / 普通码·¥X」，点一下直达亮码（零无障碍、零悬浮窗）", fontSize = 12.sp, color = Color(0xFF64748B))
                        }
                        Switch(
                            checked = profile.liveIslandEnabled,
                            onCheckedChange = { want ->
                                if (!want) {
                                    viewModel.updateProfile("已关闭实时刷码胶囊") { it.copy(liveIslandEnabled = false) }
                                } else {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        viewModel.updateProfile("已开启灵动岛 / 实时刷码胶囊") { it.copy(liveIslandEnabled = true) }
                                    }
                                }
                            }
                        )
                    }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text("自动跟票、防错码与定位围栏（强力功能）", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    val a11yOn = ShenTieScreenSyncService.isEnabled(context)
                    FilledTonalButton(
                        onClick = { ShenTieScreenSyncService.openAccessibilitySettings(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (a11yOn) "✅ 无障碍读屏防错码 + 同屏胶囊：已开启（点此管理）" else "⚡ 前往开启「无障碍读屏防错码 + 同屏胶囊」", fontSize = 12.sp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("乘车页顶部同屏领航胶囊（对码绿/错码红）", fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = profile.rideHudOverlayEnabled,
                            onCheckedChange = { v -> viewModel.updateProfile { it.copy(rideHudOverlayEnabled = v) } }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("亮错码立即震动警告", fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = profile.wrongCodeVibrateAlert,
                            onCheckedChange = { v -> viewModel.updateProfile { it.copy(wrongCodeVibrateAlert = v) } }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("靠近地铁站 GPS 自动提醒刷码", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text("纯离线全上海地铁站坐标，进闸前自动提醒本趟刷次票还是普通码", fontSize = 11.sp, color = Color(0xFF64748B))
                        }
                        Switch(
                            checked = profile.locationReminderEnabled && ShenTieLocationGuard.hasLocationPermission(context),
                            onCheckedChange = { want ->
                                if (!want) {
                                    viewModel.updateProfile("已关闭地铁站靠近提醒") { it.copy(locationReminderEnabled = false) }
                                } else if (!ShenTieLocationGuard.hasLocationPermission(context)) {
                                    locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                                } else {
                                    ShenTieLocationGuard.ensureMonitoring(context)
                                    viewModel.updateProfile("已开启地铁站靠近提醒") { it.copy(locationReminderEnabled = true) }
                                }
                            }
                        )
                    }
                    Text(
                        text = "可选同时开启通知监听作为双保险，收到大都会/交通卡/随申行出站通知自动核销：",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )
                    OutlinedButton(
                        onClick = { MetroQuickLauncher.openNotifListenerSettings(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val on = MetroQuickLauncher.isNotifSyncEnabled(context)
                        Text(if (on) "大都会通知自动同步：已开启（点此管理）" else "前往开启「大都会通知自动同步」")
                    }
                    state.tracker.lastMetroSyncSummary?.let { lastSync ->
                        Text("最近同步状态：$lastSync", fontSize = 11.sp, color = Color(0xFF0F766E))
                    }
                    if (state.tracker.capturedMetroNotifications.isNotEmpty()) {
                        Text("最近捕获的大都会通知（仅本地诊断）：", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF475569))
                        state.tracker.capturedMetroNotifications.take(3).forEach { log ->
                            Text("• ${log.time} ${log.impactNote.take(80)}", fontSize = 11.sp, color = Color(0xFF64748B))
                        }
                    }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text("桌面小组件与负一屏添加", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        text = "提示：下方按钮会直接钉到【主桌面】；若要放到小米【负一屏】，请右滑进负一屏 → 点右上角「+」→ 滑到最底部点「支持安卓小部件」→ 选择「申铁精算」即可。",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { WidgetPinHelper.requestPinSmallWidget(context) },
                            modifier = Modifier.weight(1f)
                        ) { Text("主桌面 2×2 环", fontSize = 12.sp) }
                        FilledTonalButton(
                            onClick = { WidgetPinHelper.requestPinWideWidget(context) },
                            modifier = Modifier.weight(1f)
                        ) { Text("主桌面 4×2 卡", fontSize = 12.sp) }
                    }
                    OutlinedButton(
                        onClick = { WidgetPinHelper.openXiaomiPermissionEditor(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("小米 / 澎湃 OS：前往开启「桌面快捷方式」权限", fontSize = 12.sp) }
                }
            }
        }

        // 2. 上海地铁新票价与计次票规则速查表
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("上海地铁新票价与优惠政策速查", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("• 里程阶梯价：0~4km 3元；4~8km 4元；8~12km 5元；12~16km 6元；16~23km 7元；23~30km 8元；30~40km 9元；40~50km 10元；50km以上每15km+1元。", fontSize = 12.sp, color = Color(0xFF334155))
                    Text("• 普通刷码满额优惠：同一支付渠道每自然月累计满 90 元后，超出部分享 9 折（次月重新累计）。", fontSize = 12.sp, color = Color(0xFF334155))
                    Text("• 轨道交通计次票四档：\n  - 35次票：190元（约5.43元/次）\n  - 45次票：210元（约4.67元/次）\n  - 60次票：270元（约4.50元/次）\n  - 90次票：390元（约4.33元/次）", fontSize = 12.sp, color = Color(0xFF334155))
                    Text("• 激活与限购：同一身份证限持 1 份，购后 7 个自然日内须手动激活（逾期未激活自动退款），激活当日及之后 30 个自然日内有效，不与满额九折或公交换乘优惠叠加。", fontSize = 12.sp, color = Color(0xFF334155))
                }
            }
        }

        // 3. 隐私合规、免责声明与数据清除
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("关于与隐私合规（纯离线零联网）", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        text = "版本 v${BuildConfig.VERSION_NAME} · 独立便民测算工具（非上海地铁官方应用，实际票款与有效期以官方 App 显示为准）。",
                        fontSize = 12.sp,
                        color = Color(0xFF64748B)
                    )
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { docModal = "隐私政策" to LEGAL_PRIVACY_TEXT },
                            modifier = Modifier.weight(1f)
                        ) { Text("查看《隐私政策》", fontSize = 12.sp) }

                        OutlinedButton(
                            onClick = { docModal = "用户服务协议" to LEGAL_TERMS_TEXT },
                            modifier = Modifier.weight(1f)
                        ) { Text("《用户服务协议》", fontSize = 12.sp) }
                    }
                    Button(
                        onClick = { showWipeConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("清除全部本地数据并重置") }
                }
            }
        }
    }

    if (showPermExplainDialog) {
        AlertDialog(
            onDismissRequest = { showPermExplainDialog = false },
            title = { Text("通知权限使用说明") },
            text = {
                Text("为在上下班进站前准时向您推送「本趟推荐刷计次票还是普通乘车码」提醒，申铁精算需要申请【发送通知】权限。若您拒绝，仅无法收到弹窗提醒，不影响所有费用精算功能。")
            },
            confirmButton = {
                Button(onClick = {
                    showPermExplainDialog = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }) { Text("继续授权") }
            },
            dismissButton = {
                TextButton(onClick = { showPermExplainDialog = false }) { Text("暂不开启") }
            }
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text("确认清除全部本地数据？") },
            text = { Text("将删除本地保存的路线设置、计次票余次和全部纠偏记录，并回到首次启动状态。") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.wipeAllUserData()
                        showWipeConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) { Text("确认清除") }
            },
            dismissButton = { TextButton(onClick = { showWipeConfirm = false }) { Text("取消") } }
        )
    }

    docModal?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { docModal = null },
            title = { Text(title, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.height(350.dp).verticalScroll(rememberScrollState())) {
                    Text(body, fontSize = 13.sp, lineHeight = 20.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { docModal = null }) { Text("关闭") }
            }
        )
    }
}
