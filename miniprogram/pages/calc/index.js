const { METRO_LINES, estimateFare, calculatePlan, fmtDate } = require('../../utils/planner');
const app = getApp();

const lineNames = METRO_LINES.map(l => l.name);

Page({
  data: {
    fareOptions: [3, 4, 5, 6, 7, 8, 9, 10, 11, 12],
    shortFares: [3, 4, 5, 6, 7, 8],
    scheduleModes: [
      { id: 'LEGAL_WITH_MAKEUP', title: '标准法定作息（含调休补班）', desc: '周末双休，法定节假日休息，调休周末上班' },
      { id: 'LEGAL_NO_MAKEUP', title: '双休不补班（外企/弹性）', desc: '周六日及法定假一律休息，调休周末不补班' },
      { id: 'SINGLE_SUNDAY_OFF', title: '单休制（周日休）', desc: '周一至周六上班，周日及法定节假日休息' }
    ],
    busOptions: [
      { v: 0, t: '无公交换乘' },
      { v: 1, t: '单程接驳(-1元/天)' },
      { v: 2, t: '早晚双程(-2元/天)' }
    ],
    promoOptions: [
      { v: 0, t: '无券' },
      { v: 0.5, t: '-0.5元' },
      { v: 1, t: '-1元' },
      { v: 1.5, t: '-1.5元' },
      { v: 2, t: '-2元' }
    ],
    homePickerRange: [lineNames, METRO_LINES[10].stations],
    homePickerVal: [10, 2],
    workPickerRange: [lineNames, METRO_LINES[9].stations],
    workPickerVal: [9, 11],
    stopPickerRange: [lineNames, METRO_LINES[10].stations],
    stopPickerVal: [10, 13],
    wkPickerRange: [lineNames, METRO_LINES[10].stations],
    wkPickerVal: [10, 5],
    profile: {},
    result: {},
    weekdays: []
  },

  onShow() {
    this.reload();
  },

  reload() {
    const profile = app.getProfile();
    const tracker = app.getTracker();
    const ref = tracker.hasActivePass ? fmtDate(new Date()) : profile.planStartDate;
    const result = calculatePlan(profile, tracker, ref);
    const fws = profile.sideTrip.fixedWeekdays || [2, 4];
    const weekdays = [
      { v: 1, t: '周一', active: fws.includes(1) },
      { v: 2, t: '周二', active: fws.includes(2) },
      { v: 3, t: '周三', active: fws.includes(3) },
      { v: 4, t: '周四', active: fws.includes(4) },
      { v: 5, t: '周五', active: fws.includes(5) }
    ];
    this.setData({ profile, result, weekdays });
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
      const est = estimateFare(st, p.workStation);
      p.fareCommute = est.fare;
      p.routeHint = est.route;
      p.sideTrip.fareStopToHome = estimateFare(p.sideTrip.workdayStopName, st).fare;
      p.sideTrip.fareHomeToWeekendDest = estimateFare(st, p.sideTrip.weekendDestName).fare;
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
      const est = estimateFare(p.homeStation, st);
      p.fareCommute = est.fare;
      p.routeHint = est.route;
      p.sideTrip.fareWorkToStop = estimateFare(st, p.sideTrip.workdayStopName).fare;
    });
  },

  swapStations() {
    this.updateAndSave(p => {
      const tmp = p.homeStation;
      p.homeStation = p.workStation;
      p.workStation = tmp;
      const est = estimateFare(p.homeStation, p.workStation);
      p.fareCommute = est.fare;
      p.routeHint = est.route;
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
  onPickBus(e) {
    const v = Number(e.currentTarget.dataset.v);
    this.updateAndSave(p => { p.busLegs = v; });
  },
  onPickPromo(e) {
    const v = Number(e.currentTarget.dataset.v);
    this.updateAndSave(p => { p.qrPromo = v; });
  },
  onCopyShareReport() {
    const text = this.data.result.shareText || '';
    wx.setClipboardData({
      data: text,
      success: () => wx.showToast({ title: '省钱战报已复制', icon: 'success' }),
      fail: () => wx.showModal({ title: '省钱战报（可长按复制）', content: text, showCancel: false })
    });
  },
  onShareAppMessage() {
    return {
      title: `${this.data.profile.homeStation}⇄${this.data.profile.workStation}：${this.data.result.headline}`,
      path: '/pages/calc/index'
    };
  },
  onShareTimeline() {
    return {
      title: `上海地铁新规计次票精算：${this.data.profile.homeStation}⇄${this.data.profile.workStation} ${this.data.result.headline}`
    };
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
      p.sideTrip.fareWorkToStop = estimateFare(p.workStation, st).fare;
      p.sideTrip.fareStopToHome = estimateFare(st, p.homeStation).fare;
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
      const cur = new Set(p.sideTrip.fixedWeekdays || [2, 4]);
      if (cur.has(wd)) cur.delete(wd); else cur.add(wd);
      p.sideTrip.fixedWeekdays = Array.from(cur);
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
      p.sideTrip.fareHomeToWeekendDest = estimateFare(p.homeStation, st).fare;
    });
  },
  onWkFare(e) {
    const f = Number(e.currentTarget.dataset.fare);
    this.updateAndSave(p => { p.sideTrip.fareHomeToWeekendDest = f; });
  },
  goTracker() {
    wx.switchTab({ url: '/pages/tracker/index' });
  }
});
