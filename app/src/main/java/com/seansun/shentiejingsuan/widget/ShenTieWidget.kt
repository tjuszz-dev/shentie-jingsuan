package com.seansun.shentiejingsuan.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.widget.RemoteViews
import com.seansun.shentiejingsuan.MainActivity
import com.seansun.shentiejingsuan.R
import com.seansun.shentiejingsuan.core.PassChannel
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.UniversalMetroPlanner
import com.seansun.shentiejingsuan.data.StoreRepository
import com.seansun.shentiejingsuan.metro.QuickLaunchActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private const val ACTION_WIDGET_DEDUCT_PASS = "com.seansun.shentiejingsuan.WIDGET_DEDUCT_PASS"

object ShenTieWidgetUpdater {
    suspend fun updateAll(context: Context) {
        val appCtx = context.applicationContext
        val repo = StoreRepository(appCtx)
        val (profile, tracker) = repo.snapshot()
        val now = LocalDateTime.now()
        val res = UniversalMetroPlanner.calculate(profile, tracker, now)
        val next = res.trips.firstOrNull()

        val activePass = if (tracker.hasActivePass) tracker.activePass else null
        val passHalf = activePass?.effectiveHalfRides ?: 0
        val passTier = activePass?.tierRides ?: 45
        val passDisplay = activePass?.displayRemaining ?: "—"
        val isPass = next?.payChoice == PayChoice.PASS

        val routeText = next?.let {
            "${it.date.format(DateTimeFormatter.ofPattern("MM/dd"))} ${it.time}  ${it.fromStation} → ${it.toStation}"
        } ?: "点击打开申铁精算"
        val shortRoute = next?.let { "${it.fromStation}→${it.toStation}" } ?: "上海地铁通勤"
        val modeMain = when {
            next == null -> "设置通勤路线"
            isPass -> "计次票码"
            else -> "普通码 · ¥${next.fareYuan}"
        }

        val daysLeftPill = activePass?.let { p ->
            val dLeft = ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(p.expiryDate)).coerceAtLeast(0)
            if (p.isHalfRideInTransit) "乘车中" else "剩${dLeft}天"
        } ?: "¥${next?.fareYuan ?: profile.fareCommute}"

        val passPillText = activePass?.let { p ->
            "余 ${p.displayRemaining}/${p.tierRides} 次"
        } ?: "未录次票"

        val subPillText = activePass?.let { p ->
            val expShort = p.expiryDate.takeLast(5)
            if (p.isHalfRideInTransit) "进站乘车中" else "${expShort}到期"
        } ?: (if (res.recommendPass) "省¥${"%.0f".format(res.totalSavedYuan)}" else "普通码更省")

        val mgr = AppWidgetManager.getInstance(appCtx)

        val wideIds = mgr.getAppWidgetIds(ComponentName(appCtx, ShenTieWidgetReceiver::class.java))
        if (wideIds.isNotEmpty()) {
            val rv = buildWideRemoteViews(
                context = appCtx,
                routeText = routeText,
                modeMain = modeMain,
                passPill = passPillText,
                subPill = subPillText,
                hasPass = activePass != null,
                isPass = isPass
            )
            wideIds.forEach { id -> mgr.updateAppWidget(id, rv) }
        }

