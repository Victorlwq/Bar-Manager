Component({
  data: {
    selected: 0,
    list: [{
      pagePath: "/pages/index/index",
      icon: "🏠",
      text: "首页"
    }, {
      pagePath: "/pages/tables/list",
      icon: "🍷",
      text: "台位"
    }, {
      pagePath: "/pages/profile/profile",
      icon: "👤",
      text: "我的"
    }]
  },
  methods: {
    switchTab(e) {
      const data = e.currentTarget.dataset
      const url = data.path
      wx.switchTab({url})
    }
  }
})