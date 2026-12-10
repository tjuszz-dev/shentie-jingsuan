package com.seansun.shentiejingsuan.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.seansun.shentiejingsuan.core.CommuteProfile
import com.seansun.shentiejingsuan.core.ImportedMetroTrip
import com.seansun.shentiejingsuan.core.PayChoice
import com.seansun.shentiejingsuan.core.PlanComparisonResult
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

data class SystemCalendarOption(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val isGoogle: Boolean
)

/**
 * 原生 Android / Google 系统日历一键直连同步：
 * - 自动清理旧的「[申铁精算同步]」事件防止重复；
 * - 同时写入已导入的大都会真实历史行程（精确进出站时间，不设提醒）与未来一年通勤排期（含 0 分钟准点提醒）。
 */
object SystemCalendarSyncHelper {
    private const val TAG_MARKER = "[申铁精算同步]"
    private val zone = ZoneId.of("Asia/Shanghai")

    fun hasCalendarPermission(context: Context): Boolean {
        val r = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        val w = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
        return r && w
    }

    fun listWritableCalendars(context: Context): List<SystemCalendarOption> {
        if (!hasCalendarPermission(context)) return emptyList()
        val out = ArrayList<SystemCalendarOption>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
                arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
                null
            )?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    val disp = cur.getString(1).orEmpty().ifBlank { "默认日历" }
                    val acct = cur.getString(2).orEmpty()
                    val type = cur.getString(3).orEmpty()
                    val isGoogle = type.contains("google", ignoreCase = true) || acct.endsWith("@gmail.com", ignoreCase = true)
                    out.add(SystemCalendarOption(id, disp, acct, isGoogle))
                }
            }
        }
        return out.sortedByDescending { it.isGoogle }
    }

    fun syncToCalendar(
        context: Context,
        calendarId: Long,
        profile: CommuteProfile,
        result: PlanComparisonResult,
        importedTrips: List<ImportedMetroTrip>
    ): Result<Int> = runCatching {
        val cr = context.contentResolver
        // 1. 清理之前由申铁精算写入的旧事件，确保零重复
        cr.delete(
            CalendarContract.Events.CONTENT_URI,
            "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DESCRIPTION} LIKE ?",
            arrayOf(calendarId.toString(), "%$TAG_MARKER%")
        )

        var count = 0

        // 2. 写入已导入的大都会真实历史行程
        for (h in importedTrips.sortedBy { "${it.date} ${it.entryTime}" }) {
            val d = runCatching { LocalDate.parse(h.date) }.getOrNull() ?: continue
            val tStart = runCatching { LocalTime.parse(h.entryTime) }.getOrNull() ?: continue
            val tEnd = runCatching { LocalTime.parse(h.exitTime) }.getOrDefault(tStart.plusMinutes(20))
            val st = LocalDateTime.of(d, tStart)
            val en = if (tEnd.isAfter(tStart)) LocalDateTime.of(d, tEnd) else st.plusMinutes(5)
            val tag = if (h.isPass) "计次票(原¥${h.fareYuan})" else "单人票 ¥${h.fareYuan}"
            val cv = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, "✅ 地铁实乘｜${h.fromStation}→${h.toStation}｜$tag")
                put(
                    CalendarContract.Events.DESCRIPTION,
                    "实际进出站：${h.date} ${h.entryTime} → ${h.exitTime}\n区间：${h.fromStation} → ${h.toStation}\n票种：$tag $TAG_MARKER"
                )
                put(CalendarContract.Events.DTSTART, st.atZone(zone).toInstant().toEpochMilli())
                put(CalendarContract.Events.DTEND, en.atZone(zone).toInstant().toEpochMilli())
                put(CalendarContract.Events.EVENT_TIMEZONE, "Asia/Shanghai")
            }
            if (cr.insert(CalendarContract.Events.CONTENT_URI, cv) != null) count++
        }

        // 3. 写入未来规划行程与购票提醒
        for (t in result.trips) {
            val st = LocalDateTime.of(t.date, t.time)
            val en = st.plusMinutes(10)
            val badge = if (t.payChoice == PayChoice.PASS) profile.passChannel.passBadge else profile.passChannel.qrBadge
            val buyPrefix = t.triggersNewPass?.let { "【买并激活${it.tierRides}次票】" } ?: ""
            val skipPrefix = if (t.isIntentionalSkipPass) "【切普通码】" else ""
            val title = "$buyPrefix$skipPrefix${t.fromStation}→${t.toStation}｜$badge"
            val desc = buildString {
                t.triggersNewPass?.let { appendLine("进站前请购买并激活 ${it.tierRides} 次票（${it.priceYuan}元，至 ${it.expiryDate}）") }
                if (t.isIntentionalSkipPass) appendLine("短途 ¥${t.fareYuan} 主动切普通码，留次票保高价通勤")
                appendLine("刷码方式：$badge（标准单程 ¥${t.fareYuan}）")
                append(TAG_MARKER)
            }
            val cv = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DESCRIPTION, desc)
                put(CalendarContract.Events.DTSTART, st.atZone(zone).toInstant().toEpochMilli())
                put(CalendarContract.Events.DTEND, en.atZone(zone).toInstant().toEpochMilli())
                put(CalendarContract.Events.EVENT_TIMEZONE, "Asia/Shanghai")
            }
            val uri = cr.insert(CalendarContract.Events.CONTENT_URI, cv)
            if (uri != null) {
                count++
                val evId = uri.lastPathSegment?.toLongOrNull()
                if (evId != null) {
                    val rem = ContentValues().apply {
                        put(CalendarContract.Reminders.EVENT_ID, evId)
                        put(CalendarContract.Reminders.MINUTES, 0)
                        put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                    }
                    runCatching { cr.insert(CalendarContract.Reminders.CONTENT_URI, rem) }
                }
            }
        }
        count
    }
}
