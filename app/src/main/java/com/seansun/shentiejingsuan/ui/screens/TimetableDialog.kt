package com.seansun.shentiejingsuan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.seansun.shentiejingsuan.metro.RailTimetable
import com.seansun.shentiejingsuan.metro.TrainWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun timetableLineName(id: Int) = when (id) {
    41 -> "浦江线"
    51 -> "市域机场线"
    90 -> "磁浮线"
    else -> "${id}号线"
}

@Composable
fun TimetableDialog(initialStation: String, onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var data by remember(context) { mutableStateOf(RailTimetable.current.takeIf { it.windows.isNotEmpty() }) }
    LaunchedEffect(context) {
        if (data == null) {
            data = withContext(Dispatchers.IO) {
                runCatching { RailTimetable.load(context) }.getOrDefault(RailTimetable.current)
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(22.dp),
            color = Color.White,
            tonalElevation = 4.dp
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "上海地铁首末班时刻表",
                        modifier = Modifier.weight(1f),
                        color = Color(0xFF0F172A),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                    TextButton(onClick = onClose) {
                        Text("关闭", fontWeight = FontWeight.Bold)
                    }
                }
                val table = data
                when {
                    table == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    table.windows.isEmpty() -> Text("未能读取时刻表，请以车站公告为准。", color = Color(0xFF64748B))
                    else -> {
                        Text(
                            text = "离线全网数据 · ${table.byLine.size} 条线路 · 更新日期 ${table.date}",
                            color = Color(0xFF64748B),
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        TimetableList(table, initialStation)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.TimetableList(data: RailTimetable, station: String) {
    var query by rememberSaveable { mutableStateOf("") }
    var route by rememberSaveable { mutableIntStateOf(data.initialLine(station)) }
    val lines = remember(data) { data.byLine.keys.toList() }
    val queryText = query.trim()
    val menus = remember(data, queryText) {
        if (queryText.isEmpty()) lines
        else data.windows.filter { it.station.contains(queryText) }.map { it.line }.distinct()
    }
    val line = route.takeIf { it in menus } ?: menus.firstOrNull()
    val groups = remember(data, line, queryText) {
        data.byLine[line].orEmpty().filter { it.station.contains(queryText) }.groupBy { it.station }.toList()
    }
    val lineScroll = rememberLazyListState((menus.indexOf(line) - 1).coerceAtLeast(0))
    LaunchedEffect(queryText) {
        lineScroll.scrollToItem((menus.indexOf(line) - 1).coerceAtLeast(0))
    }

    OutlinedTextField(
        value = query,
        onValueChange = { query = it.take(20) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        placeholder = { Text("输入站名搜索（如：徐家汇、人民广场）", fontSize = 13.sp) }
    )

    LazyRow(
        state = lineScroll,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(vertical = 10.dp)
    ) {
        items(menus, key = { it }) { id ->
            val chosen = line == id
            Box(
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (chosen) MaterialTheme.colorScheme.primary else Color(0xFFF1F5F9))
                    .clickable { route = id }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = timetableLineName(id),
                    color = if (chosen) Color.White else Color(0xFF1E3A8A),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (groups.isEmpty()) {
        Text("未找到对应车站", color = Color(0xFF64748B), modifier = Modifier.weight(1f))
        return
    }

    val serviceNote = when (line) {
        11 -> "提示：11号线在嘉定新城分岔（嘉定北方向 / 花桥、安亭方向）。"
        16 -> "工作日直达车（中途不停）：龙阳路发 07:30/07:45/12:30；滴水湖发 12:30/17:20/18:00。"
        51 -> "市域机场线常规行车间隔约 15 分钟。"
        else -> null
    }
    if (serviceNote != null) {
        Text(
            text = serviceNote,
            color = Color(0xFF1E3A8A),
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
        )
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
        Text(
            text = line?.let { "${timetableLineName(it)} · 行车方向" } ?: "行车方向",
            modifier = Modifier.weight(1f),
            color = Color(0xFF64748B),
            fontSize = 12.sp
        )
        ClockCol("首班", header = true)
        ClockCol("末班", header = true)
    }

    key(line, queryText) {
        val initIdx = if (queryText.isBlank()) groups.indexOfFirst { it.first == station }.coerceAtLeast(0) else 0
        val listState = rememberLazyListState(initIdx)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
            items(groups, key = { it.first }) { (name, rows) ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(
                        text = name,
                        color = Color(0xFF0F172A),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (name == station) Color(0xFFDBEAFE) else Color(0xFFF8FAFC))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                    rows.forEach { row -> TimetableRow(row) }
                }
            }
        }
    }

    HorizontalDivider(color = Color(0xFFE2E8F0))
    Text(
        text = "常规运营时刻。终到时间标「到」，跨零点按次日计；节假日及临时调整以车站公告为准。",
        modifier = Modifier.padding(top = 6.dp),
        color = Color(0xFF64748B),
        fontSize = 11.sp
    )
}

@Composable
private fun ClockCol(value: String, header: Boolean = false) {
    Text(
        text = value,
        modifier = Modifier.width(64.dp),
        textAlign = TextAlign.End,
        color = if (header) Color(0xFF64748B) else Color(0xFF0F172A),
        fontSize = if (header) 12.sp else 13.sp,
        fontWeight = if (header) FontWeight.Normal else FontWeight.SemiBold
    )
}

@Composable
private fun TimetableRow(row: TrainWindow) {
    fun fmt(v: String, arrival: Boolean) = when {
        v == "--" -> "—"
        arrival -> "${v}到"
        else -> v
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(row.service, Modifier.weight(1f), fontSize = 13.sp, color = Color(0xFF1E293B))
            ClockCol(fmt(row.first, row.firstArrival))
            ClockCol(fmt(row.last, row.lastArrival))
        }
        row.extendedLast?.let {
            Text(
                text = "周五、周六延时末班 ${fmt(it, row.lastArrival)}",
                color = Color(0xFF1D4ED8),
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.End)
            )
        }
    }
}
