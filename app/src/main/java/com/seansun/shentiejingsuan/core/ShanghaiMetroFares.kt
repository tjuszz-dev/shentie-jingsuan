package com.seansun.shentiejingsuan.core

/**
 * 上海普通地铁及浦江线 2026-12-01 官方精确单程原价站对表（415×415 矩阵，0 误差离线查表）。
 * 自动兼容东昌路/浦东南路、徐泾东/国家会展中心、松江南站/上海松江站等新旧站名。
 */
object ShanghaiMetroFares {
    private val rows: List<String>
    private val indices: Map<String, Int>

    init {
        val stream = checkNotNull(ShanghaiMetroFares::class.java.getResourceAsStream("/shanghai-fares-202612.txt"))
        val lines = stream.bufferedReader(Charsets.UTF_8).use { it.readLines() }
        indices = lines.mapIndexed { index, line -> line.substringBefore('|') to index }.toMap()
        rows = lines.map { it.substringAfter('|') }
    }

    fun canonicalName(name: String): String = when (val value = name.trim()) {
        "徐泾东", "国家会展中心" -> "国家会展中心（2号线）"
        "诸光路" -> "国家会展中心（17号线）"
        "东昌路" -> "浦东南路（2号线）"
        "浦东南路" -> "浦东南路（14号线）"
        "浦东国际机场" -> "浦东1号2号航站楼"
        "华泾西" -> "景洪路"
        "下盐路" -> "下沙"
        "松江南站" -> "上海松江站"
        else -> value
    }

    /** 两个不同车站的官方单程票价（元）。未知站或同站返回 null。 */
    fun offlinePrice(from: String, to: String): Int? {
        val a = indices[canonicalName(from)] ?: return null
        val b = indices[canonicalName(to)] ?: return null
        if (a == b) return null
        val i = minOf(a, b)
        return rows[i][maxOf(a, b) - i - 1].digitToIntOrNull(16)?.takeIf { it >= 3 }
    }
}
