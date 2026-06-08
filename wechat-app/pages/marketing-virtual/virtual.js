const request = require('../../utils/request.js');

Page({
  data: {
    virtualCustomers: [],
    showForm: false,
    newCustomer: { nickname: '', age: 20, gender: 'FEMALE', bio: '', photoPath: '' },
    showMoveModal: false,
    movingUser: null,
    allTables: [],
    selectedTableId: null,
    baseUrl: ''
  },
  onShow() {
    this.setData({ baseUrl: getApp().globalData.baseUrl });
    this.fetchVirtualCustomers();
  },
  async fetchVirtualCustomers() {
    request.get('/marketing/virtual-customers').then(res => {
      this.setData({ virtualCustomers: res.data });
    });
  },
  async showMoveModal(e) {
    const user = e.currentTarget.dataset.user;
    const tablesRes = await request.get('/tables');
    this.setData({
      showMoveModal: true,
      movingUser: user,
      allTables: tablesRes.data.tables,
      selectedTableId: null
    });
  },
  hideMoveModal() {
    this.setData({ showMoveModal: false });
  },
  selectTable(e) {
    this.setData({ selectedTableId: e.currentTarget.dataset.id });
  },
  async handleMove() {
    if (!this.data.selectedTableId) return;
    try {
      await request.post('/tables/move', {
        userId: this.data.movingUser.id,
        targetTableId: this.data.selectedTableId
      });
      wx.showToast({ title: '移动成功' });
      this.hideMoveModal();
      this.fetchVirtualCustomers();
    } catch (err) {
      wx.showToast({ title: err.message || '移动失败', icon: 'none' });
    }
  },
  toggleForm() {
    this.setData({ showForm: !this.data.showForm });
  },
  inputChange(e) {
    const field = e.currentTarget.dataset.field;
    this.setData({ [`newCustomer.${field}`]: e.detail.value });
  },
  async uploadAvatar() {
    try {
      const res = await wx.chooseImage({ 
        count: 1,
        sizeType: ['compressed'],
        sourceType: ['album', 'camera']
      });
      const uploadRes = await request.upload(res.tempFilePaths[0]);
      this.setData({ 'newCustomer.photoPath': uploadRes.url });
    } catch (err) { console.error(err); }
  },
  async handleCreate() {
    const { nickname, age, gender, photoPath } = this.data.newCustomer;
    if (!nickname || !photoPath) {
      wx.showToast({ title: '昵称和头像必填', icon: 'none' });
      return;
    }
    try {
      await request.post('/marketing/virtual-customers/create', this.data.newCustomer);
      wx.showToast({ title: '创建成功' });
      this.setData({ showForm: false, newCustomer: { nickname: '', age: 20, gender: 'FEMALE', bio: '', photoPath: '' } });
      this.fetchVirtualCustomers();
    } catch (err) {
      wx.showToast({ title: err.message || '创建失败', icon: 'none' });
    }
  },
  async handleDelete(e) {
    const id = e.currentTarget.dataset.id;
    wx.showModal({
      title: '提示',
      content: '确定要删除该虚拟客户吗？',
      success: async (res) => {
        if (res.confirm) {
          try {
            await request.post('/marketing/virtual-customers/delete', { id });
            wx.showToast({ title: '已删除' });
            this.fetchVirtualCustomers();
          } catch (err) {
            wx.showToast({ title: err.message || '删除失败', icon: 'none' });
          }
        }
      }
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
