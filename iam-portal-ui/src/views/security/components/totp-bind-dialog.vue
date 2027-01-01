<template>
  <!-- TOTP 绑定弹窗（个人中心与安全验证页共用）：prepare → 后端二维码 + 密钥 + 动态码 → bind（绑定即完成会话验证） -->
  <el-dialog v-model="visible" title="绑定 TOTP" width="420px" append-to-body>
    <div class="mfa-bind-qrcode">
      <img v-if="bindData.qrCodeBase64" :src="bindData.qrCodeBase64" alt="TOTP 二维码"/>
      <div class="mfa-bind-tip">使用认证器 App（如 Google Authenticator）扫码，或手动输入密钥</div>
    </div>
    <el-form label-width="80px">
      <el-form-item label="密钥">
        <el-input v-model="bindData.secret" readonly>
          <template #append>
            <el-button @click="copySecret">复制</el-button>
          </template>
        </el-input>
      </el-form-item>
      <el-form-item label="动态码">
        <el-input v-model="bindData.code" placeholder="请输入认证器 6 位动态码" maxlength="6" @keyup.enter="submitBind"/>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button type="primary" @click="submitBind">确认绑定</el-button>
      <el-button @click="visible = false">取 消</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import {totpPrepare, totpBind} from "@/api/mfa"

const emit = defineEmits(["bound"])
const { proxy } = getCurrentInstance()

const visible = ref(false)
const bindData = reactive({
  secret: "",
  otpauthUri: "",
  qrCodeBase64: "",
  code: ""
})

/** 打开绑定弹窗：获取待绑定密钥（二维码由后端生成 base64 返回） */
function open() {
  totpPrepare().then(res => {
    bindData.secret = res.data.secret
    bindData.otpauthUri = res.data.otpauthUri
    bindData.qrCodeBase64 = res.data.qrCodeBase64
    bindData.code = ""
    visible.value = true
  })
}

/** 确认绑定（绑定即完成当前会话验证） */
function submitBind() {
  if (!bindData.code || bindData.code.length !== 6) {
    proxy.$modal.msgError("请输入 6 位动态码")
    return
  }
  totpBind({code: bindData.code}).then(() => {
    visible.value = false
    proxy.$modal.msgSuccess("绑定成功")
    emit("bound")
  })
}

function copySecret() {
  navigator.clipboard.writeText(bindData.secret).then(() => {
    proxy.$modal.msgSuccess("密钥已复制")
  }).catch(() => {
    proxy.$modal.msgError("复制失败，请手动选择复制")
  })
}

defineExpose({open})
</script>

<!-- el-dialog 样式使用非 scoped 块 + 专属 class（DOM 传送 body 后 scoped 选择器无法匹配） -->
<style lang="scss">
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
