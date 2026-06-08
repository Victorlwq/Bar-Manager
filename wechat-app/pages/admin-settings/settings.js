const request = require('../../utils/request.js');

Page({
  data: {
    settings: {
      venueName: '',
      welcomeMessage: '',
      maxTablesPerMarketer: 5
    }
  },
  onLoad() {
    this.fetchSettings();
  },
  fetchSettings() {
    wx.showLoading({ title: '加载中' });
    request.get('/admin/settings').then(res => {
      this.setData({ settings: res.data });
      wx.hideLoading();
    });
  },
  inputSetting(e) {
    const key = e.currentTarget.dataset.key;
    const value = e.detail.value;
    this.setData({
      [`settings.${key}`]: value
    });
  },
  handleSave() {
    wx.showLoading({ title: '保存中' });
    request.post('/admin/settings', this.data.settings).then(() => {
      wx.showToast({ title: '保存成功' });
      wx.hideLoading();
    });
  }
});