        val smallIds = mgr.getAppWidgetIds(ComponentName(appCtx, ShenTieQuickWidgetReceiver::class.java))
        if (smallIds.isNotEmpty()) {
            val ringBmp = renderSquareProgressRing(
                halfRides = passHalf,
                tierRides = passTier,
                centerText = if (activePass != null) passDisplay else "¥${next?.fareYuan ?: profile.fareCommute}",
                isPass = isPass
            )
            val rv = buildSmallRemoteViews(
                context = appCtx,
                shortRoute = shortRoute,
                modeMain = modeMain,
                statusPill = daysLeftPill,
                ringBitmap = ringBmp,
                isPass = isPass,
                launchBtnText = when (profile.passChannel) {
                    PassChannel.SH_TRANSIT_CARD -> "打开交通卡"
                    PassChannel.SUISHENXING -> "打开随申行"
                    else -> "打开大都会"
                }
            )
            smallIds.forEach { id -> mgr.updateAppWidget(id, rv) }
        }
    }

    private fun buildWideRemoteViews(
        context: Context,
        routeText: String,
        modeMain: String,
        passPill: String,
        subPill: String,
        hasPass: Boolean,
        isPass: Boolean
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_wide_shentie)
        rv.setInt(
            R.id.wide_root,
            "setBackgroundResource",
            if (isPass) R.drawable.bg_widget_card_pass else R.drawable.bg_widget_card_qr
        )
        rv.setInt(
            R.id.hotspot_launch_metro,
            "setBackgroundResource",
            if (isPass) R.drawable.bg_widget_btn_emerald else R.drawable.bg_widget_btn_blue
        )
        rv.setTextViewText(R.id.wide_route_text, routeText)
        rv.setTextViewText(R.id.wide_mode_text, modeMain)
        rv.setTextViewText(R.id.wide_pass_pill, passPill)
        rv.setTextColor(
            R.id.wide_pass_pill,
            if (isPass) Color.parseColor("#6EE7B7") else Color.parseColor("#93C5FD")
        )
        rv.setTextViewText(R.id.wide_sub_pill, subPill)
        rv.setTextViewText(R.id.hotspot_deduct_pass, if (hasPass) "扣 1 次" else "录入次票")

        val openAppPi = PendingIntent.getActivity(
            context,
            401,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val launchMetroPi = PendingIntent.getActivity(
            context,
            402,
            Intent(context, QuickLaunchActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val deductPi = if (hasPass) {
            PendingIntent.getBroadcast(
                context,
                403,
                Intent(context, ShenTieWidgetReceiver::class.java).apply { action = ACTION_WIDGET_DEDUCT_PASS },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            openAppPi
        }

        rv.setOnClickPendingIntent(R.id.hotspot_open_app, openAppPi)
        rv.setOnClickPendingIntent(R.id.hotspot_launch_metro, launchMetroPi)
        rv.setOnClickPendingIntent(R.id.hotspot_deduct_pass, deductPi)
        return rv
    }

    private fun buildSmallRemoteViews(
        context: Context,
        shortRoute: String,
        modeMain: String,
        statusPill: String,
        ringBitmap: Bitmap,
        isPass: Boolean,
        launchBtnText: String
    ): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_small_shentie)
        rv.setInt(
            R.id.small_root,
            "setBackgroundResource",
            if (isPass) R.drawable.bg_widget_card_pass else R.drawable.bg_widget_card_qr
        )
        rv.setImageViewBitmap(R.id.small_ring_img, ringBitmap)
        rv.setTextViewText(R.id.small_status_pill, statusPill)
        rv.setTextViewText(R.id.small_route_text, shortRoute)
        rv.setTextViewText(R.id.small_mode_text, modeMain)
        rv.setTextViewText(R.id.small_hotspot_metro, launchBtnText)

        val openAppPi = PendingIntent.getActivity(
            context,
            404,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val launchMetroPi = PendingIntent.getActivity(
            context,
            405,
            Intent(context, QuickLaunchActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        rv.setOnClickPendingIntent(R.id.small_hotspot_app, openAppPi)
        rv.setOnClickPendingIntent(R.id.small_hotspot_metro, launchMetroPi)
        return rv
    }

    /**
     * 1:1 等比正圆余次进度环（放在 fitCenter ImageView 中，绝不拉伸变形）
     */
    private fun renderSquareProgressRing(
        halfRides: Int,
        tierRides: Int,
        centerText: String,
        isPass: Boolean
    ): Bitmap {
        val s = 160
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF(14f, 14f, s - 14f, s - 14f)

        p.style = Paint.Style.STROKE
        p.strokeWidth = 15f
        p.strokeCap = Paint.Cap.ROUND
        p.color = Color.argb(50, 255, 255, 255)
        c.drawArc(rect, 0f, 360f, false, p)

        p.color = if (isPass) Color.parseColor("#34D399") else Color.parseColor("#60A5FA")
        val sweep = (halfRides.toFloat() / (tierRides.coerceAtLeast(1) * 2)).coerceIn(0f, 1f) * 360f
        c.drawArc(rect, -90f, if (halfRides > 0) sweep else 360f, false, p)

        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        p.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        p.textSize = if (centerText.length >= 4) 38f else 50f
        p.textAlign = Paint.Align.CENTER
        val fm = p.fontMetrics
        val cy = s / 2f - (fm.ascent + fm.descent) / 2f
        c.drawText(centerText, s / 2f, cy, p)
        return bmp
    }
}

class ShenTieWidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        triggerRefresh(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        triggerRefresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_DEDUCT_PASS) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val repo = StoreRepository(context.applicationContext)
                    repo.consumeOnePassRide("桌面小组件快捷扣次")
                    ShenTieWidgetUpdater.updateAll(context.applicationContext)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    private fun triggerRefresh(context: Context) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ShenTieWidgetUpdater.updateAll(context)
            } finally {
                pending.finish()
            }
        }
    }
}

class ShenTieQuickWidgetReceiver : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        triggerRefresh(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        triggerRefresh(context)
    }

    private fun triggerRefresh(context: Context) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ShenTieWidgetUpdater.updateAll(context)
            } finally {
                pending.finish()
            }
        }
    }
}
