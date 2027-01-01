import request from '@sh/ui-core/utils/request';

// MFA 安全验证
// 1. MFA-验证状态（totpBound 是否已绑定 TOTP / sessionVerified 当前会话是否已验证）
export function mfaStatus(params) {
  return request({url: '/iam-portal/user/mfa/status', method: 'get', params})
}

// 2. MFA-TOTP-获取待绑定密钥（返回 secret + otpauthUri，5 分钟有效期）
export function totpPrepare() {
  return request({url: '/iam-portal/user/mfa/totp/prepare', method: 'post'})
}

// 3. MFA-TOTP-绑定（绑定即完成当前会话验证）
export function totpBind(data) {
  return request({url: '/iam-portal/user/mfa/totp/bind', method: 'post', data})
}

// 4. MFA-TOTP-解绑（需验证旧动态码）
export function totpUnbind(data) {
  return request({url: '/iam-portal/user/mfa/totp/unbind', method: 'post', data})
}

// 5. MFA-验证动态码（标记当前会话已验证）
export function mfaVerify(data) {
  return request({url: '/iam-portal/user/mfa/verify', method: 'post', data})
}
