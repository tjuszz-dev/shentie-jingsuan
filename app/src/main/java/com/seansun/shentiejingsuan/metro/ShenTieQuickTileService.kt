package com.seansun.shentiejingsuan.metro

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.seansun.shentiejingsuan.MainActivity
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.UniversalMetroPlanner
import com.seansun.shentiejingsuan.data.StoreRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/**
 * 系统控制中心下拉快捷磁贴：实时显示「计次票·余XX / 普通码·¥X」，点一下直接折叠控制中心并打开 Metro 大都会亮码！
 */
class ShenTieQuickTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val repo = StoreRepository(applicationContext)
            val (profile, tracker) = repo.snapshot()
            val res = UniversalMetroPlanner.calculate(profile, tracker, LocalDateTime.now())
            val nextTrip = res.trips.firstOrNull()

            withContext(Dispatchers.Main) {
                nextTrip?.let { trip ->
                    val tip = if (trip.payChoice == PayChoice.PASS) {
                        "🟢 本趟请刷：${profile.passChannel.passBadge}（后剩 ${trip.passRemainingAfter ?: "-"} 次）"
                    } else {
                        "🔵 本趟请切回：${profile.passChannel.qrBadge}（¥${trip.fareYuan}）"
                    }
                    Toast.makeText(applicationContext, tip, Toast.LENGTH_LONG).show()
                }

                val targetIntent = resolveMetroLaunchIntent()
                    ?: Intent(applicationContext, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    }
                launchAndCollapseCompat(targetIntent)
            }
        }
    }

    private fun resolveMetroLaunchIntent(): Intent? {
        val pm = packageManager
        for (pkg in MetroQuickLauncher.METRO_PACKAGES) {
            val launch = pm.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                return launch
            }
        }
        return null
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchAndCollapseCompat(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                2010,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        scope.launch {
            MetroQuickLauncher.ensureNotificationListenerRebound(applicationContext)
            val repo = StoreRepository(applicationContext)
            val (profile, tracker) = repo.snapshot()
            val res = UniversalMetroPlanner.calculate(profile, tracker, LocalDateTime.now())
            val next = res.trips.firstOrNull()
            val active = if (tracker.hasActivePass) tracker.activePass else null
            val disp = active?.displayRemaining ?: "—"
            val inTransit = active?.isHalfRideInTransit == true
            val isPass = inTransit || next?.payChoice == PayChoice.PASS

            withContext(Dispatchers.Main) {
                tile.state = Tile.STATE_ACTIVE
                tile.label = when {
                    inTransit -> "进站中·余$disp"
                    next == null -> "申铁精算"
                    isPass && active != null -> "计次票·余$disp"
                    isPass -> "刷计次票码"
                    else -> "普通码·¥${next.fareYuan}"
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = when {
                        inTransit -> "进站乘车中→待出站"
                        next != null -> "${next.fromStation}→${next.toStation}"
                        else -> "点击设置路线"
                    }
                }
                tile.updateTile()
            }
        }
    }
}
