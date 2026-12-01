const { METRO_LINES, estimateFare, calculatePlan, fmtDate } = require('../../utils/planner');
const app = getApp();

const lineNames = METRO_LINES.map(l => l.name);

Page({
  data: {
    roles: [
      { id: 'COMMUTER', title: '💼 上班族' },
      { id: 'STUDENT', title: '🎓 学生' },
      { id: 'TEACHER', title: '👩‍🏫 老师' }
    ],
    fareOptions: [3, 4, 5, 6, 7, 8, 9, 10, 11, 12],
    shortFares: [3, 4, 5, 6, 7, 8],
    allScheduleModes: [
      { id: 'LEGAL_WITH_MAKEUP', title: '双休+调休', roles: ['COMMUTER', 'TEACHER'] },
      { id: 'LEGAL_WITH_MAKEUP', title: '每日走读', roles: ['STUDENT'] },
      { id: 'LEGAL_NO_MAKEUP', title: '双休免补班', roles: ['COMMUTER'] },
      { id: 'ALTERNATING_WEEKS', title: '大小周', roles: ['COMMUTER'] },
      { id: 'SINGLE_SUNDAY_OFF', title: '单休', roles: ['COMMUTER'] },
      { id: 'WEEKLY_ONCE', title: '住校每周往返1次', roles: ['STUDENT'] },
      { id: 'WEEKLY_ONCE', title: '每周往返1次', roles: ['TEACHER'] },
      { id: 'CUSTOM', title: '自定义/轮班', roles: ['COMMUTER'] },
      { id: 'CUSTOM', title: '自定义上学日', roles: ['STUDENT'] },
      { id: 'CUSTOM', title: '按课表自定义', roles: ['TEACHER'] }
    ],
    scheduleModes: [],
    destLabel: '公司',
    actionLabel: '上班',
    shiftPresets: [
      { w: 1, r: 1, t: '做1休1' },
      { w: 2, r: 2, t: '做2休2' },
      { w: 4, r: 2, t: '做4休2' },
      { w: 5, r: 2, t: '做5休2' }
    ],
    dailyTripOptions: [
      { v: 2, t: '2趟(往返)' },
      { v: 3, t: '3趟' },
      { v: 4, t: '4趟(高频)' }
    ],
    wdPickerNames: ['周一', '周二', '周三', '周四', '周五', '周六', '周日'],
    breakPresets: [
      { id: 'K12', title: '中小学', ws: '2027-01-23', we: '2027-02-21', ss: '2027-07-01', se: '2027-08-31' },
      { id: 'COLLEGE', title: '高校师生', ws: '2027-01-16', we: '2027-02-28', ss: '2027-07-06', se: '2027-09-05' }
    ],
    busOptions: [
      { v: 0, t: '无' },
      { v: 1, t: '单程-1元' },
      { v: 2, t: '双程-2元' }
    ],
    promoOptions: [
      { v: 0, t: '无' },
      { v: 0.5, t: '-0.5' },
      { v: 1, t: '-1' },
      { v: 1.5, t: '-1.5' },
      { v: 2, t: '-2' }
    ],
    homePickerRange: [lineNames, METRO_LINES[0].stations],
    homePickerVal: [0, 0],
    workPickerRange: [lineNames, METRO_LINES[1].stations],
    workPickerVal: [1, 0],
    stopPickerRange: [lineNames, METRO_LINES[0].stations],
    stopPickerVal: [0, 0],
    wkPickerRange: [lineNames, METRO_LINES[0].stations],
    wkPickerVal: [0, 0],
    profile: {},
    result: {},
    customDayItems: [],
    stopDayItems: [],
    wkDayItems: []
  },

  onShow() {
    this.reload();
  },

  reload() {
    const profile = app.getProfile();
    const tracker = app.getTracker();
    const ref = tracker.hasActivePass ? fmtDate(new Date()) : profile.planStartDate;
    const result = calculatePlan(profile, tracker, ref);

    const cw = profile.customWorkdays || [1, 2, 3, 4, 5];
    const labels = ['一', '二', '三', '四', '五', '六', '日'];
    const customDayItems = labels.map((t, i) => ({ v: i + 1, t, active: cw.includes(i + 1) }));

    const sw = (profile.sideTrip && profile.sideTrip.fixedWeekdays) || [];
    const stopDayItems = labels.map((t, i) => ({ v: i + 1, t: '周' + t, active: sw.includes(i + 1) }));

    const ww = (profile.sideTrip && profile.sideTrip.weekendDays) || [7];
    const wkDayItems = [
      { v: 6, t: '周六', active: ww.includes(6) },
      { v: 7, t: '周日', active: ww.includes(7) }
    ];

    const role = profile.userRole || 'COMMUTER';
    const scheduleModes = this.data.allScheduleModes.filter(m => m.roles.includes(role));
    const destLabel = role === 'COMMUTER' ? '公司' : '学校';
    const actionLabel = role === 'COMMUTER' ? '上班' : (role === 'STUDENT' ? '上学' : '到校');

    this.setData({ profile, result, customDayItems, stopDayItems, wkDayItems, scheduleModes, destLabel, actionLabel });
  },

  onPickRole(e) {
    const role = e.currentTarget.dataset.role;
    this.updateAndSave(p => {
      p.userRole = role;
      if (role === 'COMMUTER') {
        p.studentBreaks.enabled = false;
        if (p.workScheduleMode === 'WEEKLY_ONCE') p.workScheduleMode = 'LEGAL_WITH_MAKEUP';
      } else if (role === 'STUDENT') {
        p.studentBreaks.enabled = true;
        if (p.workScheduleMode === 'LEGAL_NO_MAKEUP' || p.workScheduleMode === 'ALTERNATING_WEEKS' || p.workScheduleMode === 'SINGLE_SUNDAY_OFF') {
          p.workScheduleMode = 'LEGAL_WITH_MAKEUP';
        }
      } else if (role === 'TEACHER') {
        p.studentBreaks.enabled = true;
        p.studentBreaks.preset = 'COLLEGE';
        p.studentBreaks.winterStart = '2027-01-16';
        p.studentBreaks.winterEnd = '2027-02-28';
        p.studentBreaks.summerStart = '2027-07-06';
        p.studentBreaks.summerEnd = '2027-09-05';
        if (p.workScheduleMode === 'LEGAL_NO_MAKEUP' || p.workScheduleMode === 'ALTERNATING_WEEKS' || p.workScheduleMode === 'SINGLE_SUNDAY_OFF') {
          p.workScheduleMode = 'LEGAL_WITH_MAKEUP';
        }
      }
    });
  },

  updateAndSave(mutator) {
    const p = app.getProfile();
    mutator(p);
    app.saveProfile(p);
    this.reload();
  },

  onHomeColChange(e) {
    if (e.detail.column === 0) {
      const idx = e.detail.value;
      this.setData({
        'homePickerRange[1]': METRO_LINES[idx].stations,
        homePickerVal: [idx, 0]
      });
    }
  },
  onHomePicked(e) {
    const [lIdx, sIdx] = e.detail.value;
    const st = METRO_LINES[lIdx].stations[sIdx];
    this.updateAndSave(p => {
      p.homeStation = st;
      if (p.workStation) {
        const est = estimateFare(st, p.workStation);
        p.fareCommute = est.fare;
        p.routeHint = est.route;
      }
      if (p.sideTrip.workdayStopName) {
        p.sideTrip.fareStopToHome = estimateFare(p.sideTrip.workdayStopName, st).fare;
      }
      if (p.sideTrip.weekendDestName) {
        p.sideTrip.fareHomeToWeekendDest = estimateFare(st, p.sideTrip.weekendDestName).fare;
      }
    });
  },

  onWorkColChange(e) {
    if (e.detail.column === 0) {
      const idx = e.detail.value;
      this.setData({
        'workPickerRange[1]': METRO_LINES[idx].stations,
        workPickerVal: [idx, 0]
      });
    }
  },
  onWorkPicked(e) {
    const [lIdx, sIdx] = e.detail.value;
    const st = METRO_LINES[lIdx].stations[sIdx];
    this.updateAndSave(p => {
      p.workStation = st;
      if (p.homeStation) {
        const est = estimateFare(p.homeStation, st);
        p.fareCommute = est.fare;
        p.routeHint = est.route;
      }
      if (p.sideTrip.workdayStopName) {
        p.sideTrip.fareWorkToStop = estimateFare(st, p.sideTrip.workdayStopName).fare;
      }
    });
  },

  swapStations() {
    this.updateAndSave(p => {
      if (!p.homeStation && !p.workStation) return;
      const tmp = p.homeStation;
      p.homeStation = p.workStation;
      p.workStation = tmp;
      if (p.homeStation && p.workStation) {
        const est = estimateFare(p.homeStation, p.workStation);
        p.fareCommute = est.fare;
        p.routeHint = est.route;
      }
    });
  },

  onPickCommuteFare(e) {
    const fare = Number(e.currentTarget.dataset.fare);
    this.updateAndSave(p => { p.fareCommute = fare; });
  },

  onSelectMode(e) {
    const id = e.currentTarget.dataset.id;
    this.updateAndSave(p => { p.workScheduleMode = id; });
  },
  onToggleCustomDay(e) {
    const wd = Number(e.currentTarget.dataset.wd);
    this.updateAndSave(p => {
      p.workScheduleMode = 'CUSTOM';
      const cur = new Set(p.customWorkdays || [1, 2, 3, 4, 5]);
      if (cur.has(wd)) cur.delete(wd); else cur.add(wd);
      p.customWorkdays = Array.from(cur).sort();
    });
  },
  onToggleHoliday(e) {
    this.updateAndSave(p => {
      p.workScheduleMode = 'CUSTOM';
      p.followLegalHolidays = e.detail.value;
    });
  },
  onToggleMakeup(e) {
    this.updateAndSave(p => {
      p.workScheduleMode = 'CUSTOM';
      p.followLegalMakeup = e.detail.value;
    });
  },
  onToggleBiweeklyAnchor(e) {
    const odd = e.currentTarget.dataset.odd === '1';
    this.updateAndSave(p => { p.biweeklyOddSatWork = odd; });
  },
  onPickCustomSub(e) {
    const sub = e.currentTarget.dataset.sub;
    this.updateAndSave(p => {
      p.workScheduleMode = 'CUSTOM';
      p.customSubMode = sub;
      if (sub === 'SHIFT') p.followLegalHolidays = false;
    });
  },
  onPickShiftPreset(e) {
    const w = Number(e.currentTarget.dataset.w);
    const r = Number(e.currentTarget.dataset.r);
    this.updateAndSave(p => {
      p.workScheduleMode = 'CUSTOM';
      p.customSubMode = 'SHIFT';
      p.shiftWorkDays = w;
      p.shiftRestDays = r;
      p.followLegalHolidays = false;
    });
  },
  onStepShift(e) {
    const field = e.currentTarget.dataset.field;
    const delta = Number(e.currentTarget.dataset.delta);
    this.updateAndSave(p => {
      p.workScheduleMode = 'CUSTOM';
      p.customSubMode = 'SHIFT';
      p[field] = Math.max(1, Math.min(14, Number(p[field] || 2) + delta));
    });
  },
  onPickDailyTrips(e) {
    const v = Number(e.currentTarget.dataset.v);
    this.updateAndSave(p => { p.dailyTrips = v; });
  },
  onPickGoWd(e) {
    const wd = Number(e.detail.value) + 1;
    this.updateAndSave(p => { p.weeklyOnceGoWd = wd; });
  },
  onPickBackWd(e) {
    const wd = Number(e.detail.value) + 1;
    this.updateAndSave(p => { p.weeklyOnceBackWd = wd; });
  },
  onToggleBreaks(e) {
    this.updateAndSave(p => { p.studentBreaks.enabled = e.detail.value; });
  },
  onPickBreakPreset(e) {
    const id = e.currentTarget.dataset.id;
    const preset = this.data.breakPresets.find(x => x.id === id);
    if (!preset) return;
    this.updateAndSave(p => {
      p.studentBreaks.enabled = true;
      p.studentBreaks.preset = id;
      p.studentBreaks.winterEnabled = true;
      p.studentBreaks.winterStart = preset.ws;
      p.studentBreaks.winterEnd = preset.we;
      p.studentBreaks.summerEnabled = true;
      p.studentBreaks.summerStart = preset.ss;
      p.studentBreaks.summerEnd = preset.se;
    });
  },
  onToggleWinter(e) {
    this.updateAndSave(p => { p.studentBreaks.winterEnabled = e.detail.value; });
  },
  onWinterStart(e) {
    this.updateAndSave(p => { p.studentBreaks.winterStart = e.detail.value; p.studentBreaks.preset = 'CUSTOM'; });
  },
  onWinterEnd(e) {
    this.updateAndSave(p => { p.studentBreaks.winterEnd = e.detail.value; p.studentBreaks.preset = 'CUSTOM'; });
  },
  onToggleSummer(e) {
    this.updateAndSave(p => { p.studentBreaks.summerEnabled = e.detail.value; });
  },
  onSummerStart(e) {
    this.updateAndSave(p => { p.studentBreaks.summerStart = e.detail.value; p.studentBreaks.preset = 'CUSTOM'; });
  },
  onSummerEnd(e) {
    this.updateAndSave(p => { p.studentBreaks.summerEnd = e.detail.value; p.studentBreaks.preset = 'CUSTOM'; });
  },
  onToggleBreakOuting(e) {
    this.updateAndSave(p => { p.studentBreaks.breakOutingEnabled = e.detail.value; });
  },
  onPickBreakOutingPerWk(e) {
    const v = Number(e.currentTarget.dataset.v);
    this.updateAndSave(p => { p.studentBreaks.breakOutingPerWeek = v; });
  },
  onPickBreakOutingFare(e) {
    const f = Number(e.currentTarget.dataset.fare);
    this.updateAndSave(p => { p.studentBreaks.breakOutingFare = f; });
  },

  onPickBus(e) {
    const v = Number(e.currentTarget.dataset.v);
    this.updateAndSave(p => { p.busLegs = v; });
  },
  onPickPromo(e) {
    const v = Number(e.currentTarget.dataset.v);
    this.updateAndSave(p => { p.qrPromo = v; });
  },

  onToggleSide(e) {
    this.updateAndSave(p => { p.sideTrip.enabled = e.detail.value; });
  },
  onToggleWorkStop(e) {
    this.updateAndSave(p => { p.sideTrip.workdayStopEnabled = e.detail.value; });
  },
  onStopColChange(e) {
    if (e.detail.column === 0) {
      const idx = e.detail.value;
      this.setData({ 'stopPickerRange[1]': METRO_LINES[idx].stations, stopPickerVal: [idx, 0] });
    }
  },
  onStopPicked(e) {
    const [lIdx, sIdx] = e.detail.value;
    const st = METRO_LINES[lIdx].stations[sIdx];
    this.updateAndSave(p => {
      p.sideTrip.workdayStopName = st;
      p.sideTrip.fareWorkToStop = p.workStation ? estimateFare(p.workStation, st).fare : 4;
      p.sideTrip.fareStopToHome = p.homeStation ? estimateFare(st, p.homeStation).fare : 4;
    });
  },
  onStopFare1(e) {
    const f = Number(e.currentTarget.dataset.fare);
    this.updateAndSave(p => { p.sideTrip.fareWorkToStop = f; });
  },
  onStopFare2(e) {
    const f = Number(e.currentTarget.dataset.fare);
    this.updateAndSave(p => { p.sideTrip.fareStopToHome = f; });
  },
  onToggleFixedWd(e) {
    const wd = Number(e.currentTarget.dataset.wd);
    this.updateAndSave(p => {
      const cur = new Set(p.sideTrip.fixedWeekdays || []);
      if (cur.has(wd)) cur.delete(wd); else cur.add(wd);
      p.sideTrip.fixedWeekdays = Array.from(cur).sort();
    });
  },

  onToggleWkTrip(e) {
    this.updateAndSave(p => { p.sideTrip.weekendTripEnabled = e.detail.value; });
  },
  onWkColChange(e) {
    if (e.detail.column === 0) {
      const idx = e.detail.value;
      this.setData({ 'wkPickerRange[1]': METRO_LINES[idx].stations, wkPickerVal: [idx, 0] });
    }
  },
  onWkPicked(e) {
    const [lIdx, sIdx] = e.detail.value;
    const st = METRO_LINES[lIdx].stations[sIdx];
    this.updateAndSave(p => {
      p.sideTrip.weekendDestName = st;
      p.sideTrip.fareHomeToWeekendDest = p.homeStation ? estimateFare(p.homeStation, st).fare : 4;
    });
  },
  onWkFare(e) {
    const f = Number(e.currentTarget.dataset.fare);
    this.updateAndSave(p => { p.sideTrip.fareHomeToWeekendDest = f; });
  },
  onToggleWkDay(e) {
    const wd = Number(e.currentTarget.dataset.wd);
    this.updateAndSave(p => {
      const cur = new Set(p.sideTrip.weekendDays || [7]);
      if (cur.has(wd) && cur.size > 1) cur.delete(wd); else cur.add(wd);
      p.sideTrip.weekendDays = Array.from(cur).sort();
    });
  },
  onToggleBiweekly(e) {
    this.updateAndSave(p => { p.sideTrip.everyOtherWeek = e.detail.value; });
  },

  onCopyShareReport() {
    const text = this.data.result.shareText || '';
    if (!text) return;
    wx.setClipboardData({
      data: text,
      success: () => wx.showToast({ title: '已复制战报', icon: 'success' }),
      fail: () => wx.showModal({ title: '方案结论', content: text, showCancel: false })
    });
  },
  onGetApp() {
    app.copyAppLink();
  },
  goTracker() {
    wx.switchTab({ url: '/pages/tracker/index' });
  },
  onShareAppMessage() {
    const p = this.data.profile;
    const r = this.data.result;
    return {
      title: r.ready ? `${p.homeStation || '通勤'}⇄${p.workStation || '地铁'}：${r.headline}` : '上海地铁新规计次票与满90九折精算器',
      path: '/pages/calc/index'
    };
  },
  onShareTimeline() {
    const r = this.data.result;
    return {
      title: r.ready ? `上海地铁计次票精算：${r.headline}` : '上海地铁新规计次票省钱精算器'
    };
  }
});
