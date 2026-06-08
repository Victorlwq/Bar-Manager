const request = require('../../utils/request.js');

Page({
  data: {
    phone: '',
    password: '',
    nickname: '',
    age: '',
    gender: 'FEMALE',
    groupCode: ''
  },
  inputPhone(e) { this.setData({ phone: e.detail.value }); },
  inputPassword(e) { this.setData({ password: e.detail.value }); },
  inputNickname(e) { this.setData({ nickname: e.detail.value }); },
  inputAge(e) { this.setData({ age: e.detail.value }); },
  inputGroupCode(e) { this.setData({ groupCode: e.detail.value }); },
  changeGender(e) { this.setData({ gender: e.detail.value }); },
  
  handleRegister() {
    const { phone, password, nickname, age, gender, groupCode } = this.data;
    if (!phone || !password || !nickname || !age) {
      wx.showToast({ title: '请填写完整信息', icon: 'none' });
      return;
    }
    
    request.post('/auth/register', {
      phone, password, nickname, age, gender, groupCode
    }).then(res => {
      wx.showToast({ title: '注册成功' });
      setTimeout(() => {
        wx.navigateTo({ url: '/pages/login/login' });
      }, 1000);
    }).catch(err => {
      wx.showToast({ title: err.message || '注册失败', icon: 'none' });
    });
  }
})
