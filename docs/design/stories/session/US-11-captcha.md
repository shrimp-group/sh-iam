# US-11：图形验证码生成与校验

> **模块**：iam-portal（单点登录层）
> **依赖**：无（独立功能，仅依赖 Redis）
> **来源设计**：[session-design.md](../../session-design.md) — SSO-08, SSO-09

## 用户故事

**作为** 用户
**我想要** 系统提供图形验证码（返回 captchaId + base64 图片），校验时一次性消费（Redis 存储 5 分钟 TTL）
**以便** 防止自动化暴力破解登录

## 包含功能点

| ID     | 功能    | 说明                                             |
|--------|-------|------------------------------------------------|
| SSO-08 | 验证码生成 | 图形验证码生成（CAPTCHA），返回 captchaId + base64 图片      |
| SSO-09 | 验证码校验 | Redis 存储，TTL 5min，verify 一次性消费（get-and-delete） |

## 明确不包含

- 不做验证码触发判断逻辑（属于 US-12 的登录端点）
- 不做短信/邮件验证码
- 不做第三方验证码服务集成

> **2026-12 更新**：已接入 TIANAI-CAPTCHA 行为验证码（本地嵌入的开源组件，非第三方验证码云服务），现行为
> **POW 工作量证明**方案（滑块方案因资源装载与体验问题转向，matching 校验通道保留），前端固定 POW 无感求解，
> 后端双方案校验兼容存量调用方，详见下文「TIANAI POW 接入（2026-12）」。

## 输入

- 无业务依赖（独立功能，仅依赖 Redis）

## 输出

- `CaptchaService` — 生成/校验
- `CaptchaRest` — `GET /iam-portal/public/captcha`（生成端点和校验端点）
- Redis Key：`iam:captcha:{captchaId}`

## 核心流程

```mermaid
sequenceDiagram
    autonumber
    participant Client as 前端
    participant Rest as CaptchaRest<br/>/iam-portal/public/captcha
    participant Service as CaptchaService
    participant Redis as Redis
    Note over Client, Redis: === 生成验证码 ===
    Client ->> Rest: GET /iam-portal/public/captcha
    Rest ->> Service: generate()
    Service ->> Service: 生成 captchaId (UUID)
    Service ->> Service: 生成随机码 + 绘制图形
    Service ->> Redis: SET iam:captcha:{captchaId} = code<br/>EXPIRE 300 (5min)
    Service -->> Rest: CaptchaResult(captchaId, base64Image)
    Rest -->> Client: { captchaId, base64Image }
    Note over Client, Redis: === 校验验证码（在登录时触发） ===
    Client ->> Rest: POST /iam-portal/login<br/>(含 captchaId + captchaCode)
    Rest ->> Service: verify(captchaId, captchaCode)
    Service ->> Redis: Lua: GET iam:captcha:{captchaId} → DEL<br/>（原子 get-and-delete）
    alt captchaId 不存在或已消费
        Redis -->> Service: null
        Service -->> Rest: false (验证码不存在或已过期)
    else code 不匹配
        Redis -->> Service: storedCode ≠ captchaCode
        Service -->> Rest: false (验证码错误)
    else 校验成功
        Redis -->> Service: storedCode == captchaCode
        Service -->> Rest: true
    end
```

## 核心接口（概念）

```java
interface CaptchaService {
    // 生成验证码，返回 captchaId + base64 图片
    CaptchaResult generate();

    // 校验验证码，一次性消费
    boolean verify(String captchaId, String captchaCode);
}

class CaptchaResult {
    String captchaId;
    String base64Image;
}
```

## 验收标准

- [ ] `GET /iam-portal/public/captcha` 返回 `{ captchaId, base64Image }`
- [ ] 验证码存入 Redis，Key 为 `iam:captcha:{captchaId}`，TTL 5min
- [ ] 校验使用 `GET` + `DEL`（Lua 脚本保证原子性 get-and-delete）
- [ ] 校验成功后 Key 被删除，不可重复使用
- [ ] 验证码图片支持配置：宽高、字符数、干扰线数量
- [ ] 验证码不区分大小写（或配置是否区分）
- [ ] captchaId 不存在时校验返回 false，不抛异常

## TIANAI POW 接入（2026-12）

> 在原图片验证码（image）之外接入 TIANAI-CAPTCHA **POW 工作量证明**方案（滑块方案因背景图资源装载
> 与交互体验问题转向 POW，后端 matching 校验通道保留）；前端固定 POW 无感求解，后端按请求 `captchaType`
> 分支多方案校验，image 方案原有行为完全不变。

### 依赖

- `cloud.tianai.captcha:tianai-captcha-springboot-starter`（iam-portal 引入）
- 版本 `1.5.6`，由根 pom `dependencyManagement` 统一管理（属性 `tianai-captcha.version`）
- 前端 `js-sha256` `0.11.1`（纯 sha256 库，无其他依赖；原滑块组件 `kite-captcha-vue` 与其传递依赖 `vue-i18n` 已移除）

### POW 机制（hashcash）

- 生成：`imageCaptchaApplication.generateCaptcha(CaptchaTypeConstant.POW)`，无图片素材；
  `ImageCaptchaVO` 序列化后为 `{"id":"pow_{uuid}","type":"POW","data":{"POW":[difficulty,saltLen,num]}}`
  （默认 `[4,16,4]`，后端透传不拆散字段）
