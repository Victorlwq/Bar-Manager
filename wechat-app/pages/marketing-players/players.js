const request = require('../../utils/request.js');

Page({
  data: {
    players: [],
    tables: [],
    marketers: {},
    currentUser: null,
    baseUrl: ''
  },
  onShow() {
    this.setData({ 
      currentUser: wx.getStorageSync('user'),
      baseUrl: getApp().globalData.baseUrl 
    });
    this.fetchPlayers();
  },
  fetchPlayers() {
    request.get('/marketing/players').then(res => {
      this.setData({
        players: res.data.players,
        tables: res.data.tables,
        marketers: res.data.marketers
      });
    });
  },
  async handleMove(e) {
    const userId = e.currentTarget.dataset.id;
    const targetTableId = e.detail.value;
    if (!targetTableId) return;

    try {
      await request.post('/tables/move', { userId, targetTableId });
      wx.showToast({ title: '已移动' });
      this.fetchPlayers();
    } catch (err) {
      wx.showToast({ title: err.message || '操作失败', icon: 'none' });
    }
  },
  async handleKick(e) {
    const userId = e.currentTarget.dataset.id;
    const tableId = e.currentTarget.dataset.table;
    try {
      await request.post('/tables/kick', { userId, tableId });
      wx.showToast({ title: '已踢出' });
      this.fetchPlayers();
    } catch (err) {
      wx.showToast({ title: err.message || '操作失败', icon: 'none' });
    }
  },
  async handleUnbind(e) {
    const userId = e.currentTarget.dataset.id;
    wx.showModal({
      title: '提示',
      content: '确定要解除该玩家的绑定吗？',
      success: async (res) => {
        if (res.confirm) {
          try {
            await request.post('/marketing/players/unbind', { userId });
            wx.showToast({ title: '已解绑' });
            this.fetchPlayers();
          } catch (err) {
            wx.showToast({ title: err.message || '操作失败', icon: 'none' });
          }
        }
      }
    });
  }
});
