const request = require('../../utils/request.js');

Page({
  data: {
    groups: [],
    groupMarketersMap: {},
    groupPlayersMap: {},
    showModal: false,
    showEditModal: false,
    newGroupName: '',
    editingGroup: null,
    newGroupCode: ''
  },
  onShow() {
    this.fetchGroups();
  },
  fetchGroups() {
    wx.showLoading({ title: '加载中' });
    request.get('/admin/groups').then(res => {
      this.setData({
        groups: res.data.groups,
        groupMarketersMap: res.data.groupMarketersMap,
        groupPlayersMap: res.data.groupPlayersMap
      });
      wx.hideLoading();
    }).catch(err => {
      wx.hideLoading();
      wx.showToast({ title: '加载失败', icon: 'error' });
    });
  },
  showCreateModal() {
    this.setData({ showModal: true, newGroupName: '' });
  },
  hideCreateModal() {
    this.setData({ showModal: false });
  },
  inputGroupName(e) {
    this.setData({ newGroupName: e.detail.value });
  },
  handleCreate() {
    if (!this.data.newGroupName) return;
    request.post('/admin/groups/create', { name: this.data.newGroupName }).then(res => {
      wx.showToast({ title: '创建成功' });
      this.hideCreateModal();
      this.fetchGroups();
    });
  },
  handleDelete(e) {
    const { id, name } = e.currentTarget.dataset;
    wx.showModal({
      title: '确认删除',
      content: `确定要删除营销组 "${name}" 吗？该操作不可撤销。`,
      confirmColor: '#ef4444',
      success: (res) => {
        if (res.confirm) {
          request.post('/admin/groups/delete', { id }).then(res => {
            wx.showToast({ title: '已删除' });
            this.fetchGroups();
          });
        }
      }
    });
  },
  showEditModal(e) {
    const { group } = e.currentTarget.dataset;
    this.setData({ 
      showEditModal: true, 
      editingGroup: group,
      newGroupCode: group.code
    });
  },
  hideEditModal() {
    this.setData({ showEditModal: false });
  },
  inputGroupCode(e) {
    this.setData({ newGroupCode: e.detail.value });
  },
  handleUpdateCode() {
    const { editingGroup, newGroupCode } = this.data;
    if (!newGroupCode || newGroupCode.length !== 8) {
      wx.showToast({ title: '请输入8位数字代码', icon: 'none' });
      return;
    }
    request.post('/admin/groups/update-code', { 
      id: editingGroup.id, 
      code: newGroupCode 
    }).then(res => {
      wx.showToast({ title: '修改成功' });
      this.hideEditModal();
      this.fetchGroups();
    }).catch(err => {
      wx.showToast({ title: err.message || '修改失败', icon: 'none' });
    });
  }
});
