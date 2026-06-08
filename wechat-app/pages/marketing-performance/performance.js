const request = require('../../utils/request.js');

Page({
  data: {
    players: [],
    todayCount: 0,
    totalCount: 0,
    baseUrl: ''
  },
  onShow() {
    this.setData({ baseUrl: getApp().globalData.baseUrl });
    this.fetchPerformance();
  },
  fetchPerformance() {
    request.get('/marketing/performance').then(res => {
      this.setData({ 
        players: res.data.players,
        todayCount: res.data.todayCount,
        totalCount: res.data.totalCount
      });
    });
  }
});
