const { calculatePlan, fmtDate } = require('../../utils/planner');
const app = getApp();

Page({
  data: {
    monthIdx: 0,
    result: {},
    currentMonth: null
  },

  onShow() {
    this.loadData();
  },

  loadData() {
    const profile = app.getProfile();
    const tracker = app.getTracker();
    const ref = tracker.hasActivePass ? fmtDate(new Date()) : profile.planStartDate;
    const result = calculatePlan(profile, tracker, ref);
    const safeIdx = Math.min(this.data.monthIdx, Math.max(0, result.months.length - 1));
    this.setData({
      result,
      monthIdx: safeIdx,
      currentMonth: result.months[safeIdx] || null
    });
  },

  prevMonth() {
    if (this.data.monthIdx > 0) {
      const idx = this.data.monthIdx - 1;
      this.setData({ monthIdx: idx, currentMonth: this.data.result.months[idx] });
    }
  },
  nextMonth() {
    if (this.data.monthIdx < this.data.result.months.length - 1) {
      const idx = this.data.monthIdx + 1;
      this.setData({ monthIdx: idx, currentMonth: this.data.result.months[idx] });
    }
  },

  onTapDay(e) {
    const ds = e.currentTarget.dataset.date;
    wx.showActionSheet({
      itemList: ['设为「请假 / 居家（不坐地铁）」', '设为「临时加班（需往返通勤）」', '恢复此日默认作息'],
      success: (res) => {
        const tracker = app.getTracker();
        if (!tracker.dayOverrides) tracker.dayOverrides = {};
        if (res.tapIndex === 0) tracker.dayOverrides[ds] = 'REST';
        else if (res.tapIndex === 1) tracker.dayOverrides[ds] = 'WORK';
        else delete tracker.dayOverrides[ds];
        app.saveTracker(tracker);
        this.loadData();
        wx.showToast({ title: '已重算排期', icon: 'success' });
      }
    });
  },

  onCopyPlan() {
    const r = this.data.result;
    const lines = [
      `【申铁精算方案摘要】`,
      `${r.headline}（最优 ${r.optimalComboTotal} 元 vs 纯普通码 ${r.pureNormalTotal} 元）`,
      ...r.recPasses.map(p => `第${p.passNumber}张：${p.activateDate} 启用 ${p.tierRides}次票(${p.price}元)，至 ${p.expiryDate} 用 ${p.usedRides}次`)
    ];
    const copyText = lines.join('\n');
    wx.setClipboardData({
      data: copyText,
      success: () => wx.showToast({ title: '已复制到剪贴板', icon: 'success' }),
      fail: () => wx.showModal({ title: '方案摘要（可长按复制）', content: copyText, showCancel: false })
    });
  },
  onShareAppMessage() {
    return {
      title: '上海地铁通勤计次票逐日刷码排期日历',
      path: '/pages/calc/index'
    };
  },
  onShareTimeline() {
    return {
      title: '上海地铁新规计次票与满90打9折最优排期计算器'
    };
  }
});
