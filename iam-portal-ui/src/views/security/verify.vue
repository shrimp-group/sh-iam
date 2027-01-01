<!-- 安全验证页：进入强制 MFA 应用前的二次验证（拦截入口：login redirect 命中强制应用 / 门户应用入口点击）。
     未绑定 → 强制引导绑定（绑定即完成验证）；已绑定 → 动态码验证；通过后回跳 redirect 目标（无目标回门户首页） -->
<template>
   <div class="security-verify">
      <el-card class="verify-card">
         <h3 class="verify-title">安全验证</h3>
         <p class="verify-desc">进入目标应用前需完成 TOTP 动态码验证</p>

         <!-- 已绑定：动态码验证 -->
         <template v-if="state.bound">
            <el-form label-width="80px" @submit.prevent>
               <el-form-item label="动态码">
                  <el-input v-model="state.code" placeholder="请输入认证器 6 位动态码" maxlength="6" @keyup.enter="submitVerify"/>
               </el-form-item>
               <el-form-item>
                  <el-button type="primary" :loading="state.loading" @click="submitVerify">验证并继续</el-button>
               </el-form-item>
            </el-form>
         </template>
         <!-- 未绑定：强制引导绑定（绑定即完成验证） -->
         <template v-else>
            <el-alert type="warning" :closable="false" title="尚未绑定 TOTP"
                      description="绑定 TOTP 后即可通过安全验证并进入目标应用"/>
            <div class="verify-actions">
               <el-button type="primary" @click="bindRef.open()">去绑定</el-button>
            </div>
         </template>
      </el-card>

      <totp-bind-dialog ref="bindRef" @bound="jump"/>
   </div>
</template>

<script setup>
import {safeTarget} from '@sh/ui-core/utils/safe-target'
import {mfaStatus, mfaVerify} from '@/api/mfa'
import TotpBindDialog from './components/totp-bind-dialog.vue'

const route = useRoute()
const router = useRouter()
const { proxy } = getCurrentInstance()

const bindRef = ref()

const state = reactive({
   bound: false,
   code: '',
   loading: false
})

// 验证/绑定成功后回跳 redirect 目标（站内相对走路由，跨站/绝对整页跳；无目标回门户首页）
function jump() {
   proxy.$modal.msgSuccess('验证通过')
   const target = safeTarget(route.query.redirect)
   if (/^https?:\/\//i.test(target)) {
      window.location.href = target
   } else {
      router.replace(target || '/')
   }
}

async function init() {
   try {
      const res = await mfaStatus()
      state.bound = res.data.totpBound === true
   } catch (e) {
      state.bound = false
   }
   if (!state.bound) {
      // 未绑定直接弹出绑定弹窗（强制引导绑定）
      bindRef.value.open()
   }
}

function submitVerify() {
   if (!state.code || state.code.length !== 6) {
      proxy.$modal.msgError('请输入 6 位动态码')
      return
   }
   state.loading = true
   mfaVerify({code: state.code}).then(() => {
      jump()
   }).finally(() => {
      state.loading = false
   })
}

onMounted(() => {
   init()
})
</script>

<style lang="scss" scoped>
.security-verify {
   display: flex;
   justify-content: center;
   align-items: center;
   height: 100vh;
   // 与登录页同源的浅色渐变背景
   background:
      radial-gradient(circle at 22% 24%, rgba(124, 92, 252, 0.16), transparent 42%),
      radial-gradient(circle at 78% 78%, rgba(255, 155, 107, 0.14), transparent 46%),
      linear-gradient(135deg, #eef2ff 0%, #faf5ff 48%, #fff7ed 100%);

   .verify-card {
      width: 420px;
      padding: 8px 4px;
   }
}

.verify-title {
   margin: 0 auto 8px;
   text-align: center;
   color: #303133;
}

.verify-desc {
   margin: 0 0 20px;
   text-align: center;
   font-size: 13px;
   color: #909399;
}

.verify-actions {
   margin-top: 16px;
   text-align: center;
}
</style>
