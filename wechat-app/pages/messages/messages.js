const request = require('../../utils/request.js');

Page({
  data: {
    messages: []
  },
  onLoad() {
    this.fetchMessages();
  },
  onPullDownRefresh() {
    this.fetchMessages();
  },
  fetchMessages() {
    wx.showLoading({ title: '加载中' });
    request.get('/messages').then(res => {
      this.setData({ messages: res.data.reverse() });
      wx.hideLoading();
      wx.stopPullDownRefresh();
    });
  }
});
