# STORY-051 — MFA 与 TOTP 二次验证

| 属性       | 值                          |
|----------|----------------------------|
| Story ID | STORY-051                  |
| 所属 Epic  | SSO 登录认证模块                 |
| 所属模块     | iam-session / iam-portal / iam-admin / 两前端 |
| 优先级      | P1                         |
| 状态       | 已完成                        |

## 用户故事

**作为** 系统用户，**我希望** 绑定 TOTP 认证器并在进入强制验证的系统前完成动态码验证，**以便** 提升账号与应用访问安全性；**作为** 管理员，**我希望** 可以直接重置用户 MFA 绑定，**以便** 用户丢失认证器后能重新绑定。

## 模型设计（MFA 通用框架，TOTP 为首个实现）

- **应用级**：`iam_app.mfa_methods`（逗号分隔 MfaType 枚举名，空 = 不强制），管理端应用管理多选配置；`MfaEnforceFilter` 按此强制拦截，**优先级最高**
- **用户级**：`iam_user_security` 通用安全绑定表（user_code + security_type 唯一，本期 TOTP，未来可扩展 IP_RANGE 等）；**绑定即启用**——已绑定用户登录响应 `mfaRequired=true`，登录后先完成验证再进入系统
- **验证状态**：会话 metadata `mfaVerified=1`（随 SessionStore 持久化，重新登录归零）；验证通过后本次会话进入各系统不再重复拦截
- **MfaType 枚举**（iam-session，TOTP/SMS 预留）为共用枚举；`SecurityType`（iam-common，TOTP，预留 IP_RANGE）为绑定类型枚举
- SMS 方式本期不实现（枚举预留，verify 分发命中非 TOTP 类型报「暂未实现」）

## 验收标准

1. portal 五端点：`GET /iam-portal/user/mfa/status`（totpBound/sessionVerified）、`POST /user/mfa/totp/prepare`（secret/otpauthUri/qrCodeBase64，待绑定密钥 Redis `iam:totp:pending:{userCode}` TTL 5min 重复覆盖）、`POST /user/mfa/totp/bind`（验证 pending 动态码 → 落库 → 消费 → 标记会话已验证）、`POST /user/mfa/totp/unbind`（验证已绑定动态码 → 逻辑删除 → 清全部活跃会话标记）、`POST /user/mfa/verify`（防重放 + 标记会话）
2. 管理端重置：`POST /iam-admin/user/mfa/reset`（未绑定报错；已绑定逻辑删除绑定 + 清全部活跃会话验证标记，重置后用户需重新绑定）
3. TOTP 算法符合 RFC 6238（HMAC-SHA1 / 30s 步长 / 6 位数字 / ±1 窗口），单测覆盖 RFC 官方向量
4. 防重放：`iam:totp:used:{userCode}:{step}` setIfAbsent 原子写入（TTL 90s），同一时间步动态码仅可消费一次
5. `MfaEnforceFilter`（@Order LOWEST_PRECEDENCE-4）：独立部署应用 `mfa_methods` 含 TOTP 且会话未标记验证 → 403「请先完成 MFA 安全验证」；放行链 = 总开关关闭 / 合并部署(GLOBAL) / 白名单(本地∪DB) / 无身份 / 应用未强制 / 会话已验证；判定与会话读取异常 fail-open
6. 登录响应 `mfaRequired`：用户级已绑定 TOTP 时为 true，门户登录后引导先验证再回跳
7. 门户前端：登录成功 redirect 命中强制 MFA 应用（域名匹配）且未验证 → 改跳 `/security/verify`；门户首页应用入口拦截；验证页未绑定强制引导绑定（绑定即验证），成功按 redirect 回跳
8. 管理端前端：用户管理「重置 MFA」按钮（popconfirm）；应用管理「MFA 验证」多选（TOTP 可选 / SMS disabled 暂未实现）

## 技术实现要点

