const request = require('../../utils/request.js');

Page({
  data: {
    code: '',
    phone: ''
  },
  inputCode(e) {
    this.setData({ code: e.detail.value.toUpperCase() });
  },
  inputPhone(e) {
    this.setData({ phone: e.detail.value });
  },
  handleVerify() {
    if (this.data.code.length < 4 || !this.data.phone) return;
    wx.showLoading({ title: '核销中' });
    request.post('/marketing/verify', { 
      code: this.data.code,
      playerPhone: this.data.phone
    }).then(res => {
      wx.hideLoading();
      wx.showModal({
        title: '核销成功',
        content: '该玩家已成功入场',
        showCancel: false,
        success: () => {
          this.setData({ code: '' });
        }
      });
    }).catch(err => {
      wx.hideLoading();
      wx.showToast({ title: err.message || '核销失败', icon: 'error' });
    });
  }
});
