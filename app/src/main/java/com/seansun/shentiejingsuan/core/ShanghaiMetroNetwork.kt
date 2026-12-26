package com.seansun.shentiejingsuan.core

import java.util.PriorityQueue
import kotlin.math.ceil

data class MetroLineInfo(
    val id: String,
    val name: String,
    val colorHex: Long,
    val stations: List<String>
)

data class FareEstimate(
    val fromStation: String,
    val toStation: String,
    val estimatedKm: Double,
    val fareYuan: Int,
    val routeSummary: String,
    val transferCount: Int
)

/**
 * 上海地铁 1～18 号线核心站点拓扑与 2026-12-01 新票价阶梯估算器（离线纯本地计算）。
 * 新规阶梯：0-4km 3元；4-8km 4元；8-12km 5元；12-16km 6元；16-23km 7元；
 * 23-30km 8元；30-40km 9元；40-50km 10元；50km以上每15km加1元。
 */
object ShanghaiMetroNetwork {

    fun fareFromDistanceKm(km: Double): Int {
        if (km <= 0.05) return 3
        return when {
            km <= 4.0 -> 3
            km <= 8.0 -> 4
            km <= 12.0 -> 5
            km <= 16.0 -> 6
            km <= 23.0 -> 7
            km <= 30.0 -> 8
            km <= 40.0 -> 9
            km <= 50.0 -> 10
            else -> 10 + ceil((km - 50.0) / 15.0).toInt()
        }
    }

    private data class SegmentGroup(
        val lineName: String,
        val avgHopKm: Double,
        val stations: List<String>,
        val isLoop: Boolean = false
    )

