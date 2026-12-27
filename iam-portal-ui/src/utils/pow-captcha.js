// POW 无感求解：拉取验证码参数 → Worker 求解 nonce → 组装 track 提交载荷，全程无用户交互验证 UI
import {tianaiCaptcha} from '@/api/portal'

let worker = null

// Worker 惰性单例
function getWorker() {
  if (!worker) {
    worker = new Worker(new URL('./pow.worker.js', import.meta.url), {type: 'module'})
  }
  return worker
}

// 单次求解：worker 串行复用，回调成对挂载防串扰
function solveInWorker(id, powParam) {
  return new Promise((resolve, reject) => {
    const w = getWorker()
    w.onmessage = (e) => {
      w.onmessage = null
      w.onerror = null
      if (e.data?.ok) {
        resolve(e.data.data)
      } else {
        reject(new Error(e.data?.error || 'POW 求解失败'))
      }
    }
    w.onerror = (err) => {
      w.onmessage = null
      w.onerror = null
      reject(new Error(err?.message || 'POW Worker 加载失败'))
    }
    w.postMessage({id, powParam})
  })
}

// 返回 { captchaType: 'pow', captchaId, captchaTrack }，供登录/改密载荷展开；失败 reject 由调用方提示重试
export async function solvePowCaptcha() {
  const res = await tianaiCaptcha()
  const {captchaId, captchaData} = res.data
  const vo = JSON.parse(captchaData)
  // POW 参数：生成 VO 的 data.POW = [difficulty, saltLen, num]
  const powParam = vo?.data?.POW
  if (!captchaId || !Array.isArray(powParam)) {
    throw new Error('验证码参数缺失')
  }
  const data = await solveInWorker(captchaId, powParam)
  // track 需携带后端 valid() 强制要求的占位字段（bgImageWidth>=1、trackList 非空），nonce 串放 data
  const track = {
    bgImageWidth: 1,
    trackList: [{x: 0, y: 0, t: 0, type: 'MOVE'}],
    data
  }
  return {captchaType: 'pow', captchaId, captchaTrack: JSON.stringify(track)}
}
