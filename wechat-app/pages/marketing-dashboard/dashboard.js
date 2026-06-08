const request = require('../../utils/request.js');

Page({
  data: {
    marketer: {},
    group: {},
    groupMarketers: [],
    code: ''
  },
  onShow() {
    this.fetchDashboard();
  },
  fetchDashboard() {
    request.get('/marketing/dashboard').then(res => {
      this.setData({
        marketer: res.data.marketer,
        group: res.data.group,
        groupMarketers: res.data.groupMarketers
      });
    });
  },
  generateCode() {
    request.post('/marketing/generate-code').then(res => {
      this.setData({ code: res.data });
    });
  },
  goToProfile(e) {
    const id = e.currentTarget.dataset.id;
    if (!id) return;
    wx.navigateTo({
      url: `/pages/profile/view?id=${id}`
    });
  }
});
