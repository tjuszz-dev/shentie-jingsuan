Page({
  onWipeAll() {
    wx.showModal({
      title: '确认重置？',
      content: '将清空本地保存的通勤路线、计次票余次与全部纠偏记录。',
      confirmColor: '#DC2626',
      success(res) {
        if (res.confirm) {
          wx.clearStorageSync();
          wx.showToast({ title: '本地数据已清空', icon: 'success' });
        }
      }
    });
  },
  onShareAppMessage() {
    return {
      title: '2026上海地铁新票价阶梯与计次票省钱精算器',
      path: '/pages/calc/index'
    };
  },
  onShareTimeline() {
    return {
      title: '2026上海地铁新票价阶梯与计次票省钱精算器'
    };
  }
});
