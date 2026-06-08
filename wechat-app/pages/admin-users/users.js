const request = require('../../utils/request.js');

Page({
  data: {
    users: [],
    filteredUsers: [],
    groups: [],
    groupNameMap: {},
    searchQuery: '',
    showModal: false,
    editingUser: null,
    roleLabels: ['管理员', '营销员', '普通玩家'],
    roleValues: ['ADMIN', 'MARKETER', 'CUSTOMER'],
    roleIndex: 0,
    groupNames: [],
    groupIndex: 0,
    roleNames: {
      'ADMIN': '管理员',
      'MARKETER': '营销员',
      'CUSTOMER': '玩家'
    },
    baseUrl: ''
  },
  onShow() {
    this.setData({ baseUrl: getApp().globalData.baseUrl });
    this.fetchData();
  },
  fetchData() {
    wx.showLoading({ title: '加载中' });
    Promise.all([
      request.get('/admin/users'),
      request.get('/admin/groups')
    ]).then(([usersRes, groupsRes]) => {
      const groups = groupsRes.data.groups;
      const groupNameMap = {};
      groups.forEach(g => groupNameMap[g.id] = g.name);
      
      const groupNames = ['未分配', ...groups.map(g => g.name)];

      this.setData({
        users: usersRes.data,
        filteredUsers: usersRes.data,
        groups: groups,
        groupNameMap: groupNameMap,
        groupNames: groupNames
      });
      wx.hideLoading();
    });
  },
  handleSearch(e) {
    const query = e.detail.value.toLowerCase();
    const filtered = this.data.users.filter(u => 
      u.nickname.toLowerCase().includes(query) || 
      u.phone.includes(query)
    );
    this.setData({ searchQuery: query, filteredUsers: filtered });
  },
  showEditModal(e) {
    const user = e.currentTarget.dataset.user;
    const roleIndex = this.data.roleValues.indexOf(user.role);
    
    let groupIndex = 0;
    if (user.marketingGroupId) {
      const idx = this.data.groups.findIndex(g => g.id === user.marketingGroupId);
      if (idx !== -1) groupIndex = idx + 1;
    }

    this.setData({
      showModal: true,
      editingUser: user,
      roleIndex: roleIndex,
      groupIndex: groupIndex
    });
  },
  hideEditModal() {
    this.setData({ showModal: false, editingUser: null });
  },
  onRoleChange(e) {
    this.setData({ roleIndex: e.detail.value });
  },
  onGroupChange(e) {
    this.setData({ groupIndex: e.detail.value });
  },
  handleUpdate() {
    const role = this.data.roleValues[this.data.roleIndex];
    let groupId = null;
    if (this.data.groupIndex > 0) {
      groupId = this.data.groups[this.data.groupIndex - 1].id;
    }

    request.post('/admin/users/update', {
      id: this.data.editingUser.id,
      role: role,
      marketingGroupId: role === 'ADMIN' ? null : groupId
    }).then(res => {
      wx.showToast({ title: '保存成功' });
      this.hideEditModal();
      this.fetchData();
    });
  },
  handleDelete(e) {
    const { id, name } = e.currentTarget.dataset;
    wx.showModal({
      title: '确认删除',
      content: `确定要删除用户 "${name}" 吗？`,
      confirmColor: '#ef4444',
      success: (res) => {
        if (res.confirm) {
          request.post('/admin/users/delete', { id }).then(res => {
            wx.showToast({ title: '已删除' });
            this.fetchData();
          });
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
