const app = getApp();

Page({
  onGetApp() {
    app.copyAppLink();
  },
  onWipeAll() {
    wx.showModal({
      title: '确认重置？',
      content: '清空本地路线、作息与次票记录。',
      confirmColor: '#DC2626',
      success(res) {
        if (res.confirm) {
          app.resetAll();
          wx.showToast({ title: '已重置', icon: 'success' });
        }
      }
    });
  },
  onShareAppMessage() {
    return {
      title: '上海地铁新票价与计次票省钱精算器',
      path: '/pages/calc/index'
    };
  },
  onShareTimeline() {
    return {
      title: '上海地铁新票价与计次票省钱精算器'
    };
  }
});
