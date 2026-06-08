const request = require('../../utils/request');

Page({
  data: {
    tables: [],
    loading: false
  },

  onShow() {
    if (typeof this.getTabBar === 'function' && this.getTabBar()) {
      this.getTabBar().setData({
        selected: 1
      })
    }
    this.loadTables();
  },

  async loadTables() {
    this.setData({ loading: true });
    try {
      const res = await request({
        url: '/tables',
        method: 'GET'
      });
      if (res.code === 200) {
        this.setData({
          tables: res.data.tables,
          customerCounts: res.data.customerCounts,
          groupNames: res.data.groupNames,
          currentUser: res.data.currentUser
        });
      }
    } catch (err) {
      console.error('加载台位失败', err);
    } finally {
      this.setData({ loading: false });
    }
  },

  goToDetail(e) {
    const id = e.currentTarget.dataset.id;
    wx.navigateTo({
      url: `/pages/table-detail/detail?id=${id}`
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