- **TOTP 算法**：`iam-portal/helper/TotpHelper`（纯静态，SecureRandom 20B → 自实现 Base32 无填充；`verifyStep` 返回命中步长供防重放精确记录）
- **二维码**：后端 ZXing（`com.google.zxing:javase`，版本 sh-bom 统管）生成 200px PNG data URI，`MfaPrepareResp.qrCodeBase64`，前端 img 直接可用（前端零新增依赖）
- **会话标记**：`SessionStore` metadata JSON 持久化（旧会话兼容）+ `updateMetadata` 单字段 HSET；常量收敛 `SessionConstants`（METADATA_MFA_VERIFIED/MFA_METHOD_TOTP 语义入枚举）
- **快照携带**：`AuthApp.mfaMethods`（selectApp SQL 加列自动映射，本地/远程 facade 零改动）；`AppOptionResp.mfaMethods` 供门户入口判断
- **重置语义**：逻辑删除绑定（admin 侧 XML 镜像 `DATE_FORMAT(NOW(6),'%Y%m%d%H%i%s%m')` 惯例）+ 跨模块复用 portal `MfaService.clearVerifiedFlag`
- **配置项**：`iam.session.mfa-enforce-enabled`（默认 true）、`iam.portal.totp.issuer`（默认 SH-IAM）
- **DDL**：`iam-portal/src/main/resources/db-script/db-mfa-001.ddl.sql`（`iam_user_security` 建表 + `iam_app` 加列）
- **限制**：合并部署（ownerKey=__GLOBAL__）形态过滤器不拦截；子系统 UI 不做 MFA 拦截交互（403 由错误页兜底）；secret 明文存储（后续可加密）

## 依赖故事

- STORY-015（用户名密码登录，登录响应扩展）
- STORY-048（权限信息缓存与权限判断，AppAuthResource 快照机制）

## 涉及文件

| 文件                          | 路径                                                                                  |
|-----------------------------|-------------------------------------------------------------------------------------|
| DDL 脚本                      | iam-portal/src/main/resources/db-script/db-mfa-001.ddl.sql                          |
| 实体/枚举                       | iam-common/src/main/java/com/wkclz/iam/common/entity/IamUserSecurity.java、enums/SecurityType.java、entity/IamApp.java |
| 会话常量/枚举/过滤器                  | iam-session/.../bean/SessionConstants.java、enums/MfaType.java、filter/MfaEnforceFilter.java |
| 会话元数据持久化                    | iam-session/.../service/SessionStore.java（metadata 持久化 + updateMetadata）             |
| MFA 判定                      | iam-session/.../service/AuthPermissionService.java（requireMfa）                       |
| TOTP 算法                     | iam-portal/src/main/java/com/wkclz/iam/portal/helper/TotpHelper.java                 |
| MFA 服务与 REST                | iam-portal/.../service/MfaService.java、rest/MfaRest.java、mapper/PortalUserSecurityMapper.java(+XML) |
| 登录响应扩展                      | iam-session/.../bean/resp/LoginResp.java、iam-portal/.../service/PasswordLoginService.java |
| 管理端重置                       | iam-admin/.../service/IamUserSecurityService.java、rest/UserRest.java、mapper/IamUserSecurityMapper.java(+XML) |
| 应用级配置透传                     | iam-admin/.../rest/AppRest.java、bean/req/AppCreateReq.java、AppUpdateReq.java、bean/resp/AppResp.java、bean/AdminConstants.java |
| 门户前端                        | iam-portal-ui/src/api/mfa.js、views/user/profile/security.vue、views/security/verify.vue、views/security/components/totp-bind-dialog.vue、views/login.vue、views/dashboard/index.vue、router/index.js |
| 管理端前端                       | iam-admin-ui/src/api/user/user.js、views/user/user/index.vue、views/system/app/components/edit.vue |
| 测试                          | iam-portal/src/test/.../MfaServiceTest.java（16）、TotpHelperTest.java（17）、iam-session/.../MfaEnforceFilterTest.java（11）、SessionStoreTest.java（7）、iam-admin/.../IamUserSecurityServiceTest.java（2） |