- 前端求解（Web Worker，`src/utils/pow.worker.js`）：对每个 i∈[0,num)，
    - `salt = prngHex(id+(i+1), saltLen)`（sha256 (seed) hex 前 saltLen 位）
    - `target = prngHex(id+(i+1)+"d", difficulty)`（hex 前 difficulty 位）
    - 从 0 递增枚举 nonce，使 `sha256(salt || ascii(nonce))` hex 前 difficulty 位与 target 相等
    - num 个 nonce 以 `-` 连接为 `n1-n2-n3-n4`
- 后端校验：`matching(captchaId, track)`，类型取自生成时缓存自动分流（POW/滑块），
  `CapPowVerifier.verify` 逐 nonce 验证（`Long.parseLong` 十进制），一次性消费；难度 4 时单 nonce
  枚举期望约 6.5 万次 sha256，Worker 中总耗数百毫秒

### track 格式（提交载荷 captchaTrack）

- 结构为 tianai `ImageCaptchaTrack` JSON；POW 结果放 `data` 字段（`"n1-n2-n3-n4"` 字符串）
- **1.5.6 遗留强制检查**：`valid()` 入口校验 `bgImageWidth >= 1` 且 `trackList` 非空（滑块语义残留），
  POW 提交须占位 `bgImageWidth: 1` 与 `trackList: [{x:0, y:0, t:0, type:"MOVE"}]`（Track.type 为 String）
- track 中不需要 id 字段：校验用 captchaId 取自 `matching` 第一参数（生成时缓存）

### 接口（iam-portal 公开接口）

| 方法 | 路径                                | 说明                                                                                                                                       |
|------|-------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------|
| GET  | `/iam-portal/public/captcha/chart`  | 原图形验证码端点，保留不变（兼容存量调用方）                                                                                               |
| GET  | `/iam-portal/public/captcha/tianai` | 拉取 POW 参数 → `TianaiCaptchaResp`（`captchaId` + `captchaData`，`captchaData` 为 TIANAI `ImageCaptchaVO` JSON 透传，含 `data.POW` 参数） |

### 多方案校验口径

- 前端固定 POW，提交固定携带 `captchaType=pow` + `captchaId` + `captchaTrack`
- 后端按请求 `captchaType` 分支校验（`LoginReq` / `ExpiredPasswordChangeReq` 可选字段 `captchaType`、`captchaTrack`）：
    - `captchaType=pow`（历史值 `tianai` 同通道）：`CaptchaService.verifyTianai(captchaId, captchaTrack)`，
      委托 TIANAI `matching` 二次校验，一次性消费；校验失败返回 `INVALID_CAPTCHA`
    - 缺省 / `image`：原 Redis 一次性消费逻辑不变（Key `iam:captcha:{captchaId}`，get-and-delete），兼容未更新的存量调用方
- NEED_CAPTCHA 触发条件按方案区分：`pow`/`tianai` 要求 `captchaId` + `captchaTrack` 非空；缺省 / `image` 要求
  `captchaId` + `captchaCode` 非空
- 双方案兼容：存量滑块调用方继续走旧 `captchaType=tianai` + 滑块 track 提交，后端 matching 校验通道保留
  （校验按 captchaId 缓存的类型自动分流）；但生成端点已固定 POW，滑块 captchaId 仅在旧版本前端与旧后端
  共存窗口内可获取，新前端统一走 `pow`

### 前端（iam-portal-ui）

- 新增 `src/utils/pow.worker.js`（Web Worker，js-sha256 求解 nonce）+ `src/utils/pow-captcha.js`
  （`solvePowCaptcha()`：拉参数 → Worker 求解 → 组装 track 返回提交载荷；Worker 惰性单例）
- `login.vue` 登录/改密提交前自动调用 `solvePowCaptcha()`（置于 loading 状态内，全程无用户交互验证 UI）；
  求解失败提示"安全验证失败，请重试"并中止提交
- 原 `tianai-captcha.vue` 滑块弹窗组件与 `kite-captcha-vue` / `vue-i18n` 依赖、`main.js` 的 i18n 装配已移除

### 联调注意点

- **captchaId 有效期仅 20 秒**（TIANAI default expire 20000ms，POW 类型无独立配置）：拉参数 → 求解 → 提交须在窗口内
  完成；超时返回 `EXPIRED`（校验失败 → `INVALID_CAPTCHA`）
- `captchaTrack` 按 tianai `ImageCaptchaTrack` 反序列化，POW 必须携带占位字段 `bgImageWidth`/`trackList`
  （见上文 track 格式），否则 `valid()` 直接拒绝
- nonce 必须为十进制数字字符串（后端 `Long.parseLong`），`-` 连接且个数等于 `num`
- 求解结果一次性消费：同一 captchaId 二次提交返回 `INVALID_CAPTCHA`；前端每次提交前重新求解
- 未更新的存量调用方可继续走旧图片验证码（`/public/captcha/chart` + `captchaId` + `captchaCode` 提交），后端校验行为不变
- POW 无需任何图片资源与 `captcha.init-default-resource` 配置（该配置与 `TianaiCaptchaConfig` 资源仓库覆盖
  Bean 已移除）；如需恢复滑块方案须重新装载模板与背景图资源
