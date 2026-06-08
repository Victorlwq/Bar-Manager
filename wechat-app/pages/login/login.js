const request = require('../../utils/request.js');

Page({
  data: {
    phone: '',
    password: ''
  },
  inputPhone(e) { this.setData({ phone: e.detail.value }); },
  inputPassword(e) { this.setData({ password: e.detail.value }); },
  handleLogin() {
    if (!this.data.phone || !this.data.password) {
      wx.showToast({ title: '请输入手机号和密码', icon: 'none' });
      return;
    }
    request.post('/auth/login', {
      phone: this.data.phone,
      password: this.data.password
    }).then(res => {
      // 现在的 res 是 ApiResponse { code, message, data }
      // 数据实际上在 res.data 中
      const data = res.data;
      wx.setStorageSync('token', data.token);
      wx.setStorageSync('user', data.user);
      wx.showToast({ title: '登录成功' });
      setTimeout(() => {
        const targetPage = wx.getStorageSync('targetPage');
        if (targetPage) {
          wx.removeStorageSync('targetPage');
          // 如果目标页面是 TabBar 页面，需要用 switchTab，但 detail 不是
          wx.redirectTo({ url: targetPage });
        } else {
          wx.switchTab({ url: '/pages/index/index' });
        }
      }, 1000);
    }).catch(err => {
      // 错误响应也是 ApiResponse 或者 { code, message }
      const message = (err && err.message) || '登录失败';
      wx.showToast({ title: message, icon: 'none' });
    });
  },
  goToRegister() {
    wx.navigateTo({ url: '/pages/register/register' });
  }
})
