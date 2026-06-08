const request = require('../../utils/request.js');

Page({
  data: {
    stats: {
      userCount: 0,
      groupCount: 0,
      tableCount: 0
    }
  },
  onShow() {
    this.fetchStats();
  },
  fetchStats() {
    // 这里需要调几个接口来获取统计数据
    Promise.all([
      request.get('/admin/users'),
      request.get('/admin/groups'),
      request.get('/tables')
    ]).then(([usersRes, groupsRes, tablesRes]) => {
      this.setData({
        stats: {
          userCount: usersRes.data.length,
          groupCount: groupsRes.data.groups.length,
          tableCount: tablesRes.data.tables.length
        }
      });
    }).catch(err => {
      console.error('获取统计数据失败', err);
    });
  }
});
