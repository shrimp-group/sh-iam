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
         <el-button v-if="!state.bound" type="primary" @click="openBind">绑定 TOTP</el-button>
         <template v-else>
            <el-button type="primary" @click="openChange">更换绑定</el-button>
            <el-button type="danger" @click="openUnbind">解绑</el-button>
         </template>
      </div>

      <!-- 绑定弹窗：扫码/密钥 + 动态码（换绑时在解绑旧密钥后自动进入） -->
      <el-dialog v-model="bindDialog.visible" title="绑定 TOTP" width="420px" append-to-body>
         <div class="mfa-bind-qrcode">
            <img v-if="bindDialog.qrCodeBase64" :src="bindDialog.qrCodeBase64" alt="TOTP 二维码"/>
            <div class="mfa-bind-tip">使用认证器 App（如 Google Authenticator）扫码，或手动输入密钥</div>
         </div>
         <el-form label-width="80px">
            <el-form-item label="密钥">
               <el-input v-model="bindDialog.secret" readonly>
                  <template #append>
                     <el-button @click="copySecret">复制</el-button>
                  </template>
               </el-input>
            </el-form-item>
            <el-form-item label="动态码">
               <el-input v-model="bindDialog.code" placeholder="请输入认证器 6 位动态码" maxlength="6"/>
            </el-form-item>
         </el-form>
         <template #footer>
            <el-button type="primary" @click="submitBind">确认绑定</el-button>
            <el-button @click="bindDialog.visible = false">取 消</el-button>
         </template>
      </el-dialog>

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
import {mfaStatus, totpPrepare, totpBind, totpUnbind} from "@/api/mfa"

const { proxy } = getCurrentInstance()

const state = reactive({
   bound: false,
   verified: false
})

const bindDialog = reactive({
   visible: false,
   secret: "",
   otpauthUri: "",
   qrCodeBase64: "",
   code: ""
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

/** 打开绑定弹窗：获取待绑定密钥（二维码由后端生成 base64 返回） */
function openBind() {
   totpPrepare().then(res => {
      bindDialog.secret = res.data.secret
      bindDialog.otpauthUri = res.data.otpauthUri
      bindDialog.qrCodeBase64 = res.data.qrCodeBase64
      bindDialog.code = ""
      bindDialog.visible = true
   })
}

/** 确认绑定（绑定即完成当前会话验证） */
function submitBind() {
   if (!bindDialog.code || bindDialog.code.length !== 6) {
      proxy.$modal.msgError("请输入 6 位动态码")
      return
   }
   totpBind({code: bindDialog.code}).then(() => {
      bindDialog.visible = false
      proxy.$modal.msgSuccess("绑定成功")
      refreshStatus()
   })
}

/** 打开解绑弹窗（mode=change 时解绑成功后自动进入新密钥绑定） */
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
         openBind()
      } else {
         proxy.$modal.msgSuccess("解绑成功")
         refreshStatus()
      }
   })
}

function copySecret() {
   navigator.clipboard.writeText(bindDialog.secret).then(() => {
      proxy.$modal.msgSuccess("密钥已复制")
   }).catch(() => {
      proxy.$modal.msgError("复制失败，请手动选择复制")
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

.mfa-bind-qrcode {
   text-align: center;

   img {
      width: 200px;
      height: 200px;
   }

   .mfa-bind-tip {
      margin-top: 8px;
      font-size: 12px;
      color: #909399;
   }
}
</style>