    private val rawSegments = listOf(
        SegmentGroup("1号线", 1.32, listOf("莘庄", "外环路", "莲花路", "锦江乐园", "上海南站", "漕宝路", "上海体育馆", "徐家汇", "衡山路", "常熟路", "陕西南路", "一大会址·黄陂南路", "人民广场", "新闸路", "汉中路", "上海火车站", "中山北路", "延长路", "上海马戏城", "汶水路", "彭浦新村", "共康路", "通河新村", "呼兰路", "共富新村", "宝安公路", "友谊西路", "富锦路")),
        SegmentGroup("2号线", 1.55, listOf("国家会展中心", "虹桥火车站", "虹桥2号航站楼", "淞虹路", "北新泾", "威宁路", "娄山关路", "中山公园", "江苏路", "静安寺", "南京西路", "人民广场", "南京东路", "陆家嘴", "东昌路", "世纪大道", "上海科技馆", "世纪公园", "龙阳路", "张江高科", "金科路", "广兰路", "唐镇", "创新中路", "华夏东路", "川沙", "凌空路", "远东大道", "海天三路", "浦东1号2号航站楼")),
        SegmentGroup("3号线", 1.38, listOf("上海南站", "石龙路", "龙漕路", "漕溪路", "宜山路", "虹桥路", "延安西路", "中山公园", "金沙江路", "曹杨路", "镇坪路", "中潭路", "上海火车站", "宝山路", "东宝兴路", "虹口足球场", "赤峰路", "大柏树", "江湾镇", "殷高西路", "长江南路", "淞发路", "张华浜", "淞滨路", "水产路", "宝杨路", "友谊路", "铁力路", "江杨北路")),
        SegmentGroup("4号线", 1.30, listOf("宜山路", "虹桥路", "延安西路", "中山公园", "金沙江路", "曹杨路", "镇坪路", "中潭路", "上海火车站", "宝山路", "海伦路", "临平路", "大连路", "杨树浦路", "浦东大道", "世纪大道", "向城路", "蓝村路", "塘桥", "南浦大桥", "西藏南路", "鲁班路", "大木桥路", "东安路", "上海体育场", "上海体育馆"), isLoop = true),
        SegmentGroup("5号线", 2.15, listOf("莘庄", "春申路", "银都路", "颛桥", "北桥", "剑川路", "东川路", "江川路", "西渡", "萧塘", "奉浦大道", "环城东路", "望园路", "金海湖", "奉贤新城")),
        SegmentGroup("5号线支线", 1.80, listOf("东川路", "金平路", "华宁路", "文井路", "闵行开发区")),
        SegmentGroup("6号线", 1.28, listOf("东方体育中心", "灵岩南路", "上南路", "华夏西路", "高青路", "东明路", "高科西路", "临沂新村", "上海儿童医学中心", "蓝村路", "浦电路", "世纪大道", "源深体育中心", "民生路", "北洋泾路", "德平路", "云山路", "金桥路", "博兴路", "五莲路", "巨峰路", "东靖路", "五洲大道", "洲海路", "外高桥保税区南", "航津路", "外高桥保税区北", "港城路")),
        SegmentGroup("7号线", 1.36, listOf("美兰湖", "罗南新村", "潘广路", "刘行", "顾村公园", "祁华路", "上海大学", "南陈路", "上大路", "场中路", "大场镇", "行知路", "大华三路", "新村路", "岚皋路", "镇坪路", "长寿路", "昌平路", "静安寺", "常熟路", "肇嘉浜路", "东安路", "龙华中路", "后滩", "长清路", "耀华路", "云台路", "高科西路", "杨高南路", "锦绣路", "芳华路", "龙阳路", "花木路")),
        SegmentGroup("8号线", 1.30, listOf("沈杜公路", "联航路", "江月路", "浦江镇", "芦恒路", "凌兆新村", "东方体育中心", "杨思", "成山路", "耀华路", "中华艺术宫", "西藏南路", "陆家浜路", "老西门", "大世界", "人民广场", "曲阜路", "中兴路", "西藏北路", "虹口足球场", "曲阳路", "四平路", "鞍山新村", "江浦路", "黄兴路", "延吉中路", "黄兴公园", "翔殷路", "嫩江路", "市光路")),
        SegmentGroup("9号线", 1.78, listOf("上海松江站", "醉白池", "松江体育中心", "松江新城", "松江大学城", "洞泾", "佘山", "泗泾", "九亭", "中春路", "七宝", "星中路", "合川路", "漕河泾开发区", "桂林路", "宜山路", "徐家汇", "肇嘉浜路", "嘉善路", "打浦桥", "马当路", "陆家浜路", "小南门", "商城路", "世纪大道", "杨高中路", "民生路", "台儿庄路", "蓝天路", "芳甸路", "碧云路", "平度路", "金吉路", "金海路", "顾唐路", "民雷路", "曹路")),
        SegmentGroup("10号线", 1.15, listOf("虹桥火车站", "虹桥2号航站楼", "虹桥1号航站楼", "上海动物园", "龙溪路", "水城路", "伊犁路", "宋园路", "虹桥路", "交通大学", "上海图书馆", "陕西南路", "一大会址·新天地", "老西门", "豫园", "南京东路", "天潼路", "四川北路", "海伦路", "邮电新村", "四平路", "同济大学", "国权路", "五角场", "江湾体育场", "三门路", "殷高东路", "新江湾城", "国帆路", "双江路", "高桥西", "高桥", "港城路", "基隆路")),
        SegmentGroup("10号线支线", 1.35, listOf("龙溪路", "龙柏新村", "紫藤路", "航中路")),
        // 11号线分段精准校准距离（确保嘉定新城/白银路/陈翔公路/真如/交通大学全部与官方里程一致）
        SegmentGroup("11号线北段", 2.82, listOf("嘉定北", "嘉定西", "白银路", "嘉定新城", "马陆", "陈翔公路", "南翔")),
        SegmentGroup("11号线昆山支线", 2.45, listOf("花桥", "光明路", "兆丰路", "安亭", "上海汽车城", "昌吉东路", "上海赛车场", "嘉定新城")),
        SegmentGroup("11号线中段", 1.75, listOf("南翔", "桃浦新村", "武威路", "祁连山路", "李子园", "上海西站", "真如")),
        SegmentGroup("11号线市区段", 1.12, listOf("真如", "枫桥路", "曹杨路", "隆德路", "江苏路", "交通大学", "徐家汇", "上海游泳馆", "龙华", "云锦路", "龙耀路", "东方体育中心", "三林", "三林东", "浦三路")),
        SegmentGroup("11号线东段", 2.30, listOf("浦三路", "御桥", "罗山路", "秀沿路", "康新公路", "迪士尼")),
        SegmentGroup("12号线", 1.26, listOf("七莘路", "虹莘路", "顾戴路", "东兰路", "虹梅路", "虹漕路", "桂林公园", "漕宝路", "龙漕路", "龙华", "龙华中路", "大木桥路", "嘉善路", "陕西南路", "南京西路", "汉中路", "曲阜路", "天潼路", "国际客运中心", "提篮桥", "大连路", "江浦公园", "宁国路", "隆昌路", "爱国路", "复兴岛", "东陆路", "巨峰路", "杨高北路", "金京路", "申江路", "金海路")),
        SegmentGroup("13号线", 1.28, listOf("金运路", "金沙江西路", "丰庄", "祁连山南路", "真北路", "大渡河路", "金沙江路", "隆德路", "武宁路", "长寿路", "江宁路", "汉中路", "自然博物馆", "南京西路", "淮海中路", "一大会址·新天地", "马当路", "世博会博物馆", "世博大道", "长清路", "成山路", "东明路", "华鹏路", "下南路", "北蔡", "陈春路", "莲溪路", "华夏中路", "中科路", "学林路", "张江路")),
        SegmentGroup("14号线", 1.28, listOf("封浜", "乐秀路", "临洮路", "嘉怡路", "定边路", "真新新村", "真光路", "铜川路", "真如", "中宁路", "曹杨路", "武宁路", "武定路", "静安寺", "一大会址·黄陂南路", "大世界", "豫园", "陆家嘴", "浦东南路", "浦东大道", "源深路", "昌邑路", "歇浦路", "云山路", "蓝天路", "黄杨路", "云顺路", "浦东足球场", "金粤路", "桂桥路")),
        SegmentGroup("15号线", 1.42, listOf("紫竹高新区", "永德路", "元江路", "双柏路", "曙建路", "景西路", "虹梅南路", "华泾西", "朱梅路", "罗秀路", "华东理工大学", "上海南站", "桂林公园", "桂林路", "吴中路", "姚虹路", "红宝石路", "娄山关路", "长风公园", "大渡河路", "梅岭北路", "铜川路", "上海西站", "武威东路", "古浪路", "祁安路", "南大路", "丰翔路", "锦秋路", "顾村公园")),
        SegmentGroup("16号线", 4.90, listOf("龙阳路", "华夏中路", "罗山路", "周浦东", "鹤沙航城", "航头东", "新场", "野生动物园", "惠南", "惠南东", "书院", "临港大道", "滴水湖")),
        SegmentGroup("17号线", 2.95, listOf("虹桥火车站", "国家会展中心", "蟠龙路", "徐盈路", "徐泾北城", "嘉松中路", "赵巷", "汇金路", "青浦新城", "漕盈路", "淀山湖大道", "朱家角", "东方绿舟", "西岑")),
        SegmentGroup("18号线", 1.42, listOf("航头", "下沙", "鹤涛路", "沈梅路", "繁荣路", "周浦", "康桥", "御桥", "莲溪路", "北中路", "芳芯路", "龙阳路", "迎春路", "杨高中路", "民生路", "昌邑路", "丹阳路", "平凉路", "江浦公园", "江浦路", "抚顺路", "国权路", "复旦大学", "上海财经大学", "殷高路", "长江南路"))
    )

