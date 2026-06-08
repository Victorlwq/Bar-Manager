App({
  onLaunch() {
    // 展示本地存储能力
    const token = wx.getStorageSync('token');
    if (token) {
      console.log('App launch with token:', token);
    }
  },
  globalData: {
    userInfo: null,
    baseUrl: 'http://localhost:8080'
  }
})
