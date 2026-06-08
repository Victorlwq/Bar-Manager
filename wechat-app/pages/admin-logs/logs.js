const request = require('../../utils/request.js');

Page({
  data: {
    logs: []
  },
  onLoad() {
    this.fetchLogs();
  },
  onPullDownRefresh() {
    this.fetchLogs();
  },
  fetchLogs() {
    wx.showLoading({ title: '加载中' });
    request.get('/admin/logs').then(res => {
      // 逆序排列，显示最新日志
      this.setData({ logs: res.data.reverse() });
      wx.hideLoading();
      wx.stopPullDownRefresh();
    });
  }
});