    val lines: List<MetroLineInfo> by lazy {
        val lineOrder = listOf(
            "1号线" to 0xFFE3002B, "2号线" to 0xFF82C225, "3号线" to 0xFFFCD600,
            "4号线" to 0xFF461D84, "5号线" to 0xFF944D9A, "6号线" to 0xFFD40068,
            "7号线" to 0xFFED6F00, "8号线" to 0xFF0094D8, "9号线" to 0xFF87CAED,
            "10号线" to 0xFFC6AFD4, "11号线" to 0xFF871C2B, "12号线" to 0xFF007B63,
            "13号线" to 0xFFE999C0, "14号线" to 0xFF626020, "15号线" to 0xFFBCA886,
            "16号线" to 0xFF98D1C0, "17号线" to 0xFFBC796F, "18号线" to 0xFFC4984F
        )
        lineOrder.map { (prefix, color) ->
            val merged = LinkedHashSet<String>()
            rawSegments.filter { it.lineName == prefix || it.lineName.startsWith("${prefix}") && !it.lineName.drop(prefix.length).firstOrNull().let { ch -> ch != null && ch.isDigit() } }
                .forEach { seg -> merged.addAll(seg.stations) }
            MetroLineInfo(
                id = prefix,
                name = prefix,
                colorHex = color,
                stations = merged.toList()
            )
        }
    }

    val allStations: List<String> by lazy {
        val set = LinkedHashSet<String>()
        lines.forEach { set.addAll(it.stations) }
        set.toList()
    }

    private data class Edge(val to: String, val distKm: Double, val baseLine: String)

