<!-- TIANAI 行为验证码弹窗（kite-captcha-vue 封装）：verify() 拉取渲染数据并弹出滑块，
     滑块完成后 emit matched（载荷 captchaId + captchaTrack，track 已转为 tianai ImageCaptchaTrack 结构）；
     reset() 清弹窗状态，供验证一次性消费后重新验证； -->
<template>
  <div v-if="visible" class="tianai-captcha-mask">
    <div class="tianai-captcha-panel">
      <el-icon class="tianai-captcha-close" @click="reset"><Close /></el-icon>
      <kite-captcha :render-data-api="renderDataApi" :show-close="false" @matching-data="onMatched" />
    </div>
  </div>
</template>

<script setup>
import { KiteCaptcha } from 'kite-captcha-vue'
import 'kite-captcha-vue/dist/index.css'
import { Close } from '@element-plus/icons-vue'
import { tianaiCaptcha } from '@/api/portal'

const emit = defineEmits(['matched'])
const visible = ref(false)
const captchaId = ref('')

// 渲染数据透传：tianai ImageCaptchaVO 与 kite 渲染字段同名（id/type/backgroundImage/templateImage 等）
async function renderDataApi() {
  const res = await tianaiCaptcha()
  captchaId.value = res.data.captchaId
  return JSON.parse(res.data.captchaData)
}

function verify() {
  visible.value = true
}

// kite 轨迹数据 → tianai ImageCaptchaTrack：滑块尺寸与起止时间字段名不同，trackList 点位（x/y/t/type）一致
function onMatched(payload) {
  const d = payload.data
  const track = {
    bgImageWidth: d.bgImageWidth,
    bgImageHeight: d.bgImageHeight,
    templateImageWidth: d.sliderImageWidth,
    templateImageHeight: d.sliderImageHeight,
    startTime: parseTime(d.startSlidingTime),
    stopTime: parseTime(d.endSlidingTime),
    trackList: d.trackList,
    data: d.data
  }
  emit('matched', {
    captchaId: payload.id || captchaId.value,
    captchaTrack: JSON.stringify(track)
  })
  visible.value = false
}

function reset() {
  visible.value = false
}

// kite 时间格式 yyyy-MM-dd HH:mm:ss.SSS → 时间戳
function parseTime(str) {
  return new Date(String(str).replace(' ', 'T')).getTime()
}

defineExpose({ verify, reset })
</script>

<style scoped>
.tianai-captcha-mask {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.35);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 3000;
}
.tianai-captcha-panel {
  position: relative;
  background: #ffffff;
  border-radius: 8px;
  padding: 10px;
}
.tianai-captcha-close {
  position: absolute;
  top: 6px;
  right: 6px;
  cursor: pointer;
  z-index: 1;
  color: #909399;
}
</style>
