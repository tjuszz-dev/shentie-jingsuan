package com.seansun.shentiejingsuan.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.seansun.shentiejingsuan.MainActivity
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.UniversalMetroPlanner
import com.seansun.shentiejingsuan.data.StoreRepository
import com.seansun.shentiejingsuan.metro.MetroQuickLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime

class ShenTieWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShenTieWidget()
}

class ShenTieQuickWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShenTieQuickWidget()
}

object ShenTieWidgetUpdater {
    suspend fun updateAll(context: Context) {
        runCatching { ShenTieWidget().updateAll(context) }
        runCatching { ShenTieQuickWidget().updateAll(context) }
    }
}

class ShenTieWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = StoreRepository(context.applicationContext)
        val (profile, tracker) = repo.snapshot()
        val now = LocalDateTime.now()
        val res = UniversalMetroPlanner.calculate(profile, tracker, LocalDate.now())
        val nextTrip = res.trips.firstOrNull {
            !LocalDateTime.of(it.date, it.time).isBefore(now.minusMinutes(20))
        } ?: res.trips.firstOrNull()

        val passTitle = if (tracker.hasActivePass && tracker.activePass != null) {
            val p = tracker.activePass
            "次票剩 ${p.remainingRides}/${p.tierRides} 次 (${p.expiryDate.takeLast(5)}到期)"
        } else {
            res.headlineAdvice
        }

        val routeLine = nextTrip?.let { "${it.time} ${it.fromStation} → ${it.toStation}" } ?: "点击打开申铁精算"
        val usePass = nextTrip?.payChoice == PayChoice.PASS
        val badge = nextTrip?.let {
            if (usePass) profile.passChannel.passBadge else profile.passChannel.qrBadge
        } ?: "—"

        provideContent {
            GlanceTheme {
                WidgetBody(
                    passTitle = passTitle,
                    routeLine = routeLine,
                    badge = badge,
                    usePass = usePass,
                    hasActivePass = tracker.hasActivePass
                )
            }
        }
    }

    @Composable
    private fun WidgetBody(
        passTitle: String,
        routeLine: String,
        badge: String,
        usePass: Boolean,
        hasActivePass: Boolean
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(ColorProvider(Color(0xFFF8FAFC)))
                .cornerRadius(16.dp)
                .padding(12.dp)
                .clickable(actionStartActivity<MainActivity>())
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = "申铁精算",
                        style = TextStyle(color = ColorProvider(Color(0xFF1D4ED8)), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = passTitle,
                        style = TextStyle(color = ColorProvider(Color(0xFF0F172A)), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    )
                }
                if (hasActivePass) {
                    Text(
                        text = "扣1次",
                        modifier = GlanceModifier
                            .background(ColorProvider(Color(0xFF334155)))
                            .cornerRadius(8.dp)
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .clickable(actionRunCallback<WidgetDeductPassAction>()),
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    )
                    Spacer(GlanceModifier.width(5.dp))
                }
                Text(
                    text = "亮大都会码",
                    modifier = GlanceModifier
                        .background(ColorProvider(Color(0xFF1D4ED8)))
                        .cornerRadius(8.dp)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .clickable(actionRunCallback<WidgetLaunchMetroAction>()),
                    style = TextStyle(color = ColorProvider(Color.White), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                )
            }
            Spacer(GlanceModifier.height(8.dp))
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(ColorProvider(if (usePass) Color(0xFFDCFCE7) else Color(0xFFDBEAFE)))
                    .cornerRadius(10.dp)
                    .padding(8.dp)
                    .clickable(actionRunCallback<WidgetLaunchMetroAction>())
            ) {
                Text(
                    text = "下一趟：$routeLine",
                    style = TextStyle(color = ColorProvider(Color(0xFF334155)), fontSize = 12.sp)
                )
                Text(
                    text = "请刷：$badge",
                    style = TextStyle(
                        color = ColorProvider(if (usePass) Color(0xFF166534) else Color(0xFF1E40AF)),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }
    }
}

class ShenTieQuickWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = StoreRepository(context.applicationContext)
        val (profile, tracker) = repo.snapshot()
        val now = LocalDateTime.now()
        val res = UniversalMetroPlanner.calculate(profile, tracker, LocalDate.now())
        val nextTrip = res.trips.firstOrNull {
            !LocalDateTime.of(it.date, it.time).isBefore(now.minusMinutes(20))
        } ?: res.trips.firstOrNull()

        val usePass = nextTrip?.payChoice == PayChoice.PASS
        val route = nextTrip?.let { "${it.fromStation}→${it.toStation}" } ?: "上海地铁通勤"
        val title = if (usePass) "刷：计次票码" else "切：普通单人码"
        val sub = if (tracker.hasActivePass && tracker.activePass != null) {
            "剩余 ${tracker.activePass.remainingRides} 次"
        } else {
            "单程 ${nextTrip?.fareYuan ?: profile.fareCommute} 元"
        }

        provideContent {
            GlanceTheme {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(ColorProvider(if (usePass) Color(0xFF065F46) else Color(0xFF1E3A8A)))
                        .cornerRadius(18.dp)
                        .padding(10.dp)
                        .clickable(actionRunCallback<WidgetLaunchMetroAction>()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(route, style = TextStyle(color = ColorProvider(Color(0xFFCBD5E1)), fontSize = 11.sp))
                    Spacer(GlanceModifier.height(4.dp))
                    Text(title, style = TextStyle(color = ColorProvider(Color.White), fontSize = 16.sp, fontWeight = FontWeight.Bold))
                    Text(sub, style = TextStyle(color = ColorProvider(Color(0xFFE2E8F0)), fontSize = 11.sp))
                    Spacer(GlanceModifier.height(8.dp))
                    Text(
                        text = "⚡ 点此亮码进站",
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(ColorProvider(Color.White))
                            .cornerRadius(10.dp)
                            .padding(vertical = 5.dp, horizontal = 6.dp),
                        style = TextStyle(color = ColorProvider(Color(0xFF0F172A)), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

class WidgetDeductPassAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val repo = StoreRepository(context.applicationContext)
        repo.recordExtraPassSwipe("桌面小组件快捷扣次")
        ShenTieWidgetUpdater.updateAll(context.applicationContext)
    }
}

class WidgetLaunchMetroAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val repo = StoreRepository(context.applicationContext)
        val (prof, trk) = repo.snapshot()
        val now = LocalDateTime.now()
        val res = UniversalMetroPlanner.calculate(prof, trk, LocalDate.now())
        val next = res.trips.firstOrNull {
            !LocalDateTime.of(it.date, it.time).isBefore(now.minusMinutes(20))
        } ?: res.trips.firstOrNull()
        withContext(Dispatchers.Main) {
            MetroQuickLauncher.launchMetroWithTip(context.applicationContext, prof, next)
        }
    }
}