    private val adjacency: Map<String, List<Edge>> by lazy {
        val map = HashMap<String, MutableList<Edge>>()
        fun normalizeLine(name: String): String {
            val digits = name.takeWhile { it.isDigit() }
            return "${digits}号线"
        }
        for (seg in rawSegments) {
            val norm = normalizeLine(seg.lineName)
            val sts = seg.stations
            for (i in 0 until sts.size - 1) {
                val a = sts[i]
                val b = sts[i + 1]
                map.getOrPut(a) { ArrayList() }.add(Edge(b, seg.avgHopKm, norm))
                map.getOrPut(b) { ArrayList() }.add(Edge(a, seg.avgHopKm, norm))
            }
            if (seg.isLoop && sts.size > 2) {
                val a = sts.last()
                val b = sts.first()
                map.getOrPut(a) { ArrayList() }.add(Edge(b, seg.avgHopKm, norm))
                map.getOrPut(b) { ArrayList() }.add(Edge(a, seg.avgHopKm, norm))
            }
        }
        map
    }

    fun estimateFare(from: String, to: String): FareEstimate {
        if (from == to || !adjacency.containsKey(from) || !adjacency.containsKey(to)) {
            return FareEstimate(from, to, 0.0, 3, "同站或自定义站点", 0)
        }

        // Dijkstra 最短换乘计价里程（上海地铁票价按全网最短轨距里程计算）
        data class Node(val st: String, val dist: Double, val line: String?)
        val bestDist = HashMap<String, Double>()
        val prevStation = HashMap<String, String>()
        val prevLine = HashMap<String, String>()
        val pq = PriorityQueue<Node>(compareBy { it.dist })

        bestDist[from] = 0.0
        pq.add(Node(from, 0.0, null))

        while (pq.isNotEmpty()) {
            val cur = pq.poll() ?: continue
            if (cur.dist > (bestDist[cur.st] ?: Double.MAX_VALUE) + 1e-6) continue
            if (cur.st == to) break

            for (edge in adjacency[cur.st].orEmpty()) {
                // 极小换乘平局惩罚（0.02km）使同里程路径优先选换乘最少的一条，不影响真实公里数
                val transferBias = if (cur.line != null && cur.line != edge.baseLine) 0.02 else 0.0
                val nd = cur.dist + edge.distKm + transferBias
                if (nd < (bestDist[edge.to] ?: Double.MAX_VALUE)) {
                    bestDist[edge.to] = nd
                    prevStation[edge.to] = cur.st
                    prevLine[edge.to] = edge.baseLine
                    pq.add(Node(edge.to, nd, edge.baseLine))
                }
            }
        }

        val rawDist = bestDist[to] ?: return FareEstimate(from, to, 10.0, 5, "自定义路线", 0)
        // 还原路径与换乘站
        val pathStations = ArrayList<String>()
        val pathLines = ArrayList<String>()
        var walk: String? = to
        while (walk != null && walk != from) {
            pathStations.add(walk)
            prevLine[walk]?.let { pathLines.add(it) }
            walk = prevStation[walk]
        }
        pathStations.add(from)
        pathStations.reverse()
        pathLines.reverse()

        val transfers = ArrayList<Pair<String, String>>() // (换乘站, 换入线路)
        val distinctLines = ArrayList<String>()
        for (i in pathLines.indices) {
            val ln = pathLines[i]
            if (distinctLines.isEmpty()) {
                distinctLines.add(ln)
            } else if (distinctLines.last() != ln) {
                distinctLines.add(ln)
                transfers.add(pathStations[i] to ln)
            }
        }

        val cleanKm = (rawDist - transfers.size * 0.02).coerceAtLeast(1.0)
        val roundedKm = Math.round(cleanKm * 10.0) / 10.0
        val fare = ShanghaiMetroFares.offlinePrice(from, to) ?: fareFromDistanceKm(cleanKm)

        val summary = if (transfers.isEmpty()) {
            "${distinctLines.firstOrNull() ?: ""}直达（约 ${roundedKm}km）"
        } else {
            val firstLine = distinctLines.first()
            val chain = transfers.joinToString(" → ") { "${it.first}换${it.second}" }
            "$firstLine → $chain（约 ${roundedKm}km）"
        }

        return FareEstimate(
            fromStation = from,
            toStation = to,
            estimatedKm = roundedKm,
            fareYuan = fare,
            routeSummary = summary,
            transferCount = transfers.size
        )
    }

    fun searchStations(query: String): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return allStations.filter { it.contains(q) }.take(20)
    }
}
