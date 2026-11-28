App({
  globalData: {},
  getProfile() {
    return wx.getStorageSync('stjs_profile') || {
      homeStation: '白银路',
      workStation: '陕西南路',
      routeHint: '11号线 → 交通大学换10号线（约29.7km）',
      fareCommute: 8,
      workScheduleMode: 'LEGAL_WITH_MAKEUP',
      passChannel: 'METRO_DADUHUI',
      commuteAmTime: '08:00',
      commutePmTime: '18:00',
      planStartDate: '2026-12-01',
      planEndDate: '2027-12-31',
      sideTrip: {
        enabled: false,
        workdayStopEnabled: true,
        workdayStopName: '真如',
        fareWorkToStop: 4,
        fareStopToHome: 7,
        fixedWeekdays: [2, 4],
        weekendTripEnabled: false,
        weekendDestName: '陈翔公路',
        fareHomeToWeekendDest: 5,
        everyOtherSundayOnly: false
      }
    };
  },
  saveProfile(p) {
    wx.setStorageSync('stjs_profile', p);
  },
  getTracker() {
    return wx.getStorageSync('stjs_tracker') || {
      hasActivePass: false,
      activePass: null,
      sunkPassCost: 0,
      sunkNormalCost: 0,
      dayOverrides: {},
      logs: []
    };
  },
  saveTracker(t) {
    wx.setStorageSync('stjs_tracker', t);
  }
});
