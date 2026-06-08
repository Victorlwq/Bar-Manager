const config = require('./config.js');
const BASE_URL = config.baseUrl + '/api';

const request = (options) => {
  const token = wx.getStorageSync('token');
  const url = options.url || '';
  const method = options.method || 'GET';
  const data = options.data || {};

  return new Promise((resolve, reject) => {
    wx.request({
      url: BASE_URL + url,
      method: method,
      data: data,
      header: {
        'Authorization': token ? 'Bearer ' + token : '',
        'content-type': 'application/json'
      },
      success: (res) => {
        // 后端返回的是 ApiResponse 结构，包含 code, message, data
        if (res.data.code === 200) {
          resolve(res.data);
        } else if (res.data.code === 401) {
          wx.removeStorageSync('token');
          wx.removeStorageSync('user');
          wx.navigateTo({ url: '/pages/login/login' });
          reject(res.data);
        } else {
          reject(res.data);
        }
      },
      fail: (err) => {
        reject({ code: 500, message: '网络请求失败' });
      }
    });
  });
};

request.get = (url, data) => request({ url, method: 'GET', data });
request.post = (url, data) => request({ url, method: 'POST', data });

request.upload = (filePath) => {
  const token = wx.getStorageSync('token');
  return new Promise((resolve, reject) => {
    wx.uploadFile({
      url: BASE_URL + '/upload',
      filePath: filePath,
      name: 'file',
      header: {
        'Authorization': token ? 'Bearer ' + token : ''
      },
      success: (res) => {
        const data = JSON.parse(res.data);
        if (res.statusCode === 200) {
          resolve(data);
        } else {
          reject(data);
        }
      },
      fail: (err) => {
        reject({ code: 500, message: '上传失败' });
      }
    });
  });
};

request.getImageUrl = (url) => {
  if (!url) return '';
  if (url.startsWith('http')) return url;
  return config.baseUrl + url;
};

module.exports = request;
