const request = require('../../utils/request');

Page({
  data: {
    user: null,
    group: null,
    isOwn: false,
    canSeeWechat: false,
    baseUrl: '',
    showWatermark: false
  },

  onLoad(options) {
    this.targetId = options.id;
    this.setData({ baseUrl: getApp().globalData.baseUrl });
  },

  onShow() {
    if (typeof this.getTabBar === 'function' && this.getTabBar()) {
      this.getTabBar().setData({
        selected: 2
      })
    }
    this.loadProfile();
  },

  async loadProfile() {
    try {
      let id = this.targetId;
      if (!id) {
        const me = wx.getStorageSync('user');
        if (me) id = me.id;
      }
      
      if (!id) {
        // Fallback to me
        const meRes = await request.get('/auth/me');
        id = meRes.data.id;
      }

      const res = await request.get(`/profile/${id}`);
      this.setData({
        user: res.data.user,
        group: res.data.group,
        canSeeWechat: res.data.canSeeWechat,
        isOwn: res.data.isOwn
      });
      if (res.data.isOwn) {
        wx.setStorageSync('user', res.data.user);
      }
    } catch (err) {
      wx.showToast({ title: '加载失败', icon: 'none' });
    }
  },

  previewImage(e) {
    const url = e.currentTarget.dataset.url;
    const album = (this.data.user.album || [url]).map(item => request.getImageUrl(item));
    wx.previewImage({
      current: request.getImageUrl(url),
      urls: album
    });
  },

  previewImageWithWatermark(e) {
    const url = e.currentTarget.dataset.url;
    const fullUrl = request.getImageUrl(url);
    
    wx.showLoading({ title: '加载中...' });
    this.setData({ showWatermark: true });

    const query = wx.createSelectorQuery();
    query.select('#watermarkCanvas')
      .fields({ node: true, size: true })
      .exec((res) => {
        const canvas = res[0].node;
        const ctx = canvas.getContext('2d');
        const dpr = wx.getSystemInfoSync().pixelRatio;

        const img = canvas.createImage();
        img.onload = () => {
          // 根据图片比例调整 canvas 大小
          const maxWidth = wx.getSystemInfoSync().windowWidth * 0.9;
          const maxHeight = wx.getSystemInfoSync().windowHeight * 0.7;
          let width = img.width;
          let height = img.height;

          if (width > maxWidth) {
            height = (maxWidth / width) * height;
            width = maxWidth;
          }
          if (height > maxHeight) {
            width = (maxHeight / height) * width;
            height = maxHeight;
          }

          canvas.width = width * dpr;
          canvas.height = height * dpr;
          ctx.scale(dpr, dpr);

          // 绘制原图
          ctx.drawImage(img, 0, 0, width, height);

          // 绘制水印
          const nickname = this.data.user.nickname || '喝了么用户';
          const watermarkText = '喝了么 · ' + nickname;
          
          ctx.save();
          ctx.translate(width / 2, height / 2);
          ctx.rotate(-20 * Math.PI / 180);
          ctx.font = `${Math.floor(width / 12)}px sans-serif`;
          ctx.fillStyle = 'rgba(255, 255, 255, 0.3)';
          ctx.textAlign = 'center';
          
          // 平铺水印
          const step = width / 2;
          for (let x = -width; x < width; x += step) {
            for (let y = -height; y < height; y += step) {
              ctx.fillText(watermarkText, x, y);
            }
          }
          ctx.restore();
          wx.hideLoading();
        };
        img.onerror = (err) => {
          console.error(err);
          wx.hideLoading();
          wx.showToast({ title: '图片加载失败', icon: 'none' });
        };
        img.src = fullUrl;
      });
  },

  closeWatermark() {
    this.setData({ showWatermark: false });
  },

  stopBubble() {},

  async saveWatermarkImage() {
    const query = wx.createSelectorQuery();
    query.select('#watermarkCanvas')
      .fields({ node: true, size: true })
      .exec((res) => {
        const canvas = res[0].node;
        wx.canvasToTempFilePath({
          canvas,
          success: (res) => {
            wx.saveImageToPhotosAlbum({
              filePath: res.tempFilePath,
              success: () => wx.showToast({ title: '已保存到相册' }),
              fail: () => wx.showToast({ title: '保存失败', icon: 'none' })
            });
          }
        });
      });
  },

  handleLogout() {
    wx.showModal({
      title: '提示',
      content: '确定要退出登录吗？',
      success: (res) => {
        if (res.confirm) {
          wx.removeStorageSync('token');
          wx.removeStorageSync('user');
          wx.reLaunch({
            url: '/pages/login/login'
          });
        }
      }
    });
  }
});
