<!-- CAS 登录页（应用功能：自 @sh/ui-core LoginView 0.0.8 迁回归属门户）：
     登录态经包内 user store 写父域 Cookie；成功后按 redirect 回跳（子系统整页跳，站内路由跳）；
     验证码为 POW 工作量证明方案：提交前自动无感求解（拉参数 → Worker 计算 nonce），无用户交互验证 UI；
     改密入口常驻（未过期亦可改密），密码过期（loginStatus=48）在提示区额外给改密链接；
     改密模式账号可编辑（预填登录表单账号）；
     提交固定携带 captchaType=pow + captchaId + captchaTrack（POW 一次性消费，每次提交前现求现用）； -->
<template>
  <div class="login" :style="loginBgp ? { backgroundImage: 'url(' + loginBgp + ')' } : undefined">
    <!-- 左侧装饰：动画小人（纯装饰，随鼠标/输入状态/密码可见性互动，小屏隐藏） -->
    <EyeBuddies :is-typing="isTyping" :show-password="passwordVisible" :password-length="(mode === 'change' ? (changeForm.newPassword || '') : (loginForm.password || '')).length" />
    <el-form v-if="mode === 'login'" ref="loginRef" :model="loginForm" :rules="loginRules" class="login-form">
      <h3 class="title">{{ title }}</h3>
      <el-form-item prop="username">
        <el-input v-model="loginForm.username" type="text" size="large" auto-complete="off" placeholder="账号" :prefix-icon="User" @focus="isTyping = true" @blur="isTyping = false" @keyup.enter="handleLogin" />
      </el-form-item>
      <el-form-item prop="password">
        <el-input v-model="loginForm.password" :type="passwordVisible ? 'text' : 'password'" size="large" auto-complete="off" placeholder="密码" :prefix-icon="Lock" @focus="isTyping = true" @blur="isTyping = false" @keyup.enter="handleLogin">
          <template #suffix>
            <el-icon class="pwd-toggle" @click="passwordVisible = !passwordVisible">
              <View v-if="passwordVisible" />
              <Hide v-else />
            </el-icon>
          </template>
        </el-input>
      </el-form-item>
      <el-form-item style="width:100%;">
        <el-button :loading="loading" size="large" type="primary" style="width:100%;" @click.prevent="handleLogin">
          <span v-if="loading">登 录 中...</span>
          <span v-else>登 录</span>
        </el-button>
        <div style="color: orange;">
            {{loginMessage || '&nbsp;'}}
            <a v-if="expiredTip" class="link-type" @click="toChangePassword">修改密码</a>
        </div>
        <el-divider />
        <div style="float: right;">
          <a class="link-type" @click="toChangePassword">修改密码</a>
          <el-divider direction="vertical" />
          <a class="link-type" :href="'/#/register'">立即注册</a>
        </div>
      </el-form-item>
    </el-form>
    <!-- 改密模式：登录页常驻改密入口（未过期亦可改密），提交前同样自动求解 POW -->
    <el-form v-else ref="changePwdRef" :model="changeForm" :rules="changePwdRules" class="login-form">
      <h3 class="title">修改密码</h3>
      <el-form-item prop="username">
        <el-input v-model="loginForm.username" type="text" size="large" auto-complete="off" placeholder="账号" :prefix-icon="User" @focus="isTyping = true" @blur="isTyping = false" @keyup.enter="handleChangePassword" />
      </el-form-item>
      <el-form-item prop="oldPassword">
        <el-input v-model="changeForm.oldPassword" :type="passwordVisible ? 'text' : 'password'" size="large" auto-complete="off" placeholder="旧密码" :prefix-icon="Lock" @focus="isTyping = true" @blur="isTyping = false" @keyup.enter="handleChangePassword">
          <template #suffix>
            <el-icon class="pwd-toggle" @click="passwordVisible = !passwordVisible">
              <View v-if="passwordVisible" />
              <Hide v-else />
            </el-icon>
          </template>
        </el-input>
      </el-form-item>
      <el-form-item prop="newPassword">
        <el-input v-model="changeForm.newPassword" :type="passwordVisible ? 'text' : 'password'" size="large" auto-complete="off" placeholder="新密码" :prefix-icon="Lock" @focus="isTyping = true" @blur="isTyping = false" @keyup.enter="handleChangePassword">
          <template #suffix>
            <el-icon class="pwd-toggle" @click="passwordVisible = !passwordVisible">
              <View v-if="passwordVisible" />
              <Hide v-else />
            </el-icon>
          </template>
        </el-input>
      </el-form-item>
      <el-form-item prop="confirmPassword">
        <el-input v-model="changeForm.confirmPassword" :type="passwordVisible ? 'text' : 'password'" size="large" auto-complete="off" placeholder="确认新密码" :prefix-icon="Lock" @focus="isTyping = true" @blur="isTyping = false" @keyup.enter="handleChangePassword">
          <template #suffix>
            <el-icon class="pwd-toggle" @click="passwordVisible = !passwordVisible">
              <View v-if="passwordVisible" />
              <Hide v-else />
            </el-icon>
          </template>
        </el-input>
      </el-form-item>
      <el-form-item>
        <el-button :loading="changeLoading" size="large" type="primary" style="width:100%;" @click.prevent="handleChangePassword">
          <span v-if="changeLoading">提交中...</span>
          <span v-else>确认修改</span>
        </el-button>
        <div style="color: orange;">
            {{loginMessage || '&nbsp;'}}
        </div>
        <el-divider />
        <div style="float: right;">
          <a class="link-type" @click="backToLogin">返回登录</a>
        </div>
      </el-form-item>
    </el-form>
    <!--  底部  -->
    <div class="el-login-footer">
      <span>{{ footerContent }}</span>
    </div>
  </div>
