// POW 工作量证明求解 Worker：枚举 nonce 使 sha256(salt||nonce) hex 前缀匹配 target，与后端 CapPowVerifier 语义一致
// js-sha256 为 CommonJS 包，导出即 sha256 函数（无 SHA256 命名导出），须 default 导入
import sha256 from 'js-sha256'

// cap 风格 PRNG：sha256(seed) hex 前 len 位
function prngHex(seed, len) {
  return sha256(seed).slice(0, len)
}

self.onmessage = (e) => {
  const {id, powParam} = e.data
  try {
    const [difficulty, saltLen, num] = powParam
    const nonces = []
    for (let i = 0; i < num; i++) {
      const salt = prngHex(id + (i + 1), saltLen)
      const target = prngHex(id + (i + 1) + 'd', difficulty)
      let nonce = 0
      // 从 0 递增枚举，hash hex 前 difficulty 位与 target 相等即为解
      while (sha256(salt + String(nonce)).slice(0, difficulty) !== target) {
        nonce++
      }
      nonces.push(nonce)
    }
    self.postMessage({ok: true, data: nonces.join('-')})
  } catch (err) {
    self.postMessage({ok: false, error: String((err && err.message) || err)})
  }
}
