import request from '@sh/ui-core/utils/request';
// 登录 / 验证码为 ui-core 快捷登录框同源协议接口（0.0.31），直接复用包内定义
export {portalLogin, captchaChart} from '@sh/ui-core/api/portal'

export const resetPassword = (data) => {
    return request({url: '/iam-portal/public/sso/reset-password', method: 'post', data})
}

export const userInfo = () => {
  return request({url: '/iam-portal/user/info', method: 'get'})
}

export const portalRegister = (data) => {
  return request({url: '/iam-portal/public/sso/register', method: 'post', data})
}

export const portalAppInfo = (appCode) => {
  return request({url: '/iam-portal/public/sso/app-info', method: 'get', params: {appCode}})
}

// 验证码：tianai 拉取 POW 工作量证明参数（captchaId + captchaData 含 data.POW）
export const tianaiCaptcha = () => request({url: '/iam-portal/public/captcha/tianai', method: 'get'})