</template>

<script setup>
import { User, Lock, View, Hide } from '@element-plus/icons-vue'
import { getToken, setToken } from '@sh/ui-core/utils/auth'
import { encrypt } from '@sh/ui-core/utils/jsencrypt'
import { safeTarget } from '@sh/ui-core/utils/safe-target'
import { runtimeEnv, envSuffix } from '../../env.js'
import { portalLogin, portalAppInfo, resetPassword } from '@/api/portal'
import { solvePowCaptcha } from '@/utils/pow-captcha'
import EyeBuddies from '@/components/eye-buddies.vue'

const title = ref(runtimeEnv.title)
const loginBgp = ref('')
const footerContent = 'Copyright © 2018-2025 wangkc. All Rights Reserved.'
const route = useRoute()
const router = useRouter()
const { proxy } = getCurrentInstance()

const loginForm = ref({
  username: undefined,
  password: undefined
})

const loginMessage = ref(null)
// 页面模式：login 登录 / change 密码过期自助改密；48 过期提示链接显隐
const mode = ref('login')
const expiredTip = ref(false)
const changeLoading = ref(false)

// 动画小人联动状态：账号框聚焦中 / 密码明文可见
const isTyping = ref(false)
const passwordVisible = ref(false)

const loginRules = {
  username: [{ required: true, trigger: "blur", message: "请输入您的账号" }],
  password: [{ required: true, trigger: "blur", message: "请输入您的密码" }],
}

// 改密表单与校验：规则沿用后台管理用户重置密码的既有规则
const changeForm = ref({
  oldPassword: undefined,
  newPassword: undefined,
  confirmPassword: undefined
})

const equalToPassword = (rule, value, callback) => {
  if (changeForm.value.newPassword !== value) {
    callback(new Error("两次输入的密码不一致"));
  } else {
    callback();
  }
};

const changePwdRules = {
  oldPassword: [{ required: true, trigger: "blur", message: "旧密码不能为空" }],
  newPassword: [
    { required: true, trigger: "blur", message: "新密码不能为空" },
    { min: 8, max: 20, message: "密码长度应在 8-20 个字符之间", trigger: "blur" }
  ],
  confirmPassword: [
    { required: true, trigger: "blur", message: "确认密码不能为空" },
    { validator: equalToPassword, trigger: "blur" }
  ]
}

const loading = ref(false)
// redirect 取自路由 query（CAS 协议 /#/login?redirect= 落点）
const redirect = route.query.redirect

// 站内相对目标走路由，跨站/绝对目标整页跳
function leaveTo(target) {
  if (/^https?:\/\//i.test(target)) {
    window.location.href = target
  } else {
    router.replace(target || '/')
  }
}

// 已持有登录态：直接回跳，避免重复登录
if (getToken()) {
  leaveTo(safeTarget(redirect))
}

// 从 redirect 解析应用编码：绝对 URL 且 hostname 含 . 且非 IPv4 → 取域名首段；否则回退门户默认编码
function resolveAppCode() {
  const target = route.query.redirect
  if (typeof target === 'string' && /^https?:\/\//i.test(target)) {
    try {
      const hostname = new URL(target).hostname
      if (hostname.indexOf('.') > -1 && !/^\d{1,3}(\.\d{1,3}){3}$/.test(hostname)) {
        return hostname.split('.')[0]
      }
    } catch (e) {
      // 非法 URL 回退默认编码
    }
  }
  return runtimeEnv.appCode
}

// 按目标应用拉取标题与背景：失败或未配置时静默回退默认标题，不阻塞登录
onMounted(() => {
  // 快捷登录框密码过期跳入（pwdExpired=1）：预填账号并直接进入改密模式
  if (route.query.pwdExpired === '1') {
    loginForm.value.username = route.query.username
    toChangePassword()
  }
  portalAppInfo(resolveAppCode()).then(res => {
    const appName = res.data?.appName
    if (!appName) { return }
    title.value = appName + '-单点登录' + envSuffix
    document.title = title.value
    loginBgp.value = res.data?.loginBgp || ''
  }).catch(() => {})
})

