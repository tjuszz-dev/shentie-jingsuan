window.STJS = (() => {
// 通用版上海地铁 1~18 号线拓扑与动态重算引擎（零个人预设，支持完全自定义作息与调休）

const PASS_TIERS = [
  { rides: 35, price: 190, unit: '5.43' },
  { rides: 45, price: 210, unit: '4.67' },
  { rides: 60, price: 270, unit: '4.50' },
  { rides: 90, price: 390, unit: '4.33' }
];

const SEGMENTS = [
  { line: '1号线', hop: 1.32, st: ['莘庄','外环路','莲花路','锦江乐园','上海南站','漕宝路','上海体育馆','徐家汇','衡山路','常熟路','陕西南路','一大会址·黄陂南路','人民广场','新闸路','汉中路','上海火车站','中山北路','延长路','上海马戏城','汶水路','彭浦新村','共康路','通河新村','呼兰路','共富新村','宝安公路','友谊西路','富锦路'] },
  { line: '2号线', hop: 1.55, st: ['国家会展中心','虹桥火车站','虹桥2号航站楼','淞虹路','北新泾','威宁路','娄山关路','中山公园','江苏路','静安寺','南京西路','人民广场','南京东路','陆家嘴','东昌路','世纪大道','上海科技馆','世纪公园','龙阳路','张江高科','金科路','广兰路','唐镇','创新中路','华夏东路','川沙','凌空路','远东大道','海天三路','浦东1号2号航站楼'] },
  { line: '3号线', hop: 1.38, st: ['上海南站','石龙路','龙漕路','漕溪路','宜山路','虹桥路','延安西路','中山公园','金沙江路','曹杨路','镇坪路','中潭路','上海火车站','宝山路','东宝兴路','虹口足球场','赤峰路','大柏树','江湾镇','殷高西路','长江南路','淞发路','张华浜','淞滨路','水产路','宝杨路','友谊路','铁力路','江杨北路'] },
  { line: '4号线', hop: 1.30, loop: true, st: ['宜山路','虹桥路','延安西路','中山公园','金沙江路','曹杨路','镇坪路','中潭路','上海火车站','宝山路','海伦路','临平路','大连路','杨树浦路','浦东大道','世纪大道','向城路','蓝村路','塘桥','南浦大桥','西藏南路','鲁班路','大木桥路','东安路','上海体育场','上海体育馆'] },
  { line: '5号线', hop: 2.15, st: ['莘庄','春申路','银都路','颛桥','北桥','剑川路','东川路','江川路','西渡','萧塘','奉浦大道','环城东路','望园路','金海湖','奉贤新城'] },
  { line: '5号线', hop: 1.80, st: ['东川路','金平路','华宁路','文井路','闵行开发区'] },
  { line: '6号线', hop: 1.28, st: ['东方体育中心','灵岩南路','上南路','华夏西路','高青路','东明路','高科西路','临沂新村','上海儿童医学中心','蓝村路','浦电路','世纪大道','源深体育中心','民生路','北洋泾路','德平路','云山路','金桥路','博兴路','五莲路','巨峰路','东靖路','五洲大道','洲海路','外高桥保税区南','航津路','外高桥保税区北','港城路'] },
  { line: '7号线', hop: 1.36, st: ['美兰湖','罗南新村','潘广路','刘行','顾村公园','祁华路','上海大学','南陈路','上大路','场中路','大场镇','行知路','大华三路','新村路','岚皋路','镇坪路','长寿路','昌平路','静安寺','常熟路','肇嘉浜路','东安路','龙华中路','后滩','长清路','耀华路','云台路','高科西路','杨高南路','锦绣路','芳华路','龙阳路','花木路'] },
  { line: '8号线', hop: 1.30, st: ['沈杜公路','联航路','江月路','浦江镇','芦恒路','凌兆新村','东方体育中心','杨思','成山路','耀华路','中华艺术宫','西藏南路','陆家浜路','老西门','大世界','人民广场','曲阜路','中兴路','西藏北路','虹口足球场','曲阳路','四平路','鞍山新村','江浦路','黄兴路','延吉中路','黄兴公园','翔殷路','嫩江路','市光路'] },
  { line: '9号线', hop: 1.78, st: ['上海松江站','醉白池','松江体育中心','松江新城','松江大学城','洞泾','佘山','泗泾','九亭','中春路','七宝','星中路','合川路','漕河泾开发区','桂林路','宜山路','徐家汇','肇嘉浜路','嘉善路','打浦桥','马当路','陆家浜路','小南门','商城路','世纪大道','杨高中路','民生路','台儿庄路','蓝天路','芳甸路','碧云路','平度路','金吉路','金海路','顾唐路','民雷路','曹路'] },
  { line: '10号线', hop: 1.15, st: ['虹桥火车站','虹桥2号航站楼','虹桥1号航站楼','上海动物园','龙溪路','水城路','伊犁路','宋园路','虹桥路','交通大学','上海图书馆','陕西南路','一大会址·新天地','老西门','豫园','南京东路','天潼路','四川北路','海伦路','邮电新村','四平路','同济大学','国权路','五角场','江湾体育场','三门路','殷高东路','新江湾城','国帆路','双江路','高桥西','高桥','港城路','基隆路'] },
  { line: '10号线', hop: 1.35, st: ['龙溪路','龙柏新村','紫藤路','航中路'] },
  { line: '11号线', hop: 2.82, st: ['嘉定北','嘉定西','白银路','嘉定新城','马陆','陈翔公路','南翔'] },
  { line: '11号线', hop: 2.45, st: ['花桥','光明路','兆丰路','安亭','上海汽车城','昌吉东路','上海赛车场','嘉定新城'] },
  { line: '11号线', hop: 1.75, st: ['南翔','桃浦新村','武威路','祁连山路','李子园','上海西站','真如'] },
  { line: '11号线', hop: 1.12, st: ['真如','枫桥路','曹杨路','隆德路','江苏路','交通大学','徐家汇','上海游泳馆','龙华','云锦路','龙耀路','东方体育中心','三林','三林东','浦三路'] },
  { line: '11号线', hop: 2.30, st: ['浦三路','御桥','罗山路','秀沿路','康新公路','迪士尼'] },
  { line: '12号线', hop: 1.26, st: ['七莘路','虹莘路','顾戴路','东兰路','虹梅路','虹漕路','桂林公园','漕宝路','龙漕路','龙华','龙华中路','大木桥路','嘉善路','陕西南路','南京西路','汉中路','曲阜路','天潼路','国际客运中心','提篮桥','大连路','江浦公园','宁国路','隆昌路','爱国路','复兴岛','东陆路','巨峰路','杨高北路','金京路','申江路','金海路'] },
  { line: '13号线', hop: 1.28, st: ['金运路','金沙江西路','丰庄','祁连山南路','真北路','大渡河路','金沙江路','隆德路','武宁路','长寿路','江宁路','汉中路','自然博物馆','南京西路','淮海中路','一大会址·新天地','马当路','世博会博物馆','世博大道','长清路','成山路','东明路','华鹏路','下南路','北蔡','陈春路','莲溪路','华夏中路','中科路','学林路','张江路'] },
  { line: '14号线', hop: 1.32, st: ['封浜','乐秀路','临洮路','嘉怡路','定边路','真新新村','真光路','铜川路','真如','中宁路','曹杨路','武宁路','武定路','静安寺','一大会址·黄陂南路','大世界','豫园','陆家嘴','浦东南路','浦东大道','源深路','昌邑路','歇浦路','云山路','蓝天路','黄杨路','云顺路','浦东足球场','金粤路','桂桥路'] },
  { line: '15号线', hop: 1.42, st: ['紫竹高新区','永德路','元江路','双柏路','曙建路','景西路','虹梅南路','华泾西','朱梅路','罗秀路','华东理工大学','上海南站','桂林公园','桂林路','吴中路','姚虹路','红宝石路','娄山关路','长风公园','大渡河路','梅岭北路','铜川路','上海西站','武威东路','古浪路','祁安路','南大路','丰翔路','锦秋路','顾村公园'] },
  { line: '16号线', hop: 4.90, st: ['龙阳路','华夏中路','罗山路','周浦东','鹤沙航城','航头东','新场','野生动物园','惠南','惠南东','书院','临港大道','滴水湖'] },
  { line: '17号线', hop: 2.95, st: ['虹桥火车站','国家会展中心','蟠龙路','徐盈路','徐泾北城','嘉松中路','赵巷','汇金路','青浦新城','漕盈路','淀山湖大道','朱家角','东方绿舟','西岑'] },
  { line: '18号线', hop: 1.42, st: ['航头','下沙','鹤涛路','沈梅路','繁荣路','周浦','康桥','御桥','莲溪路','北中路','芳芯路','龙阳路','迎春路','杨高中路','民生路','昌邑路','丹阳路','平凉路','江浦公园','江浦路','抚顺路','国权路','复旦大学','上海财经大学','殷高路','长江南路'] }
];

const LINE_NAMES = ['1号线','2号线','3号线','4号线','5号线','6号线','7号线','8号线','9号线','10号线','11号线','12号线','13号线','14号线','15号线','16号线','17号线','18号线'];

const METRO_LINES = LINE_NAMES.map(name => {
  const set = new Set();
  SEGMENTS.filter(s => s.line === name).forEach(s => s.st.forEach(x => set.add(x)));
  return { name, stations: Array.from(set) };
});

const ADJ = (() => {
  const m = {};
  const add = (a, b, d, line) => {
    if (!m[a]) m[a] = [];
    m[a].push({ to: b, dist: d, line });
  };
  SEGMENTS.forEach(seg => {
    for (let i = 0; i < seg.st.length - 1; i++) {
      add(seg.st[i], seg.st[i + 1], seg.hop, seg.line);
      add(seg.st[i + 1], seg.st[i], seg.hop, seg.line);
    }
    if (seg.loop && seg.st.length > 2) {
      add(seg.st[seg.st.length - 1], seg.st[0], seg.hop, seg.line);
      add(seg.st[0], seg.st[seg.st.length - 1], seg.hop, seg.line);
    }
  });
  return m;
})();

function fareFromKm(km) {
  if (km <= 4.0) return 3;
  if (km <= 8.0) return 4;
  if (km <= 12.0) return 5;
  if (km <= 16.0) return 6;
  if (km <= 23.0) return 7;
  if (km <= 30.0) return 8;
  if (km <= 40.0) return 9;
  if (km <= 50.0) return 10;
  return 10 + Math.ceil((km - 50.0) / 15.0);
}

function estimateFare(from, to) {
  if (!from || !to || !ADJ[from] || !ADJ[to]) {
    return { fare: 0, km: 0, route: '' };
  }
  if (from === to) {
    return { fare: 3, km: 0, route: '同站进出' };
  }
  const dist = { [from]: 0 };
  const prev = {};
  const prevLine = {};
  const visited = new Set();
  const queue = [{ st: from, d: 0, line: null }];

  while (queue.length > 0) {
    queue.sort((a, b) => a.d - b.d);
    const cur = queue.shift();
    const key = cur.st;
    if (visited.has(key)) continue;
    visited.add(key);
    if (cur.st === to) break;

    for (const edge of (ADJ[cur.st] || [])) {
      const bias = (cur.line && cur.line !== edge.line) ? 0.15 : 0;
      const nd = cur.d + edge.dist + bias;
      if (dist[edge.to] === undefined || nd < dist[edge.to]) {
        dist[edge.to] = nd;
        prev[edge.to] = cur.st;
        prevLine[edge.to] = edge.line;
        queue.push({ st: edge.to, d: nd, line: edge.line });
      }
    }
  }
  if (dist[to] === undefined) return { fare: 5, km: 10, route: '' };

  const sts = [];
  const lns = [];
  let w = to;
  while (w && w !== from) {
    sts.push(w);
    lns.push(prevLine[w]);
    w = prev[w];
  }
  sts.push(from);
  sts.reverse();
  lns.reverse();

  const distinct = [];
  const transfers = [];
  for (let i = 0; i < lns.length; i++) {
    if (distinct.length === 0) distinct.push(lns[i]);
    else if (distinct[distinct.length - 1] !== lns[i]) {
      distinct.push(lns[i]);
      transfers.push(`${sts[i]}换${lns[i]}`);
    }
  }
  const cleanKm = Math.max(1.0, dist[to] - transfers.length * 0.15);
  const rounded = Math.round(cleanKm * 10) / 10;
  const fare = fareFromKm(cleanKm);
  const route = transfers.length === 0
    ? `${distinct[0]}直达 · 约${rounded}km`
    : `${distinct[0]} → ${transfers.join(' → ')} · 约${rounded}km`;
  return { fare, km: rounded, route, transfers: transfers.length };
}

function parseDate(s) {
  const [y, m, d] = s.split('-').map(Number);
  return new Date(y, m - 1, d);
}
function fmtDate(dt) {
  const y = dt.getFullYear();
  const m = String(dt.getMonth() + 1).padStart(2, '0');
  const d = String(dt.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}
function addDays(s, n) {
  const dt = parseDate(s);
  dt.setDate(dt.getDate() + n);
  return fmtDate(dt);
}
function weekdayISO(s) {
  const w = parseDate(s).getDay();
  return w === 0 ? 7 : w;
}

const HOLIDAY_BLOCKS = [
  { name: '元旦', s: '2027-01-01', e: '2027-01-03' },
  { name: '春节', s: '2027-02-05', e: '2027-02-13' },
  { name: '清明', s: '2027-04-03', e: '2027-04-05' },
  { name: '劳动节', s: '2027-05-01', e: '2027-05-05' },
  { name: '端午', s: '2027-06-09', e: '2027-06-09' },
  { name: '中秋', s: '2027-09-15', e: '2027-09-15' },
  { name: '国庆', s: '2027-10-01', e: '2027-10-07' }
];

const HOLIDAYS_2027 = (() => {
  const set = new Set();
  HOLIDAY_BLOCKS.forEach(b => {
    let cur = b.s;
    while (cur <= b.e) { set.add(cur); cur = addDays(cur, 1); }
  });
  return set;
})();

const MAKEUP_2027 = new Set(['2027-01-31', '2027-02-14', '2027-05-08', '2027-09-26', '2027-10-09']);

function checkWorkday(ds, profile, overrides) {
  if (overrides && overrides[ds] === 'WORK') return { work: true, note: '加班' };
  if (overrides && overrides[ds] === 'REST') return { work: false, note: '请假' };

  const sb = profile.studentBreaks;
  if (sb && sb.enabled) {
    if (sb.winterEnabled && sb.winterStart && sb.winterEnd && ds >= sb.winterStart && ds <= sb.winterEnd) {
      return { work: false, note: '寒假' };
    }
    if (sb.summerEnabled && sb.summerStart && sb.summerEnd && ds >= sb.summerStart && ds <= sb.summerEnd) {
      return { work: false, note: '暑假' };
    }
  }

  const mode = profile.workScheduleMode || 'LEGAL_WITH_MAKEUP';
  const wd = weekdayISO(ds);

  if (mode === 'ALTERNATING_WEEKS') {
    if (HOLIDAYS_2027.has(ds)) return { work: false, note: '节假日' };
    if (MAKEUP_2027.has(ds)) return { work: true, note: '补班' };
    if (wd <= 5) return { work: true, note: null };
    if (wd === 6) {
      const weekIdx = Math.floor(diffDays('2026-11-30', ds) / 7);
      const oddWork = profile.biweeklyOddSatWork !== false;
      const satWork = oddWork ? (weekIdx % 2 === 0) : (weekIdx % 2 !== 0);
      return { work: satWork, note: satWork ? '小周班' : '大周休' };
    }
    return { work: false, note: null };
  }

  if (mode === 'WEEKLY_ONCE') {
    const followHol = profile.followLegalHolidays !== false;
    if (followHol && HOLIDAYS_2027.has(ds)) return { work: false, note: '节假日' };
    const goWd = Number(profile.weeklyOnceGoWd || 1);
    const backWd = Number(profile.weeklyOnceBackWd || 5);
    if (goWd === backWd && wd === goWd) return { work: true, note: '周往返', leg: 'BOTH' };
    if (wd === goWd) return { work: true, note: '周去程', leg: 'GO' };
    if (wd === backWd) return { work: true, note: '周返程', leg: 'BACK' };
    return { work: false, note: null };
  }

  if (mode === 'CUSTOM') {
    const followHol = profile.followLegalHolidays !== false;
    const followMk = !!profile.followLegalMakeup;
    if (followHol && HOLIDAYS_2027.has(ds)) return { work: false, note: '节假日' };
    if (profile.customSubMode === 'SHIFT') {
      const wDays = Math.max(1, Number(profile.shiftWorkDays || 2));
      const rDays = Math.max(1, Number(profile.shiftRestDays || 2));
      const cycle = wDays + rDays;
      const anchor = profile.planStartDate || '2026-12-01';
      const offset = ((diffDays(anchor, ds) % cycle) + cycle) % cycle;
      const isW = offset < wDays;
      return { work: isW, note: isW ? '轮班' : '轮休' };
    }
    if (followMk && MAKEUP_2027.has(ds)) return { work: true, note: '补班' };
    const workdays = Array.isArray(profile.customWorkdays) ? profile.customWorkdays : [1, 2, 3, 4, 5];
    return { work: workdays.includes(wd), note: null };
  }

  if (HOLIDAYS_2027.has(ds)) return { work: false, note: '节假日' };
  if (mode === 'LEGAL_WITH_MAKEUP') {
    if (MAKEUP_2027.has(ds)) return { work: true, note: '补班' };
    return { work: wd <= 5, note: null };
  }
  if (mode === 'LEGAL_NO_MAKEUP') {
    return { work: wd <= 5, note: MAKEUP_2027.has(ds) ? '免补班' : null };
  }
  return { work: wd <= 6, note: null };
}

function diffDays(a, b) {
  return Math.round((parseDate(b) - parseDate(a)) / 86400000);
}

function fmtTime(dt) {
  return `${String(dt.getHours()).padStart(2, '0')}:${String(dt.getMinutes()).padStart(2, '0')}`;
}

function calculatePlan(profile, tracker, nowInput) {
  const fc = Number(profile.fareCommute || 0);
  if (fc <= 0) {
    return {
      ready: false,
      startDate: '',
      endDate: '',
      workdayCount: 0,
      totalTrips: 0,
      pureNormalTotal: 0,
      optimalComboTotal: 0,
      futureComboCost: 0,
      saved: 0,
      recommendPass: false,
      headline: '请选择通勤站点或单程票价',
      subAdvice: '选定后自动对比 35/45/60/90 次票与满 90 打 9 折',
      recPasses: [],
      trips: [],
      days: [],
      months: [],
      skipCount: 0,
      zeroWasteDays: 0,
      diagnostics: null,
      shareText: ''
    };
  }

  // 始终从「当前真实日期与时刻」滚动推算至未来一整年（365天），过去已发生的时间无法更改
  const nowDt = (nowInput instanceof Date) ? nowInput : new Date();
  const startDay = (typeof nowInput === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(nowInput))
    ? nowInput
    : fmtDate(nowDt);
  const nowClock = (typeof nowInput === 'string') ? null : fmtTime(nowDt);
  const endDay = addDays(startDay, 365);
  const busLegs = Number(profile.busLegs || 0);
  const promo = Number(profile.qrPromo || 0);
  const effCost = (fare, hasBus) => Math.max(0.01, fare - (hasBus ? 1 : 0) - promo);

  const homeLabel = profile.homeStation || '起点站';
  const workLabel = profile.workStation || '终点站';

  const rawTrips = [];
  const rawDays = [];
  let wkWeekCounter = 0;

  const isFutureTripOnStartDay = (dateStr, timeStr) => {
    if (dateStr !== startDay || !nowClock) return true;
    return timeStr >= nowClock;
  };
  const pushIfUpcoming = (idxs, tripObj) => {
    if (!isFutureTripOnStartDay(tripObj.date, tripObj.time)) return;
    tripObj.index = rawTrips.length;
    idxs.push(rawTrips.length);
    rawTrips.push(tripObj);
  };

  let d = startDay;
  while (d <= endDay) {
    const { work, note, leg } = checkWorkday(d, profile, tracker.dayOverrides);
    const wd = weekdayISO(d);
    if (wd === 1) wkWeekCounter++;

    const idxs = [];
    const side = profile.sideTrip || {};
    const hasValidStop = !!(
      side.enabled &&
      side.workdayStopEnabled &&
      Number(side.fareWorkToStop) > 0 &&
      Number(side.fareStopToHome) > 0 &&
      work &&
      leg !== 'GO' &&
      Array.isArray(side.fixedWeekdays) &&
      side.fixedWeekdays.includes(wd)
    );
    const wkDays = Array.isArray(side.weekendDays) && side.weekendDays.length > 0 ? side.weekendDays : [7];
    const hasValidWk = !!(
      side.enabled &&
      side.weekendTripEnabled &&
      Number(side.fareHomeToWeekendDest) > 0 &&
      !work &&
      note !== '寒假' &&
      note !== '暑假' &&
      wkDays.includes(wd) &&
      (!side.everyOtherWeek || wkWeekCounter % 2 === 1)
    );

    if (work) {
      const amBus = busLegs >= 1;
      const pmBus = busLegs >= 2;
      if (leg !== 'BACK') {
        pushIfUpcoming(idxs, { date: d, time: profile.commuteAmTime || '08:00', from: homeLabel, to: workLabel, label: '去程', fare: fc, hasBus: amBus, eff: effCost(fc, amBus) });
      }
      if (leg !== 'GO') {
        if (hasValidStop) {
          const stopLabel = side.workdayStopName || '中途站';
          const f1 = Number(side.fareWorkToStop);
          const f2 = Number(side.fareStopToHome);
          pushIfUpcoming(idxs, { date: d, time: profile.commutePmTime || '18:00', from: workLabel, to: stopLabel, label: '中途下车', fare: f1, hasBus: false, eff: effCost(f1, false) });
          pushIfUpcoming(idxs, { date: d, time: '18:45', from: stopLabel, to: homeLabel, label: '中途返家', fare: f2, hasBus: pmBus, eff: effCost(f2, pmBus) });
        } else {
          pushIfUpcoming(idxs, { date: d, time: profile.commutePmTime || '18:00', from: workLabel, to: homeLabel, label: '返程', fare: fc, hasBus: pmBus, eff: effCost(fc, pmBus) });
        }
      }
      // 每日高频多趟（外勤 / 销售 / 跨校区巡课：每日 3~4 趟）
      const extraDaily = (leg !== 'GO' && leg !== 'BACK') ? Math.max(0, Math.min(4, Number(profile.dailyTrips || 2) - 2)) : 0;
      for (let ex = 0; ex < extraDaily; ex++) {
        pushIfUpcoming(idxs, { date: d, time: ex === 0 ? '13:30' : '15:30', from: workLabel, to: homeLabel, label: `日间外勤${ex + 1}`, fare: fc, hasBus: false, eff: effCost(fc, false) });
      }
    }
    if (hasValidWk) {
      const wkLabel = side.weekendDestName || '目的站';
      const fw = Number(side.fareHomeToWeekendDest);
      pushIfUpcoming(idxs, { date: d, time: '10:00', from: homeLabel, to: wkLabel, label: '休息日去程', fare: fw, hasBus: false, eff: effCost(fw, false) });
      pushIfUpcoming(idxs, { date: d, time: '16:00', from: wkLabel, to: homeLabel, label: '休息日返程', fare: fw, hasBus: false, eff: effCost(fw, false) });
    }
    // 寒暑假外出游玩 / 辅导班坐地铁
    const sbOut = profile.studentBreaks;
    if (!work && (note === '寒假' || note === '暑假') && sbOut && sbOut.enabled && sbOut.breakOutingEnabled) {
      const perWk = Number(sbOut.breakOutingPerWeek || 2);
      const outDays = perWk === 1 ? [6] : (perWk === 2 ? [3, 6] : [2, 4, 6]);
      if (outDays.includes(wd)) {
        const bf = Math.max(3, Number(sbOut.breakOutingFare || 5));
        pushIfUpcoming(idxs, { date: d, time: '10:30', from: homeLabel, to: '假期外出', label: `${note}外出去程`, fare: bf, hasBus: false, eff: effCost(bf, false) });
        pushIfUpcoming(idxs, { date: d, time: '17:00', from: '假期外出', to: homeLabel, label: `${note}外出返程`, fare: bf, hasBus: false, eff: effCost(bf, false) });
      }
    }
    rawDays.push({ date: d, wd, isWorkday: work, note, tripIndices: idxs });
    d = addDays(d, 1);
  }

  // 本趟临时改站覆盖：仅覆盖下一趟行程起终点与票价，由全局 DP 实时决定刷计次票还是切普通码
  const tempOv = tracker.tempTripOverride;
  if (tempOv && tempOv.date === startDay && rawTrips.length > 0) {
    const f0 = rawTrips[0];
    const cleanFare = Math.max(3, Number(tempOv.fare || f0.fare));
    rawTrips[0] = {
      ...f0,
      from: tempOv.from || f0.from,
      to: tempOv.to || f0.to,
      label: '临时改站',
      fare: cleanFare,
      eff: effCost(cleanFare, f0.hasBus)
    };
  }

  const calcNormal = (list) => {
    const acc = {};
    let sum = 0;
    for (const t of list) {
      const ym = t.date.slice(0, 7);
      const cur = acc[ym] || 0;
      const metroC = cur >= 90 ? t.fare * 0.9 : t.fare;
      acc[ym] = cur + metroC;
      const net = Math.max(0, metroC - (t.hasBus ? 1 : 0) - promo);
      sum += net;
    }
    return Math.round(sum * 10) / 10;
  };

  const pureNormalFuture = calcNormal(rawTrips);
  const pureNormalTotal = Math.round(((tracker.sunkPassCost || 0) + (tracker.sunkNormalCost || 0) + pureNormalFuture) * 10) / 10;

  const n = rawTrips.length;
  const dp = new Array(n + 1).fill(0);
  const bestStep = new Array(n + 1).fill(null);

  const evalWindow = (startIdx, cap, marginalCents, face, tierRides, isOwned, actDate, expDate, reqFirst) => {
    const win = [];
    let endW = startIdx;
    while (endW < n && rawTrips[endW].date <= expDate) { win.push(endW); endW++; }
    if (win.length === 0) return null;

    let bestCost = 1e12;
    let bestObj = null;
    const unit = face / tierRides;
    const high = win.filter(idx => rawTrips[idx].eff >= unit - 0.1);

    if (win.length <= cap) {
      bestCost = marginalCents + dp[endW];
      bestObj = { nextIdx: endW, tierRides, price: face, isOwned, actDate, lastDate: rawTrips[win[win.length - 1]].date, expDate, used: new Set(win), skipped: new Set() };
    } else if (high.length <= cap) {
      const extras = win.filter(idx => rawTrips[idx].eff < unit - 0.1)
        .sort((a, b) => rawTrips[b].eff - rawTrips[a].eff || a - b)
        .slice(0, cap - high.length);
      const used = new Set([...high, ...extras]);
      let qrCents = 0;
      for (let k = startIdx; k < endW; k++) if (!used.has(k)) qrCents += Math.round(rawTrips[k].eff * 100);
      bestCost = marginalCents + qrCents + dp[endW];
      const maxIdx = Math.max(...Array.from(used));
      bestObj = { nextIdx: endW, tierRides, price: face, isOwned, actDate, lastDate: rawTrips[maxIdx].date, expDate, used, skipped: new Set() };
    }

    if (high.length >= cap) {
      for (let p = cap - 1; p < high.length; p++) {
        const lastIdx = high[p];
        const used = new Set([lastIdx]);
        let pool, need;
        if (reqFirst) {
          if (high[0] !== startIdx) continue;
          used.add(startIdx);
          pool = p > 1 ? high.slice(1, p) : [];
          need = cap - 2;
        } else {
          pool = p > 0 ? high.slice(0, p) : [];
          need = cap - 1;
        }
        if (need < 0 || pool.length < need) continue;
        const sorted = pool.slice().sort((a, b) => rawTrips[b].eff - rawTrips[a].eff || a - b);
        for (let k = 0; k < need; k++) used.add(sorted[k]);

        let qrCents = 0;
        const skipped = new Set();
        for (let idx = startIdx; idx <= lastIdx; idx++) {
          if (!used.has(idx)) {
            qrCents += Math.round(rawTrips[idx].eff * 100);
            if (rawTrips[idx].eff >= unit - 0.1) skipped.add(idx);
          }
        }
        const tot = marginalCents + qrCents + dp[lastIdx + 1];
        if (tot < bestCost) {
          bestCost = tot;
          bestObj = { nextIdx: lastIdx + 1, tierRides, price: face, isOwned, actDate, lastDate: rawTrips[lastIdx].date, expDate, used, skipped };
        }
      }
    }
    return bestObj ? { cost: bestCost, obj: bestObj } : null;
  };

  for (let i = n - 1; i >= 0; i--) {
    let minC = Math.round(rawTrips[i].eff * 100) + dp[i + 1];
    let ch = null;
    if (rawTrips[i].eff >= 4.4) {
      const exp = addDays(rawTrips[i].date, 30);
      for (const tier of PASS_TIERS) {
        const cand = evalWindow(i, tier.rides, tier.price * 100, tier.price, tier.rides, false, rawTrips[i].date, exp, true);
        if (cand && cand.cost < minC) { minC = cand.cost; ch = cand.obj; }
      }
    }
    dp[i] = minC;
    bestStep[i] = ch;
  }

  const chosen = [];
  let cur = 0;
  if (tracker.hasActivePass && tracker.activePass && tracker.activePass.remainingRides > 0 && n > 0) {
    const ap = tracker.activePass;
    if (rawTrips[0].date <= ap.expiryDate) {
      const cand = evalWindow(0, ap.remainingRides, 0, ap.price, ap.tierRides, true, ap.activatedDate, ap.expiryDate, false);
      if (cand) { chosen.push(cand.obj); cur = cand.obj.nextIdx; }
    }
  }
  while (cur < n) {
    const w = bestStep[cur];
    if (!w) cur++; else { chosen.push(w); cur = w.nextIdx; }
  }

  const outTrips = rawTrips.map(t => ({ ...t, payChoice: 'QR', passNum: null, remAfter: null, buyAlert: null, skipPassAlert: false }));
  const recPasses = [];
  let seq = 1;
  chosen.forEach(w => {
    const num = seq++;
    const sorted = Array.from(w.used).sort((a, b) => a - b);
    let stdSum = 0;
    sorted.forEach(i => stdSum += rawTrips[i].eff);
    recPasses.push({
      passNumber: num,
      tierRides: w.tierRides,
      price: w.price,
      isOwned: w.isOwned,
      activateDate: w.actDate,
      lastUsedDate: w.lastDate,
      expiryDate: w.expDate,
      usedRides: sorted.length,
      saved: Math.max(0, Math.round(stdSum - w.price)),
      zeroWasteNote: null
    });
    const initRem = (w.isOwned && tracker.activePass) ? tracker.activePass.remainingRides : w.tierRides;
    sorted.forEach((tIdx, step) => {
      outTrips[tIdx].payChoice = 'PASS';
      outTrips[tIdx].passNum = num;
      outTrips[tIdx].remAfter = initRem - (step + 1);
      if (step === 0 && !w.isOwned) outTrips[tIdx].buyAlert = `启用${w.tierRides}次票(¥${w.price})`;
    });
    w.skipped.forEach(sk => { outTrips[sk].skipPassAlert = true; });
  });

  const allBreakBlocks = HOLIDAY_BLOCKS.slice();
  const sb = profile.studentBreaks;
  if (sb && sb.enabled) {
    if (sb.winterEnabled && sb.winterStart && sb.winterEnd) {
      allBreakBlocks.push({ name: '寒假', s: sb.winterStart, e: sb.winterEnd });
    }
    if (sb.summerEnabled && sb.summerStart && sb.summerEnd) {
      allBreakBlocks.push({ name: '暑假', s: sb.summerStart, e: sb.summerEnd });
    }
  }

  let zeroWasteDays = 0;
  for (let i = 0; i < recPasses.length - 1; i++) {
    const gap = diffDays(recPasses[i].lastUsedDate, recPasses[i + 1].activateDate) - 1;
    if (gap >= 2) {
      const hits = allBreakBlocks.filter(b => b.e >= addDays(recPasses[i].lastUsedDate, 1) && b.s <= addDays(recPasses[i + 1].activateDate, -1));
      const names = Array.from(new Set(hits.map(x => x.name)));
      recPasses[i].zeroWasteNote = names.length > 0
        ? `避开${names.join('/')}省${gap}天`
        : `跳过${gap}天休息日`;
      zeroWasteDays += gap;
    }
  }

  const qrTrips = outTrips.filter(t => t.payChoice === 'QR');
  const comboQrFuture = calcNormal(qrTrips);
  const newPassCash = recPasses.filter(p => !p.isOwned).reduce((s, p) => s + p.price, 0);
  // 严格从此刻向未来比较（过去沉没成本已不可改变，绝不干扰未来最优决策）
  const futureCombo = Math.round((newPassCash + comboQrFuture) * 10) / 10;

  const recommendPass = recPasses.length > 0 && futureCombo < pureNormalFuture - 0.5;
  const bestFuture = recommendPass ? futureCombo : pureNormalFuture;
  const saved = Math.max(0, Math.round((pureNormalFuture - bestFuture) * 10) / 10);
  const skipCount = outTrips.filter(t => t.skipPassAlert).length;

  let diagnostics = null;
  if (tracker.hasActivePass && tracker.activePass) {
    const ap = tracker.activePass;
    const usedSoFar = Math.max(0, ap.tierRides - ap.remainingRides);
    const breakEven = Math.ceil(ap.price / Math.max(3, fc));
    const consumedOrig = usedSoFar * fc;
    const netEarned = consumedOrig - ap.price;
    const winRaw = rawTrips.filter(t => t.date <= ap.expiryDate);
    const winOut = outTrips.filter(t => t.date <= ap.expiryDate);
    const surplus = Math.max(0, ap.remainingRides - winRaw.length);
    const refundable = Math.max(0, ap.price - consumedOrig);
    const qrAll = calcNormal(winRaw);
    const qrKeep = calcNormal(winOut.filter(t => t.payChoice === 'QR'));
    const netRefundGain = Math.round((refundable - (qrAll - qrKeep)) * 10) / 10;
    const recRefund = refundable > 0 && netRefundGain >= 5;
    diagnostics = {
      usedSoFar,
      breakEven,
      isBreakEven: usedSoFar >= breakEven,
      netEarned,
      scheduledBeforeExp: winRaw.length,
      surplus,
      refundable,
      netRefundGain,
      recRefund,
      refundAdvice: recRefund
        ? `建议退票止损：可退 ¥${refundable}，净挽回 ¥${netRefundGain}`
        : (refundable === 0 ? `已回本，可退 ¥0，继续使用` : `可退 ¥${refundable}，继续用更省`)
    };
  }

  const firstTier = recPasses.length > 0 ? `${recPasses[0].tierRides}次票` : '计次票';
  const shareText = recommendPass
    ? `【沪上通勤精算】${homeLabel}⇄${workLabel}（单程¥${fc}，${startDay}起未来一年）\n推荐${firstTier}混搭：未来预计 ¥${bestFuture} vs 纯普通码 ¥${pureNormalFuture}，净省 ¥${saved}！`
    : `【沪上通勤精算】${homeLabel}⇄${workLabel}（单程¥${fc}，${startDay}起未来一年）\n直接刷普通码最省（未来一年约¥${pureNormalFuture}），无需买计次票！`;

  const days = rawDays.map(rd => ({
    ...rd,
    wdText: ['周一','周二','周三','周四','周五','周六','周日'][rd.wd - 1],
    trips: rd.tripIndices.map(i => outTrips[i])
  }));

  const monthsMap = {};
  days.forEach(dy => {
    const ym = dy.date.slice(0, 7);
    if (!monthsMap[ym]) monthsMap[ym] = [];
    monthsMap[ym].push(dy);
  });
  const months = Object.keys(monthsMap).sort().map(ym => ({ ym, days: monthsMap[ym] }));

  return {
    ready: true,
    startDate: startDay,
    endDate: endDay,
    workdayCount: days.filter(x => x.isWorkday).length,
    totalTrips: outTrips.length,
    pureNormalTotal: pureNormalFuture,
    optimalComboTotal: bestFuture,
    futureComboCost: bestFuture,
    saved,
    recommendPass,
    headline: recommendPass ? `推荐${firstTier} · 未来一年省 ¥${saved}` : '直接刷普通码最划算',
    subAdvice: recommendPass
      ? `${recPasses.length}张次票${skipCount > 0 ? ' · ' + skipCount + '趟切普通码' : ''}${zeroWasteDays > 0 ? ' · 避假省' + zeroWasteDays + '天' : ''}`
      : '满90九折/公交优惠后无需买次票',
    recPasses: recommendPass ? recPasses : [],
    trips: outTrips,
    days,
    months,
    skipCount,
    zeroWasteDays,
    diagnostics,
    shareText
  };
}

return {
  PASS_TIERS,
  METRO_LINES,
  estimateFare,
  calculatePlan,
  fmtDate,
  addDays
};

})();
