const request = require('../../utils/request.js');

Page({
  data: {
    user: {},
    groupCode: '',
    baseUrl: ''
  },
  onLoad() {
    this.setData({ baseUrl: getApp().globalData.baseUrl });
    this.fetchUser();
  },
  fetchUser() {
    request.get('/auth/me').then(res => {
      this.setData({ user: res.data });
    });
  },
  inputChange(e) {
    const field = e.currentTarget.dataset.field;
    this.setData({ [`user.${field}`]: e.detail.value });
  },
  inputGroupCode(e) {
    this.setData({ groupCode: e.detail.value });
  },
  async uploadAvatar() {
    try {
      const res = await wx.chooseImage({ 
        count: 1,
        sizeType: ['compressed'],
        sourceType: ['album', 'camera']
      });
      const uploadRes = await request.upload(res.tempFilePaths[0]);
      this.setData({ 'user.photoPath': uploadRes.url });
    } catch (err) { console.error(err); }
  },
  async uploadQr() {
    try {
      const res = await wx.chooseImage({ 
        count: 1,
        sizeType: ['compressed'],
        sourceType: ['album', 'camera']
      });
      const uploadRes = await request.upload(res.tempFilePaths[0]);
      this.setData({ 'user.wechatQrCode': uploadRes.url });
    } catch (err) { console.error(err); }
  },
  async uploadAlbum() {
    if (this.data.user.album && this.data.user.album.length >= 3) {
      wx.showToast({ title: '最多3张', icon: 'none' });
      return;
    }
    try {
      const res = await wx.chooseImage({ 
        count: 1,
        sizeType: ['compressed'],
        sourceType: ['album', 'camera']
      });
      const uploadRes = await request.upload(res.tempFilePaths[0]);
      const album = this.data.user.album || [];
      album.push(uploadRes.url);
      this.setData({ 'user.album': album });
    } catch (err) { console.error(err); }
  },
  clearAlbum() {
    this.setData({ 'user.album': [] });
  },
  async handleSave() {
    try {
      await request.post('/profile/update', this.data.user);
      wx.showToast({ title: '保存成功' });
      setTimeout(() => wx.navigateBack(), 1000);
    } catch (err) {
      wx.showToast({ title: err.message || '保存失败', icon: 'none' });
    }
  },
  async handleBindGroup() {
    if (!this.data.groupCode) return;
    try {
      await request.post('/profile/bind-group', { code: this.data.groupCode });
      wx.showToast({ title: '绑定成功' });
      this.fetchUser();
    } catch (err) {
      wx.showToast({ title: err.message || '绑定失败', icon: 'none' });
    }
  }
});
