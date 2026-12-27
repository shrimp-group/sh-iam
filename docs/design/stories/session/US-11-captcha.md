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

> **2026-12 更新**：已接入 TIANAI-CAPTCHA 行为验证码（本地嵌入的开源组件，非第三方验证码云服务），前端固定 TIANAI
> 方案、后端双方案校验兼容存量调用方，详见下文「TIANAI-CAPTCHA 接入（2026-12）」。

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

## TIANAI-CAPTCHA 接入（2026-12）

> 在原图片验证码（image）之外新增 TIANAI-CAPTCHA 行为验证码（滑块）方案；前端固定 TIANAI，后端按请求 `captchaType`
> 分支双方案校验，image 方案原有行为完全不变。

### 依赖

- `cloud.tianai.captcha:tianai-captcha-springboot-starter`（iam-portal 引入）
- 版本 `1.5.6`，由根 pom `dependencyManagement` 统一管理（属性 `tianai-captcha.version`）

### 接口（iam-portal 公开接口）

| 方法 | 路径                                | 说明                                                                                                                                  |
|------|-------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------|
| GET  | `/iam-portal/public/captcha/chart`  | 原图形验证码端点，保留不变（兼容存量调用方）                                                                                          |
| GET  | `/iam-portal/public/captcha/tianai` | 拉取滑块渲染数据 → `TianaiCaptchaResp`（`captchaId` + `captchaData`，`captchaData` 为 TIANAI `ImageCaptchaVO` JSON 透传，不拆散字段） |

### 双方案校验口径

- 前端固定 TIANAI，提交固定携带 `captchaType=tianai` + `captchaId` + `captchaTrack`
- 后端按请求 `captchaType` 分支校验（`LoginReq` / `ExpiredPasswordChangeReq` 可选字段 `captchaType`、`captchaTrack`）：
    - `captchaType=tianai`：`CaptchaService.verifyTianai(captchaId, captchaTrack)`，委托 TIANAI `matching`
      二次校验，一次性消费；登录校验失败返回 `INVALID_CAPTCHA`
    - 缺省 / `image`：原 Redis 一次性消费逻辑不变（Key `iam:captcha:{captchaId}`，get-and-delete），兼容未更新的存量调用方
- NEED_CAPTCHA 触发条件按方案区分：`tianai` 要求 `captchaId` + `captchaTrack` 非空；缺省 / `image` 要求 `captchaId` +
  `captchaCode` 非空

### 前端（iam-portal-ui）

- 引入 `kite-captcha-vue` `0.2.2`（基于 tianai-captcha 的 Vue3 组件，npm 无官方 tianai-captcha 包）+ `vue-i18n` `11.7.1`
  （kite dist 无条件 import 但未声明该依赖，需显式补充）
- `main.js` 中 `app.use(i18n)` 装配 kite 内置 i18n 实例（须在同步代码内完成，路由初始导航微任务晚于此行）
- 新增 `src/components/tianai-captcha.vue` 封装滑块弹窗
- `login.vue` 固定渲染 TIANAI 滑块：登录模式在登录失败（`loginStatus ≠ 0`）后展示验证入口，改密模式入口恒显；提交固定携带
  `captchaType` / `captchaId` / `captchaTrack`
- track 字段做了 kite → tianai `ImageCaptchaTrack` 的映射：`sliderImageWidth/Height` → `templateImageWidth/Height`，
  `startSlidingTime/endSlidingTime` → `startTime/stopTime`（Long 时间戳）；`trackList` 点位（x/y/t/type）结构一致

### 联调注意点

- `captchaTrack` 按 tianai `ImageCaptchaTrack` 反序列化，`startTime` / `stopTime` 为 Long 时间戳（毫秒）
- 未更新的存量调用方可继续走旧图片验证码（`/public/captcha/chart` + `captchaId` + `captchaCode` 提交），后端校验行为不变
