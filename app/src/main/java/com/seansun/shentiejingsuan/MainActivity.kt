package com.seansun.shentiejingsuan

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.delay
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.seansun.shentiejingsuan.metro.MetroQuickLauncher
import com.seansun.shentiejingsuan.ui.AppViewModel
import com.seansun.shentiejingsuan.ui.screens.AboutComplianceScreen
import com.seansun.shentiejingsuan.ui.screens.CalculatorScreen
import com.seansun.shentiejingsuan.ui.screens.LEGAL_PRIVACY_TEXT
import com.seansun.shentiejingsuan.ui.screens.LEGAL_TERMS_TEXT
import com.seansun.shentiejingsuan.ui.screens.ScheduleTabScreen
import com.seansun.shentiejingsuan.ui.screens.TrackerScreen

private val ShenTieColors = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0F766E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF134E4A),
    tertiary = Color(0xFFD97706),
    background = Color(0xFFF8FAFC),
    surface = Color.White
)

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MetroQuickLauncher.ensureNotificationListenerRebound(applicationContext)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = ShenTieColors) {
                ShenTieRoot(
                    viewModel = viewModel,
                    onExitApp = { finish() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShenTieRoot(viewModel: AppViewModel, onExitApp: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()
    val undoEvent by viewModel.undoEvent.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toast) {
        toast?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearToast()
        }
    }

    LaunchedEffect(undoEvent?.id) {
        val ev = undoEvent ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        val dismissJob = launch {
            delay(3500)
            snackbarHostState.currentSnackbarData?.dismiss()
        }
        val res = snackbarHostState.showSnackbar(
            message = ev.label,
            actionLabel = "撤销",
            duration = SnackbarDuration.Indefinite
        )
        dismissJob.cancel()
        if (res == SnackbarResult.ActionPerformed) viewModel.performUndo()
        else viewModel.dismissUndo()
    }

    if (state.isLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    // 小米应用商店合规红线：首次启动必须先展示用户协议与隐私政策弹窗，未同意前不收集信息、点不同意直接退出
    if (!state.profile.privacyAccepted) {
        PrivacyConsentDialog(
            onAccept = { viewModel.acceptPrivacy() },
            onDecline = onExitApp
        )
        return
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var mountedTabs by remember { mutableStateOf(setOf(0)) }

    // 启动首帧只渲染第 1 页，稳定后分帧预热其余 3 页；非当前页跳过测量/绘制/触摸（0 GPU 开销），秒开且切 Tab 零卡顿
    LaunchedEffect(Unit) {
        delay(220)
        mountedTabs = mountedTabs + 1
        delay(150)
        mountedTabs = mountedTabs + 2
        delay(150)
        mountedTabs = mountedTabs + 3
    }

    val titles = listOf("申铁精算 · 方案测算", "跟票与错刷纠偏", "购票排期与日历", "新规与隐私合规")

    Scaffold(
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = Color(0xFF0F172A),
                    contentColor = Color.White,
                    actionColor = Color(0xFF34D399)
                )
            }
        },
        topBar = {
            TopAppBar(
                title = { Text(titles[tab], fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = Color.White
                )
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { mountedTabs = mountedTabs + 0; tab = 0 },
                    icon = { Icon(Icons.Default.Calculate, contentDescription = "精算") },
                    label = { Text("精算") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { mountedTabs = mountedTabs + 1; tab = 1 },
                    icon = { Icon(Icons.Default.ConfirmationNumber, contentDescription = "跟票") },
                    label = { Text("跟票纠偏") }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { mountedTabs = mountedTabs + 2; tab = 2 },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "排期") },
                    label = { Text("排期") }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { mountedTabs = mountedTabs + 3; tab = 3 },
                    icon = { Icon(Icons.Default.Info, contentDescription = "规则") },
                    label = { Text("规则设置") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            KeepAliveTabSlot(active = tab == 0, mounted = 0 in mountedTabs) {
                CalculatorScreen(
                    state = state,
                    viewModel = viewModel,
                    onJumpToTracker = { mountedTabs = mountedTabs + 1; tab = 1 }
                )
            }
            KeepAliveTabSlot(active = tab == 1, mounted = 1 in mountedTabs) {
                TrackerScreen(state = state, viewModel = viewModel)
            }
            KeepAliveTabSlot(active = tab == 2, mounted = 2 in mountedTabs) {
                ScheduleTabScreen(state = state, viewModel = viewModel)
            }
            KeepAliveTabSlot(active = tab == 3, mounted = 3 in mountedTabs) {
                AboutComplianceScreen(state = state, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun KeepAliveTabSlot(
    active: Boolean,
    mounted: Boolean,
    content: @Composable () -> Unit
) {
    if (!mounted && !active) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                if (!active) {
                    layout(0, 0) {}
                } else {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        placeable.place(0, 0)
                    }
                }
            }
    ) {
        content()
    }
}

@Composable
private fun PrivacyConsentDialog(onAccept: () -> Unit, onDecline: () -> Unit) {
    var viewingDoc by remember { mutableStateOf<Pair<String, String>?>(null) }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("欢迎使用申铁精算", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "在使用本应用前，请您仔细阅读并充分理解《用户服务协议》与《隐私政策》。",
                        fontSize = 14.sp
                    )
                    Text(
                        text = "• 纯本地离线计算：本应用不申请联网权限，无账号登录，不上传、不收集您的姓名、手机号、定位或设备标识。\n" +
                            "• 数据本地存储：您设置的通勤站点、计次票余次仅保存在您的手机本地，您可随时在「规则设置」中一键彻底清除。\n" +
                            "• 最小化权限：仅在您主动开启乘车提醒时申请通知权限，拒绝授权不影响精算功能使用。",
                        fontSize = 13.sp,
                        color = Color(0xFF334155)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "《隐私政策》",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { viewingDoc = "隐私政策" to LEGAL_PRIVACY_TEXT }
                        )
                        Text(
                            text = "《用户服务协议》",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { viewingDoc = "用户服务协议" to LEGAL_TERMS_TEXT }
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = onAccept) { Text("同意并继续") }
            },
            dismissButton = {
                OutlinedButton(onClick = onDecline) { Text("不同意并退出") }
            }
        )
    }

    viewingDoc?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { viewingDoc = null },
            title = { Text(title, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.height(340.dp).verticalScroll(rememberScrollState())) {
                    Text(body, fontSize = 13.sp, lineHeight = 20.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { viewingDoc = null }) { Text("我已阅读") }
            }
        )
    }
}
