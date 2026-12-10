package com.seansun.shentiejingsuan.metro

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.seansun.shentiejingsuan.R
import com.seansun.shentiejingsuan.alarm.CommuteReminderManager
import com.seansun.shentiejingsuan.alarm.ShenTieLiveIslandManager
import com.seansun.shentiejingsuan.core.NearestStationMatch
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.ShanghaiStationCoords
import com.seansun.shentiejingsuan.core.UniversalMetroPlanner
import com.seansun.shentiejingsuan.data.StoreRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * 地铁站离线 GPS 围栏守护器（纯离线原生 LocationManager，零第三方地图 SDK）：
 * 1) 临时改站/选站时一键 GPS 定位当前最近地铁站（兼容 WGS-84 与 GCJ-02）；
 * 2) 步行靠近出发地铁站（≤ 420m）或任意上海地铁站（≤ 240m）时，进闸前自动震动 + 通知 + 刷新灵动岛提示刷计次票还是普通码；
 * 3) 在途乘车接近目的站（≤ 800m）时提醒准备亮码出站。
 */
object ShenTieLocationGuard {
    private const val GEO_NOTIF_ID = 88109
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var isListening = false

    @Volatile
    private var latestNearest: NearestStationMatch? = null

    @Volatile
    private var lastAlertKey: String = ""

    @Volatile
    private var lastAlertMs: Long = 0L

    @Volatile
    private var appCtxRef: Context? = null

    @Volatile
    private var exitCatalog: com.seansun.shentiejingsuan.core.MetroExitCatalog? = null

    private fun getExitCatalog(context: Context): com.seansun.shentiejingsuan.core.MetroExitCatalog? {
        exitCatalog?.let { return it }
        return runCatching {
            context.resources.openRawResource(R.raw.shanghai_metro_exits).reader(Charsets.UTF_8).use { r ->
                com.seansun.shentiejingsuan.core.MetroExitCatalog.read(
                    r,
                    com.seansun.shentiejingsuan.core.ShanghaiMetroNetwork.allStations.toSet()
                )
            }
        }.getOrNull()?.also { exitCatalog = it }
    }

    private fun resolveNearest(context: Context, lat: Double, lng: Double): NearestStationMatch? {
        val cat = getExitCatalog(context)
        val exitHit = cat?.nearest(lat, lng, maxDistanceMeters = 1200)
        return exitHit ?: ShanghaiStationCoords.findNearestStation(lat, lng)
    }

    private val listener = LocationListener { loc ->
        appCtxRef?.let { ctx -> handleLocation(ctx, loc) }
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun queryNearestStationNow(context: Context): NearestStationMatch? {
        if (!hasLocationPermission(context)) return latestNearest
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return latestNearest
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        var bestLoc: Location? = null
        for (p in providers) {
            val l = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (bestLoc == null || l.time > bestLoc!!.time) bestLoc = l
        }
        bestLoc?.let { loc ->
            val match = resolveNearest(context, loc.latitude, loc.longitude)
            if (match != null) {
                latestNearest = match
                return match
            }
        }
        ensureMonitoring(context)
        return latestNearest
    }

    @SuppressLint("MissingPermission")
    fun ensureMonitoring(context: Context) {
        val appCtx = context.applicationContext
        appCtxRef = appCtx
        if (!hasLocationPermission(appCtx) || isListening) return

        val lm = appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        runCatching {
            var ok = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.FUSED_PROVIDER, 25_000L, 55f, listener, Looper.getMainLooper())
                ok = true
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 25_000L, 55f, listener, Looper.getMainLooper())
                ok = true
            }
            if (!ok && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 30_000L, 65f, listener, Looper.getMainLooper())
                ok = true
            }
            if (lm.allProviders.contains(LocationManager.PASSIVE_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 15_000L, 45f, listener, Looper.getMainLooper())
                ok = true
            }
            isListening = ok
        }
    }

    private fun handleLocation(context: Context, loc: Location) {
        val match = resolveNearest(context, loc.latitude, loc.longitude) ?: return
        latestNearest = match

        scope.launch {
            val repo = StoreRepository(context)
            val (prof, trk) = repo.snapshot()
            if (!prof.privacyAccepted || !prof.locationReminderEnabled) return@launch

            val now = LocalDateTime.now()
            val res = UniversalMetroPlanner.calculate(prof, trk, now)
            val next = res.trips.firstOrNull() ?: return@launch
            val inTransit = trk.activePass?.isHalfRideInTransit == true
            val nowMs = System.currentTimeMillis()

            if (inTransit) {
                if (match.station == next.toStation && match.distanceMeters <= 800) {
                    val key = "EXIT_${next.date}_${next.toStation}"
                    if (key != lastAlertKey || nowMs - lastAlertMs > 25 * 60_000L) {
                        lastAlertKey = key
                        lastAlertMs = nowMs
                        postGeoReminder(
                            context,
                            "🚇 即将到达 ${next.toStation}（约${match.distanceMeters}m）",
                            "请准备出示【计次票码】出站，出站后自动核销本趟。"
                        )
                    }
                }
            } else {
                val nearExpected = match.station == next.fromStation && match.distanceMeters <= 420
                val nearAnyMetro = match.distanceMeters <= 240
                if (nearExpected || nearAnyMetro) {
                    val key = "ENTER_${next.date}_${next.index}_${match.station}"
                    if (key != lastAlertKey || nowMs - lastAlertMs > 25 * 60_000L) {
                        lastAlertKey = key
                        lastAlertMs = nowMs
                        val isPass = next.payChoice == PayChoice.PASS
                        val title = if (isPass) {
                            "🟢 已靠近 ${match.displayLabel} · 本趟请刷【计次票码】"
                        } else {
                            "🔵 已靠近 ${match.displayLabel} · 本趟请切【普通码 ¥${next.fareYuan}】"
                        }
                        val body = "${next.fromStation} → ${next.toStation}（¥${next.fareYuan}）· 点击直接亮码"
                        postGeoReminder(context, title, body)
                        ShenTieLiveIslandManager.sync(context, prof, trk)
                    }
                }
            }
        }
    }

    private fun postGeoReminder(context: Context, title: String, body: String) {
        CommuteReminderManager.ensureChannel(context)
        val launchPi = PendingIntent.getActivity(
            context,
            88110,
            Intent(context, QuickLaunchActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CommuteReminderManager.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(launchPi)
            .build()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(GEO_NOTIF_ID, notif) }
        vibrateOnce(context)
    }

    private fun vibrateOnce(context: Context) {
        MetroHaptics.vibrateTicketReminder(context)
    }
}
