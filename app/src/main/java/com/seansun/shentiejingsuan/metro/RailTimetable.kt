package com.seansun.shentiejingsuan.metro

import android.content.Context
import com.seansun.shentiejingsuan.R
import java.io.Reader
import java.util.Locale

data class TrainWindow(
    val line: Int,
    val station: String,
    val service: String,
    val first: String,
    val last: String,
    val firstArrival: Boolean,
    val lastArrival: Boolean,
    val extraMinutes: Int
) {
    val extendedLast: String?
        get() {
            if (extraMinutes <= 0 || last == "--") return null
            val hh = last.take(2).toIntOrNull() ?: return null
            val mm = last.takeLast(2).toIntOrNull() ?: return null
            val minutes = (hh * 60 + mm + extraMinutes) % 1440
            return "%02d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)
        }
}

class RailTimetable private constructor(
    val date: String,
    val windows: List<TrainWindow>,
    private val edges: Map<Pair<String, String>, Map<Int, Int>>
) {
    val byLine: Map<Int, List<TrainWindow>> = windows.groupBy { it.line }

    fun initialLine(station: String): Int {
        return windows.firstOrNull { it.station == station }?.line ?: byLine.keys.firstOrNull() ?: 1
    }

    companion object {
        private val empty = RailTimetable("", emptyList(), emptyMap())

        @Volatile
        var current: RailTimetable = empty
            private set

        fun load(context: Context): RailTimetable {
            if (current !== empty) return current
            return synchronized(this) {
                if (current === empty) {
                    current = context.resources.openRawResource(R.raw.shanghai_timetable)
                        .bufferedReader(Charsets.UTF_8)
                        .use { read(it) }
                }
                current
            }
        }

        fun read(source: Reader): RailTimetable {
            val windows = ArrayList<TrainWindow>()
            val edges = linkedMapOf<Pair<String, String>, MutableMap<Int, Int>>()
            var date = ""
            source.forEachLine { line ->
                val f = line.split('\t')
                when (f.firstOrNull()) {
                    "S" -> if (f.size >= 9) {
                        windows += TrainWindow(
                            line = f[1].toInt(),
                            station = f[2],
                            service = f[3],
                            first = f[4],
                            last = f[5],
                            firstArrival = f[6] == "1",
                            lastArrival = f[7] == "1",
                            extraMinutes = f[8].toInt()
                        )
                    }
                    "E" -> if (f.size >= 5) {
                        edges.getOrPut(f[2] to f[3]) { linkedMapOf() }[f[1].toInt()] = f[4].toInt()
                    }
                    else -> if (line.startsWith("# 20")) date = f[0].removePrefix("# ")
                }
            }
            require(windows.isNotEmpty() && edges.isNotEmpty())
            return RailTimetable(date, windows, edges)
        }
    }
}
