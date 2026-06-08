const request = require('../../utils/request.js');

Page({
  data: {
    tables: [],
    isAdmin: false,
    showModal: false,
    isEdit: false,
    currentTable: null,
    newTableId: '',
    newTableName: '',
    newCapacity: 4
  },
  onShow() {
    this.fetchData();
  },
  fetchData() {
    wx.showLoading({ title: '加载中' });
    request.get('/tables').then(res => {
      this.setData({
        tables: res.data.tables,
        isAdmin: res.data.currentUser.role === 'ADMIN'
      });
      wx.hideLoading();
    });
  },
  showAddModal() {
    this.setData({
      showModal: true,
      isEdit: false,
      newTableId: '',
      newTableName: '',
      newCapacity: 4
    });
  },
  showEditModal(e) {
    const table = e.currentTarget.dataset.table;
    this.setData({
      showModal: true,
      isEdit: true,
      currentTable: table,
      newCapacity: table.capacity
    });
  },
  hideModal() {
    this.setData({ showModal: false });
  },
  inputTableId(e) { this.setData({ newTableId: e.detail.value }); },
  inputTableName(e) { this.setData({ newTableName: e.detail.value }); },
  inputCapacity(e) { this.setData({ newCapacity: e.detail.value }); },

  handleSubmit() {
    const { isEdit, newTableId, newTableName, newCapacity, currentTable } = this.data;
    if (isEdit) {
      request.post('/tables/manage/update', {
        id: currentTable.id,
        capacity: newCapacity
      }).then(() => {
        wx.showToast({ title: '保存成功' });
        this.hideModal();
        this.fetchData();
      });
    } else {
      if (!newTableId || !newTableName) return;
      request.post('/tables/manage/add', {
        id: newTableId,
        name: newTableName,
        capacity: newCapacity
      }).then(() => {
        wx.showToast({ title: '创建成功' });
        this.hideModal();
        this.fetchData();
      });
    }
  },
  handleDelete(e) {
    const id = e.currentTarget.dataset.id;
    wx.showModal({
      title: '确认删除',
      content: `确定要删除台位 "${id}" 吗？`,
      confirmColor: '#ef4444',
      success: (res) => {
        if (res.confirm) {
          request.post('/tables/manage/delete', { id }).then(() => {
            wx.showToast({ title: '已删除' });
            this.fetchData();
          });
        }
      }
    });
  },
  handleResetAll() {
    wx.showModal({
      title: '警告',
      content: '确定要重置全场台位吗？所有台位信息将被清空并恢复默认设置。',
      confirmColor: '#ef4444',
      success: (res) => {
        if (res.confirm) {
          request.post('/tables/manage/reset').then(() => {
            wx.showToast({ title: '已重置' });
            this.fetchData();
          });
        }
      }
    });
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
