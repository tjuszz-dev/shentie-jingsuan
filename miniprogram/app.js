const APP_DOWNLOAD_URL = 'https://github.com/tjuszz-dev/shentie-jingsuan/releases';

function createDefaultProfile() {
  return {
    userRole: 'COMMUTER', // COMMUTER(上班族) | STUDENT(学生) | TEACHER(老师)
    homeStation: '',
    workStation: '',
    routeHint: '',
    fareCommute: 0,
    workScheduleMode: 'LEGAL_WITH_MAKEUP', // LEGAL_WITH_MAKEUP | LEGAL_NO_MAKEUP | ALTERNATING_WEEKS | SINGLE_SUNDAY_OFF | WEEKLY_ONCE | CUSTOM
    biweeklyOddSatWork: true, // 大小周：true=单数周六上班，false=双数周六上班
    weeklyOnceGoWd: 1,   // 1=周一 .. 7=周日
    weeklyOnceBackWd: 5, // 5=周五
    customSubMode: 'WEEKDAYS', // WEEKDAYS | SHIFT
    customWorkdays: [1, 2, 3, 4, 5],
    shiftWorkDays: 2,
    shiftRestDays: 2,
    dailyTrips: 2, // 每日通勤趟数：2 / 3 / 4（跑外勤/销售解锁 60/90 次票）
    followLegalHolidays: true,
    followLegalMakeup: true,
    studentBreaks: {
      enabled: false,
      preset: 'K12',
      winterEnabled: true,
      winterStart: '2027-01-23',
      winterEnd: '2027-02-21',
      summerEnabled: true,
      summerStart: '2027-07-01',
      summerEnd: '2027-08-31',
      breakOutingEnabled: false,
      breakOutingPerWeek: 2,
      breakOutingFare: 5
    },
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
      studentBreaks: { ...def.studentBreaks, ...(saved.studentBreaks || {}) },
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
