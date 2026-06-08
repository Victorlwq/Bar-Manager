const request = require('../../utils/request.js');

Page({
  data: {
    user: {},
    roleLabel: '',
    stats: {},
    group: null,
    settings: {},
    todayCode: '',
    code: '', // 用户输入的4位入场码
    baseUrl: ''
  },
  onShow() {
    this.setData({ baseUrl: getApp().globalData.baseUrl });
    if (typeof this.getTabBar === 'function' && this.getTabBar()) {
      this.getTabBar().setData({
        selected: 0
      })
    }
    const token = wx.getStorageSync('token');
    if (!token) {
      wx.reLaunch({ url: '/pages/login/login' });
      return;
    }
    this.fetchMe();
    this.fetchSettings();
  },
  fetchMe() {
    request.get('/auth/me').then(res => {
      const user = res.data;
      const roleLabels = {
        'ADMIN': '管理员',
        'MARKETER': '营销人员',
        'CUSTOMER': '尊贵玩家'
      };
      this.setData({ 
        user: user,
        roleLabel: roleLabels[user.role] || '玩家'
      });
      wx.setStorageSync('user', user);

      if (user.role === 'ADMIN') {
        this.fetchAdminStats();
      } else if (user.role === 'MARKETER') {
        this.fetchMarketerInfo();
      }
    }).catch(() => {
      wx.reLaunch({ url: '/pages/login/login' });
    });
  },
  fetchSettings() {
    request.get('/admin/settings').then(res => {
      this.setData({ settings: res.data });
    }).catch(() => {});
  },
  fetchAdminStats() {
    Promise.all([
      request.get('/admin/users'),
      request.get('/admin/groups'),
      request.get('/tables')
    ]).then(([usersRes, groupsRes, tablesRes]) => {
      this.setData({
        stats: {
          userCount: usersRes.data.length,
          groupCount: (groupsRes.data.groups || []).length,
          tableCount: (tablesRes.data.tables || []).length
        }
      });
    });
  },
  fetchMarketerInfo() {
    request.get('/marketing/dashboard').then(res => {
      this.setData({
        group: res.data.group
      });
    });
  },
  generateCode() {
    wx.showLoading({ title: '生成中' });
    request.post('/marketing/generate-code').then(res => {
      this.setData({ todayCode: res.data });
      wx.hideLoading();
    }).catch(err => {
      wx.hideLoading();
      wx.showToast({ title: err.message || '生成失败', icon: 'none' });
    });
  },
  inputCode(e) {
    this.setData({ code: e.detail.value });
  },
  handleVerify() {
    if (!this.data.code || this.data.code.length < 4) {
      wx.showToast({ title: '请输入4位验证码', icon: 'none' });
      return;
    }
    request.post('/marketing/verify', { code: this.data.code }).then(() => {
      wx.showToast({ title: '验证成功' });
      this.fetchMe();
    }).catch(err => {
      wx.showToast({ title: err.message || '验证失败', icon: 'none' });
    });
  },
  goToTables() {
    wx.switchTab({ url: '/pages/tables/list' });
  },
  goToProfile() {
    wx.switchTab({ url: '/pages/profile/profile' });
  }
});
