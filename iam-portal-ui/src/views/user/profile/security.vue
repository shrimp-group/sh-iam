<template>
   <div>
      <el-descriptions :column="1" border class="mfa-status">
         <el-descriptions-item label="TOTP 绑定状态">
            <el-tag :type="state.bound ? 'success' : 'info'">{{ state.bound ? '已绑定' : '未绑定' }}</el-tag>
         </el-descriptions-item>
         <el-descriptions-item label="当前会话验证">
            <el-tag :type="state.verified ? 'success' : 'warning'">{{ state.verified ? '已通过' : '未验证' }}</el-tag>
            <span class="mfa-tip-inline">进入强制 MFA 验证的应用前需先通过验证</span>
         </el-descriptions-item>
      </el-descriptions>

      <div class="mfa-actions">
         <el-button v-if="!state.bound" type="primary" @click="bindRef.open()">绑定 TOTP</el-button>
         <template v-else>
            <el-button type="primary" @click="openChange">更换绑定</el-button>
            <el-button type="danger" @click="openUnbind">解绑</el-button>
         </template>
      </div>

      <!-- 绑定弹窗（共用组件，绑定即完成当前会话验证） -->
      <totp-bind-dialog ref="bindRef" @bound="refreshStatus"/>

      <!-- 解绑弹窗：验证旧动态码（更换绑定时解绑成功后自动进入绑定弹窗） -->
      <el-dialog v-model="unbindDialog.visible" :title="unbindDialog.mode === 'change' ? '更换绑定 - 验证旧动态码' : '解绑 TOTP'"
                 width="420px" append-to-body>
         <el-form label-width="80px">
            <el-form-item label="动态码">
               <el-input v-model="unbindDialog.code" placeholder="请输入当前认证器 6 位动态码" maxlength="6"/>
            </el-form-item>
         </el-form>
         <template #footer>
            <el-button type="danger" @click="submitUnbind">确认{{ unbindDialog.mode === 'change' ? '解绑旧密钥' : '解绑' }}</el-button>
            <el-button @click="unbindDialog.visible = false">取 消</el-button>
         </template>
      </el-dialog>
   </div>
</template>

<script setup>
import {mfaStatus, totpUnbind} from "@/api/mfa"
import TotpBindDialog from "@/views/security/components/totp-bind-dialog.vue"

const { proxy } = getCurrentInstance()

const bindRef = ref()

const state = reactive({
   bound: false,
   verified: false
})

const unbindDialog = reactive({
   visible: false,
   mode: "unbind", // unbind=解绑 / change=更换绑定
   code: ""
})

function refreshStatus() {
   mfaStatus().then(res => {
      state.bound = res.data.totpBound === true
      state.verified = res.data.sessionVerified === true
   })
}

/** 打开解绑弹窗（mode=change 时解绑成功后自动进入绑定弹窗） */
function openUnbind() {
   unbindDialog.mode = "unbind"
   unbindDialog.code = ""
   unbindDialog.visible = true
}

function openChange() {
   unbindDialog.mode = "change"
   unbindDialog.code = ""
   unbindDialog.visible = true
}

/** 确认解绑（需验证旧动态码；解绑后全部会话验证标记失效） */
function submitUnbind() {
   if (!unbindDialog.code || unbindDialog.code.length !== 6) {
      proxy.$modal.msgError("请输入 6 位动态码")
      return
   }
   totpUnbind({code: unbindDialog.code}).then(() => {
      unbindDialog.visible = false
      if (unbindDialog.mode === "change") {
         proxy.$modal.msgSuccess("旧密钥已解绑，请绑定新密钥")
         bindRef.value.open()
      } else {
         proxy.$modal.msgSuccess("解绑成功")
         refreshStatus()
      }
   })
}

onMounted(() => {
   refreshStatus()
})
</script>

<!-- el-dialog 样式使用非 scoped 块 + 专属 class（DOM 传送 body 后 scoped 选择器无法匹配） -->
<style lang="scss">
.mfa-status {
   .mfa-tip-inline {
      margin-left: 8px;
      font-size: 12px;
      color: #909399;
   }
}

.mfa-actions {
   margin-top: 16px;
}
</style>
