const { PASS_TIERS, METRO_LINES, estimateFare, calculatePlan, fmtDate, addDays } = require('../../utils/planner');
const app = getApp();

const LINE_NAMES = METRO_LINES.map(l => l.name);
const FIRST_STATIONS = METRO_LINES[0].stations;

function nowStamp() {
  const d = new Date();
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const dd = String(d.getDate()).padStart(2, '0');
  const hh = String(d.getHours()).padStart(2, '0');
  const mi = String(d.getMinutes()).padStart(2, '0');
  return `${mm}-${dd} ${hh}:${mi}`;
}

Page({
  data: {
    tiers: PASS_TIERS,
    calibTierIdx: 1,
    calibRem: 45,
    calibExp: addDays(fmtDate(new Date()), 30),
    profile: {},
    tracker: {},
    result: {},
    nextTrip: null,
    hasTempOverride: false,
    showTempPanel: false,
    tempFrom: '',
    tempTo: '',
    tempFromRange: [LINE_NAMES, FIRST_STATIONS],
    tempFromVal: [0, 0],
    tempToRange: [LINE_NAMES, FIRST_STATIONS],
    tempToVal: [0, 0]
  },

  onShow() {
    this.refresh();
  },

  refresh() {
    const profile = app.getProfile();
    const tracker = app.getTracker();
    const result = calculatePlan(profile, tracker, new Date());
    const nextTrip = result.trips[0] || null;

    let calibTierIdx = this.data.calibTierIdx;
    let calibRem = this.data.calibRem;
    let calibExp = this.data.calibExp;
    if (tracker.hasActivePass && tracker.activePass) {
      const idx = PASS_TIERS.findIndex(x => x.rides === tracker.activePass.tierRides);
      if (idx >= 0) calibTierIdx = idx;
      calibRem = tracker.activePass.remainingRides;
      calibExp = tracker.activePass.expiryDate;
    }
    const todayStr = fmtDate(new Date());
    const hasTempOverride = !!(tracker.tempTripOverride && tracker.tempTripOverride.date === todayStr);
    const tempFrom = this.data.tempFrom || (nextTrip ? nextTrip.from : (profile.homeStation || '人民广场'));
    const tempTo = this.data.tempTo || (nextTrip ? nextTrip.to : (profile.workStation || '静安寺'));
    this.setData({ profile, tracker, result, nextTrip, calibTierIdx, calibRem, calibExp, hasTempOverride, tempFrom, tempTo });
  },

  onToggleTempPanel() {
    const nt = this.data.nextTrip;
    this.setData({
      showTempPanel: !this.data.showTempPanel,
      tempFrom: nt ? nt.from : this.data.tempFrom,
      tempTo: nt ? nt.to : this.data.tempTo
    });
  },
  onTempFromCol(e) {
    if (e.detail.column === 0) {
      const li = e.detail.value;
      this.setData({ tempFromRange: [LINE_NAMES, METRO_LINES[li].stations], tempFromVal: [li, 0] });
    }
  },
  onTempFromPicked(e) {
    const [li, si] = e.detail.value;
    this.setData({ tempFromVal: [li, si], tempFrom: METRO_LINES[li].stations[si] });
  },
  onTempToCol(e) {
    if (e.detail.column === 0) {
      const li = e.detail.value;
      this.setData({ tempToRange: [LINE_NAMES, METRO_LINES[li].stations], tempToVal: [li, 0] });
    }
  },
  onTempToPicked(e) {
    const [li, si] = e.detail.value;
    this.setData({ tempToVal: [li, si], tempTo: METRO_LINES[li].stations[si] });
  },
  onApplyTempTrip() {
    const from = this.data.tempFrom;
    const to = this.data.tempTo;
    if (!from || !to) return;
    const est = estimateFare(from, to);
    const todayStr = fmtDate(new Date());
    this.setData({ showTempPanel: false });
    this.mutateTracker(`临时改站 ${from}→${to}`, `估算 ¥${est.fare}，已重算最优刷码方式`, t => {
      t.tempTripOverride = { date: todayStr, from, to, fare: est.fare };
    });
  },
  onClearTempTrip() {
    this.setData({ showTempPanel: false });
    this.mutateTracker('恢复常规通勤路线', '已清除本趟临时改站', t => {
      t.tempTripOverride = null;
    });
  },

  goCalc() {
    wx.switchTab({ url: '/pages/calc/index' });
  },
  onGetApp() {
    app.copyAppLink();
  },

  mutateTracker(title, note, fn) {
    const t = app.getTracker();
    fn(t);
    t.logs = [{ time: nowStamp(), title, note }, ...(t.logs || [])].slice(0, 20);
    app.saveTracker(t);
    this.refresh();
    wx.showToast({ title: '已重算方案', icon: 'success' });
  },

  onPickTier(e) {
    const idx = Number(e.currentTarget.dataset.idx);
    this.setData({ calibTierIdx: idx, calibRem: PASS_TIERS[idx].rides });
  },
  onRemInput(e) {
    this.setData({ calibRem: Number(e.detail.value || 0) });
  },
  onExpChange(e) {
    this.setData({ calibExp: e.detail.value });
  },

  onSaveCalib() {
    const tier = PASS_TIERS[this.data.calibTierIdx];
    const rem = Math.max(0, Math.min(tier.rides, Number(this.data.calibRem)));
    const exp = this.data.calibExp;
    this.mutateTracker(
      '校准次票余量',
      `${tier.rides}次票 · 剩${rem}次 · ${exp}到期`,
      t => {
        t.hasActivePass = true;
        t.activePass = {
          tierRides: tier.rides,
          price: tier.price,
          remainingRides: rem,
          activatedDate: addDays(exp, -30),
          expiryDate: exp
        };
      }
    );
  },

  onClearPass() {
    this.mutateTracker('切回未持票测算', '重新规划购票节点', t => {
      t.hasActivePass = false;
      t.activePass = null;
    });
  },

  onRideDone() {
    const nt = this.data.nextTrip;
    this.mutateTracker(`完成乘车 ${nt ? nt.from + '→' + nt.to : ''}`, '次票 -1', t => {
      if (t.activePass) t.activePass.remainingRides = Math.max(0, t.activePass.remainingRides - 1);
    });
  },

  onOpenMetroMiniProgram() {
    wx.navigateToMiniProgram({
      appId: 'wxd473eed19a07a13c',
      envVersion: 'release',
      fail: err => {
        if (err && err.errMsg && err.errMsg.indexOf('cancel') >= 0) return;
        wx.showToast({ title: '请直接搜「上海地铁Metro大都会乘车码」', icon: 'none' });
      }
    });
  },

  onExtraPassSwipe() {
    const tracker = app.getTracker();
    if (!tracker.hasActivePass || !tracker.activePass) {
      wx.showToast({ title: '请先录入当前次票', icon: 'none' });
      return;
    }
    wx.showModal({
      title: '错刷了计次票 · 急救最优解',
      content: '① 最优解（0损失）：若刚进站未乘车，立刻找站厅「服务中心人工窗口」，说明“我刚刷错码进站，请帮我取消本次进站记录”，撤销后重刷普通单人码。\n② 若已乘车/出站无法取消：点下方按钮扣减1次，并从此刻起重新规划未来一年最优方案。',
      cancelText: '先找人工',
      confirmText: '无法取消重算',
      success: res => {
        if (res.confirm) {
          this.mutateTracker('错刷次票(无法取消)', '余次 -1，已从此刻重算未来一年最优解', t => {
            t.activePass.remainingRides = Math.max(0, t.activePass.remainingRides - 1);
          });
        } else {
          wx.showToast({ title: '人工撤销后无需重算', icon: 'none' });
        }
      }
    });
  },

  onMisNormalSwipe() {
    const fare = this.data.profile.fareCommute || 5;
    wx.showModal({
      title: '误刷了普通码 · 急救最优解',
      content: '① 最优解（0损失）：若刚进站未乘车，立刻找站厅「服务中心人工窗口」，说明“我刚刷错码进站，请帮我取消本次进站记录”，撤销后重刷计次票码。\n② 若已乘车/出站无法取消：点下方按钮记录本次，系统将保留余次并从此刻起重算未来一年最优排期。',
      cancelText: '先找人工',
      confirmText: '无法取消重算',
      success: res => {
        if (res.confirm) {
          this.mutateTracker(`误刷普通码(¥${fare})`, '次票未扣，已从此刻重算未来一年最优解', t => {
            t.sunkNormalCost = (t.sunkNormalCost || 0) + fare;
          });
        } else {
          wx.showToast({ title: '人工撤销后无需重算', icon: 'none' });
        }
      }
    });
  },

  onTodayLeave() {
    const today = fmtDate(new Date());
    this.mutateTracker(`${today} 请假`, '今日不通勤，已重算', t => {
      if (!t.dayOverrides) t.dayOverrides = {};
      t.dayOverrides[today] = 'REST';
    });
  },

  onTodayWork() {
    const today = fmtDate(new Date());
    this.mutateTracker(`${today} 加班`, '计入今日往返，已重算', t => {
      if (!t.dayOverrides) t.dayOverrides = {};
      t.dayOverrides[today] = 'WORK';
    });
  },

  onShareAppMessage() {
    return {
      title: '上海地铁通勤计次票精算器',
      path: '/pages/calc/index'
    };
  },
  onShareTimeline() {
    return {
      title: '上海地铁计次票精算：刷错码/请假一键重算方案'
    };
  }
});
