const APP_DOWNLOAD_URL = 'https://github.com/tjuszz-dev/shentie-jingsuan/releases';

function createDefaultProfile() {
  return {
    homeStation: '',
    workStation: '',
    routeHint: '',
    fareCommute: 0,
    workScheduleMode: 'LEGAL_WITH_MAKEUP', // LEGAL_WITH_MAKEUP | LEGAL_NO_MAKEUP | SINGLE_SUNDAY_OFF | CUSTOM
    customWorkdays: [1, 2, 3, 4, 5],
    followLegalHolidays: true,
    followLegalMakeup: true,
    busLegs: 0,
    qrPromo: 0,
    commuteAmTime: '08:00',
    commutePmTime: '18:00',
    planStartDate: '2026-12-01',
    planEndDate: '2027-12-31',
    sideTrip: {
      enabled: false,
      workdayStopEnabled: false,
      workdayStopName: '',
      fareWorkToStop: 0,
      fareStopToHome: 0,
      fixedWeekdays: [],
      weekendTripEnabled: false,
      weekendDestName: '',
      fareHomeToWeekendDest: 0,
      weekendDays: [7],
      everyOtherWeek: false
    }
  };
}

App({
  globalData: {
    appDownloadUrl: APP_DOWNLOAD_URL
  },
  getProfile() {
    const saved = wx.getStorageSync('stjs_profile_v2');
    const def = createDefaultProfile();
    if (!saved) return def;
    return {
      ...def,
      ...saved,
      sideTrip: { ...def.sideTrip, ...(saved.sideTrip || {}) }
    };
  },
  saveProfile(p) {
    wx.setStorageSync('stjs_profile_v2', p);
  },
  resetAll() {
    wx.removeStorageSync('stjs_profile');
    wx.removeStorageSync('stjs_tracker');
    wx.removeStorageSync('stjs_profile_v2');
    wx.removeStorageSync('stjs_tracker_v2');
  },
  getTracker() {
    return wx.getStorageSync('stjs_tracker_v2') || {
      hasActivePass: false,
      activePass: null,
      sunkPassCost: 0,
      sunkNormalCost: 0,
      dayOverrides: {},
      logs: []
    };
  },
  saveTracker(t) {
    wx.setStorageSync('stjs_tracker_v2', t);
  },
  copyAppLink() {
    wx.setClipboardData({
      data: APP_DOWNLOAD_URL,
      success: () => {
        wx.showModal({
          title: 'App 下载链接已复制',
          content: '请在手机浏览器粘贴打开下载 App 版：\n' + APP_DOWNLOAD_URL + '\n\n支持自动识别出站通知同步余次、桌面小组件防刷错、动态调整用票与购票方案。',
          showCancel: false,
          confirmText: '知道了'
        });
      },
      fail: () => {
        wx.showModal({
          title: 'App 下载地址',
          content: APP_DOWNLOAD_URL,
          showCancel: false
        });
      }
    });
  }
});