async function handleLogin() {
  proxy.$refs.loginRef.validate(async valid => {
    if (valid) {
      loading.value = true
      let captchaParams
      try {
        // 提交前无感求解 POW（拉参数 → Worker 计算 nonce），失败提示重试
        captchaParams = await solvePowCaptcha()
      } catch (e) {
        loginMessage.value = '安全验证失败，请重试'
        loading.value = false
        return
      }
      // 门户自持登录：RSA 加密密码调门户登录接口，token 写父域 Cookie（由包内 auth.js 承担）
      portalLogin({
        username: loginForm.value.username.trim(),
        password: encrypt(loginForm.value.password),
        ...captchaParams
      }).then((res) => {
        if (res.data?.token) {
          setToken(res.data.token)
        }
        loginMessage.value = res.data?.loginMessage
        if (res.data?.loginStatus === 48) {
          // 密码过期：固定提示文案并给改密入口，不自动切表单
          loginMessage.value = '密码已过期，请修改密码后登录'
          expiredTip.value = true
          return;
        }
        expiredTip.value = false
        // 登录失败（后端正常响应）：POW 一次性消费，下次提交前重新求解
        if (res.data?.loginStatus !== 0) {
          return;
        }
        // 成功，600ms后按 redirect 回跳（无 redirect 时回门户首页）
        setTimeout(() => {
          leaveTo(safeTarget(redirect))
        }, 600)
      }).catch(() => {
        // 接口异常静默：错误详情由拦截器提示
      }).finally(() => {
        loading.value = false
      })
    }
  })
}

// 进入改密模式：常驻入口/过期入口共用
function toChangePassword() {
  mode.value = 'change'
}

// 返回登录：清空改密字段
function backToLogin() {
  mode.value = 'login'
  changeForm.value = { oldPassword: undefined, newPassword: undefined, confirmPassword: undefined }
}

async function handleChangePassword() {
  // 账号绑定 loginForm（改密模式可编辑），空值在提交前拦截
  if (!loginForm.value.username || !loginForm.value.username.trim()) {
    loginMessage.value = '请输入您的账号'
    return
  }
  proxy.$refs.changePwdRef.validate(async valid => {
    if (valid) {
      changeLoading.value = true
      let captchaParams
      try {
        // 提交前无感求解 POW，口径与登录一致；验证码一次性消费
        captchaParams = await solvePowCaptcha()
      } catch (e) {
        loginMessage.value = '安全验证失败，请重试'
        changeLoading.value = false
        return
      }
      // 新旧密码均 RSA 加密提交
      resetPassword({
        username: loginForm.value.username.trim(),
        oldPassword: encrypt(changeForm.value.oldPassword),
        newPassword: encrypt(changeForm.value.newPassword),
        ...captchaParams
      }).then(() => {
        // 改密成功：回登录模式，保留用户名，清空改密字段
        mode.value = 'login'
        expiredTip.value = false
        loginMessage.value = '密码修改成功，请使用新密码登录'
        changeForm.value = { oldPassword: undefined, newPassword: undefined, confirmPassword: undefined }
      }).catch((err) => {
        // 业务失败/异常：拦截器已弹出错误详情，提示区同步展示
        loginMessage.value = err?.message || '密码修改失败，请重试'
      }).finally(() => {
        changeLoading.value = false
      })
    }
  })
}

</script>

<style lang='scss' scoped>
.login {
  position: relative;
  display: flex;
  justify-content: right;
  align-items: center;
  height: 100%;
  // 纯 CSS 渐变背景（替代原背景图，加快加载）：紫→白→橘呼应左侧小人配色，叠加两个柔光斑
  background:
    radial-gradient(circle at 22% 24%, rgba(124, 92, 252, 0.16), transparent 42%),
    radial-gradient(circle at 78% 78%, rgba(255, 155, 107, 0.14), transparent 46%),
    linear-gradient(135deg, #eef2ff 0%, #faf5ff 48%, #fff7ed 100%);
  background-size: cover;
  background-position: center;
  padding-right: 15%;
}
.title {
  margin: 0px auto 30px auto;
  text-align: center;
  color: #707070;
}

.login-form {
  border-radius: 6px;
  background: #ffffff;
  width: 400px;
  padding: 25px 25px 5px 25px;
  z-index: 1;
  .el-input {
    height: 40px;
    input {
      height: 40px;
    }
  }
  .input-icon {
    height: 39px;
    width: 14px;
    margin-left: 0px;
  }
}
.login-tip {
  font-size: 13px;
  text-align: center;
  color: #bfbfbf;
}

.el-divider--horizontal {
  margin: 12px 0 0 0;
}

.el-login-footer {
  height: 40px;
  line-height: 40px;
  position: fixed;
  bottom: 0;
  width: 100%;
  text-align: center;
  // 浅色渐变背景下改用深灰，保证可读
  color: #94a3b8;
  font-family: Arial;
  font-size: 12px;
  letter-spacing: 1px;
}
.pwd-toggle {
  cursor: pointer;
}
</style>
