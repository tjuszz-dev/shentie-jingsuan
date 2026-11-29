const { PASS_TIERS, calculatePlan, fmtDate, addDays } = require('../../utils/planner');
const app = getApp();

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
    nextTrip: null
  },

  onShow() {
    this.refresh();
  },

  refresh() {
    const profile = app.getProfile();
    const tracker = app.getTracker();
    const today = fmtDate(new Date());
    const ref = tracker.hasActivePass ? today : profile.planStartDate;
    const result = calculatePlan(profile, tracker, ref);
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
    this.setData({ profile, tracker, result, nextTrip, calibTierIdx, calibRem, calibExp });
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

  onExtraPassSwipe() {
    const tracker = app.getTracker();
    if (!tracker.hasActivePass || !tracker.activePass) {
      wx.showToast({ title: '请先录入当前次票', icon: 'none' });
      return;
    }
    this.mutateTracker('错刷次票 / 多坐1趟', '余次 -1，已重算排期', t => {
      t.activePass.remainingRides = Math.max(0, t.activePass.remainingRides - 1);
    });
  },

  onMisNormalSwipe() {
    const fare = this.data.profile.fareCommute || 5;
    this.mutateTracker(`误刷普通码 (¥${fare})`, '次票未扣，已顺延覆盖', t => {
      t.sunkNormalCost = (t.sunkNormalCost || 0) + fare;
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
