const request = require('../../utils/request.js');

Page({
  data: {
    marketers: [],
    marketerTables: {},
    groupNames: {},
    loading: false
  },
  onShow() {
    this.fetchMarketers();
  },
  fetchMarketers() {
    this.setData({ loading: true });
    request.get('/marketing/list').then(res => {
      this.setData({
        marketers: res.data.marketers,
        marketerTables: res.data.marketerTables,
        groupNames: res.data.groupNames,
        loading: false
      });
    }).catch(err => {
      this.setData({ loading: false });
      if (err.code === 403) {
        wx.showModal({
          title: '权限提示',
          content: err.message || '暂无权限查看营销列表',
          showCancel: false,
          success: () => {
            wx.navigateBack();
          }
        });
      }
    });
  },
  goToProfile(e) {
    const id = e.currentTarget.dataset.id;
    wx.navigateTo({
      url: `/pages/profile/view?id=${id}`
    });
  }
});
