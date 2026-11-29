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

  goCalc() {
    wx.switchTab({ url: '/pages/calc/index' });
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
      itemList: ['设为休息（不坐地铁）', '设为加班（往返通勤）', '恢复默认作息'],
      success: (res) => {
        const tracker = app.getTracker();
        if (!tracker.dayOverrides) tracker.dayOverrides = {};
        if (res.tapIndex === 0) tracker.dayOverrides[ds] = 'REST';
        else if (res.tapIndex === 1) tracker.dayOverrides[ds] = 'WORK';
        else delete tracker.dayOverrides[ds];
        app.saveTracker(tracker);
        this.loadData();
        wx.showToast({ title: '已重算', icon: 'success' });
      }
    });
  },

  onCopyPlan() {
    const r = this.data.result;
    const lines = [
      `【沪上通勤精算排期】${r.headline}`,
      ...r.recPasses.map(p => `#${p.passNumber}：${p.activateDate} 启用${p.tierRides}次票(¥${p.price}) → ${p.expiryDate}`)
    ];
    const copyText = lines.join('\n');
    wx.setClipboardData({
      data: copyText,
      success: () => wx.showToast({ title: '已复制', icon: 'success' }),
      fail: () => wx.showModal({ title: '方案摘要', content: copyText, showCancel: false })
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
      title: '上海地铁计次票与满90九折最优排期计算器'
    };
  }
});
