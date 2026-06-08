const request = require('../../utils/request');

Page({
  data: {
    table: null,
    occupants: [],
    isInTable: false,
    currentUser: null,
    canManage: false,
    canShare: false,
    showMoveModal: false,
    showAddPlayerModal: false,
    playerPhone: '',
    movingUser: null,
    allTables: [],
    selectedTableId: null,
    baseUrl: ''
  },

  onLoad(options) {
    this.setData({ baseUrl: getApp().globalData.baseUrl });
    this.tableId = options.id;
    
    // 如果是从分享链接进入，可能带有 fromUserId
    if (options.fromUserId) {
      wx.setStorageSync('invitedBy', options.fromUserId);
    }

    // 逻辑：未注册/未登录用户引导至注册页
    const token = wx.getStorageSync('token');
    if (!token) {
      wx.setStorageSync('targetPage', `/pages/table-detail/detail?id=${this.tableId}`);
      wx.showModal({
        title: '需要注册',
        content: '查看台位详细信息前请先完成注册',
        showCancel: false,
        success: () => {
          wx.navigateTo({ url: '/pages/register/register' });
        }
      });
      return;
    }

    this.loadDetail();
  },

  async loadDetail() {
    try {
      const res = await request({
        url: `/tables/t/${this.tableId}`,
        method: 'GET'
      });
      if (res.code === 200) {
        const { table, occupants, currentUser } = res.data;
        const isInTable = currentUser && currentUser.currentTableId === this.tableId;
        
        // 权限判定：管理员，或者是台位主营销，或者是当前在座用户
        let canManage = false;
        let canShare = false;
        if (currentUser) {
          if (currentUser.role === 'ADMIN') {
            canManage = true;
            canShare = true;
          } else if (currentUser.role === 'MARKETER' && currentUser.id === table.ownerId) {
            canManage = true;
            canShare = true;
          } else if (isInTable) {
            canShare = true;
          }
        }

        this.setData({
          table,
          occupants,
          isInTable,
          currentUser,
          canManage,
          canShare
        });
      }
    } catch (err) {
      console.error('加载台位详情失败', err);
    }
  },

  async showMoveModal(e) {
    const user = e.currentTarget.dataset.user;
    const tablesRes = await request.get('/tables');
    this.setData({
      showMoveModal: true,
      movingUser: user,
      allTables: tablesRes.data.tables.filter(t => t.id !== this.tableId),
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
      this.loadDetail();
    } catch (err) {
      wx.showToast({ title: err.message || '移动失败', icon: 'none' });
    }
  },

  async handleKick(e) {
    const userId = e.currentTarget.dataset.id;
    wx.showModal({
      title: '提示',
      content: '确定要将其踢出台位吗？',
      success: async (res) => {
        if (res.confirm) {
          try {
            await request.post('/tables/kick', { userId, tableId: this.tableId });
            wx.showToast({ title: '已踢出' });
            this.loadDetail();
          } catch (err) {
            wx.showToast({ title: err.message || '操作失败', icon: 'none' });
          }
        }
      }
    });
  },
  showAddPlayerModal() {
    this.setData({ showAddPlayerModal: true, playerPhone: '' });
  },
  hideAddPlayerModal() {
    this.setData({ showAddPlayerModal: false });
  },
  inputPlayerPhone(e) {
    this.setData({ playerPhone: e.detail.value });
  },
  async handleAddPlayer() {
    const { playerPhone } = this.data;
    if (playerPhone.length < 11) {
      wx.showToast({ title: '请输入正确手机号', icon: 'none' });
      return;
    }
    try {
      await request.post('/tables/admin-join', {
        tableId: this.tableId,
        playerPhone
      });
      wx.showToast({ title: '添加成功' });
      this.hideAddPlayerModal();
      this.loadDetail();
    } catch (err) {
      wx.showToast({ title: err.message || '添加失败', icon: 'none' });
    }
  },
  async toggleJoin() {
    const url = this.data.isInTable ? '/tables/leave' : '/tables/join';
    const method = 'POST';
    const data = this.data.isInTable ? {} : { tableId: this.tableId };

    try {
      const res = await request({ url, method, data });
      if (res.code === 200) {
        wx.showToast({
          title: this.data.isInTable ? '已离开' : '已加入',
          icon: 'success'
        });
        this.loadDetail();
      } else {
        wx.showToast({
          title: res.message || '操作失败',
          icon: 'none'
        });
      }
    } catch (err) {
      wx.showToast({
        title: '请求失败',
        icon: 'none'
      });
    }
  },

  goToProfile(e) {
    const id = e.currentTarget.dataset.id;
    if (!id) return;
    wx.navigateTo({
      url: `/pages/profile/view?id=${id}`
    });
  },

  onShareAppMessage() {
    const { table, canShare } = this.data;
    if (!canShare) {
      wx.showToast({ title: '仅限营销或在座成员转发', icon: 'none' });
      return;
    }
    // 获取当前用户信息，以便识别归属
    const user = wx.getStorageSync('user');
    const fromUserId = user ? user.id : '';
    
    return {
      title: `${table.id} ${table.name} 邀请你加入，目前 ${this.data.occupants.length}/${table.capacity}`,
      path: `/pages/table-detail/detail?id=${table.id}&fromUserId=${fromUserId}`,
      imageUrl: table.photoPath || '' // 如果有台位图片
    };
  },

  onShareTimeline() {
    const { table, canShare } = this.data;
    if (!canShare) return {};
    const user = wx.getStorageSync('user');
    const fromUserId = user ? user.id : '';
    return {
      title: `${table.id} ${table.name} 邀你同座`,
      query: `id=${table.id}&fromUserId=${fromUserId}`
    };
  }
});
