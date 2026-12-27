package com.wkclz.iam.portal.service;

import com.wkclz.core.exception.UserException;
import com.wkclz.core.identity.IdentityContext;
import com.wkclz.core.identity.UserIdentity;
import com.wkclz.iam.common.dto.IamUserAuthDto;
import com.wkclz.iam.common.entity.IamLoginRecord;
import com.wkclz.iam.common.entity.IamUserAuth;
import com.wkclz.iam.common.entity.IamUserAuthPassword;
import com.wkclz.iam.common.entity.IamUserPasswordHis;
import com.wkclz.iam.session.bean.SessionCreateResult;
import com.wkclz.iam.session.bean.resp.LoginResp;
import com.wkclz.iam.session.enums.AuthType;
import com.wkclz.iam.session.enums.DestroyReason;
import com.wkclz.iam.session.enums.LoginStatus;
import com.wkclz.iam.session.service.SessionManager;
import com.wkclz.iam.portal.bean.req.ChangePasswordReq;
import com.wkclz.iam.portal.bean.req.ExpiredPasswordChangeReq;
import com.wkclz.iam.portal.bean.req.LoginReq;
import com.wkclz.iam.portal.config.IamPortalConfig;
import com.wkclz.iam.portal.event.LoginEvent;
import com.wkclz.iam.portal.event.LogoutEvent;
import com.wkclz.iam.portal.event.PasswordChangedEvent;
import com.wkclz.iam.portal.mapper.SsoLoginMapper;
import com.wkclz.iam.portal.mapper.SsoLoginRecordMapper;
import com.wkclz.iam.portal.spi.CredentialChecker;
import com.wkclz.iam.portal.spi.PasswordEncoder;
import com.wkclz.tool.tools.Md5Tool;
import com.wkclz.tool.tools.RsaTool;
import com.wkclz.tool.utils.CheckPwdUtil;
import com.wkclz.web.helper.IpHelper;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import java.util.List;

@Service
public class PasswordLoginService {

    private static final Logger log = LoggerFactory.getLogger(PasswordLoginService.class);

    @Autowired
    private SessionManager sessionManager;
    @Autowired
    private IamPortalConfig iamPortalConfig;
    @Autowired
    private SsoLoginMapper ssoLoginMapper;
    @Autowired
    private SsoLoginRecordMapper ssoLoginRecordMapper;
    @Autowired
    private CredentialChecker credentialChecker;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private CaptchaService captchaService;
    @Autowired
    private ApplicationEventPublisher eventPublisher;

    /**
     * 密码登录。
     *
     * <p>阶段：密码解密 → 验证码判断 → 凭证校验 → 会话创建 → 返回 LoginResp。</p>
     */
    public LoginResp login(HttpServletRequest request, LoginReq loginReq) {
        String username = loginReq.getUsername();
        String captchaCode = loginReq.getCaptchaCode();
        String captchaId = loginReq.getCaptchaId();
        String captchaType = loginReq.getCaptchaType();
        String captchaTrack = loginReq.getCaptchaTrack();
        String clientIp = IpHelper.getOriginIp(request);
        String userAgent = request.getHeader("User-Agent");

        // 阶段1：密码解密
        String password = loginReq.getPassword();
        String privateKey = iamPortalConfig.getPrivateKey();
        if (StringUtils.isNotBlank(privateKey) && password.length() > 32) {
            password = RsaTool.decryptByPrivateKey(password, privateKey);
            log.debug("RSA 私钥解密密码完成");
        }

        // 阶段2：验证码判断
        IamLoginRecord param = new IamLoginRecord();
        param.setAuthIdentifier(username);
        param.setAuthType(AuthType.PASSWORD.name());
        IamLoginRecord lastLoginIn1Hour = ssoLoginRecordMapper.getLastLoginIn1Hour(param);
        if (lastLoginIn1Hour != null && lastLoginIn1Hour.getLoginStatus() != 0
            && !captchaParamsReady(captchaType, captchaId, captchaCode, captchaTrack)) {
            log.info("用户 {} 1h 内有失败记录，需要验证码", username);
            return failResp(LoginStatus.NEED_CAPTCHA, LoginStatus.NEED_CAPTCHA, username, clientIp, userAgent);
        }

        // 验证码校验
        if (StringUtils.isNotBlank(captchaId)) {
            if (!verifyCaptcha(captchaType, captchaId, captchaCode, captchaTrack)) {
                log.info("Captcha verify failed for user: {}", username);
                return failResp(LoginStatus.INVALID_CAPTCHA, LoginStatus.INVALID_CAPTCHA, username, clientIp, userAgent);
            }
        }

        // 阶段3：凭证校验（委托 CredentialChecker：存在 → 禁用 → 锁定 → 认证禁用 → 密码匹配 → 密码过期）
        CredentialCheckResult result = credentialChecker.check(username, password);

        if (!result.isSuccess()) {
            // 内部真实失败原因：LoginEvent/登录审计记录如实，便于排查
            LoginStatus auditStatus = switch (result.getFailReason()) {
                case USER_NOT_FOUND -> LoginStatus.USER_NOT_FOUND;
                case AUTH_DISABLED -> LoginStatus.EXPIRED_ACCOUNT;
                case LOCKED -> LoginStatus.ACCOUNT_LOCKED;
                case DISABLED -> LoginStatus.ACCOUNT_DISABLED;
                case PASSWORD_ERROR -> LoginStatus.INVALID_CREDENTIALS;
                case PASSWORD_EXPIRED -> LoginStatus.EXPIRED_PASSWORD;
            };
            // 防用户名枚举：用户不存在与密码错误对外统一提示，审计记录仍如实
            LoginStatus respStatus = auditStatus == LoginStatus.USER_NOT_FOUND ? LoginStatus.INVALID_CREDENTIALS : auditStatus;
            return failResp(auditStatus, respStatus, username, clientIp, userAgent);
        }

        // 阶段4：登录成功 — 委托 SessionManager 创建会话
        UserIdentity userIdentity = result.getUserIdentity();
        log.info("用户 {} 认证成功，调用 SessionManager 创建会话", username);

        SessionCreateResult sessionResult = sessionManager.createSession(userIdentity, AuthType.PASSWORD);

        // 更新最后登录 IP
        IamUserAuth userAuth = new IamUserAuth();
        userAuth.setUserCode(userIdentity.getUserCode());
        userAuth.setAuthIdentifier(username);
        userAuth.setLastLoginIp(clientIp);
        ssoLoginMapper.updateUserLoginInfo(userAuth);

        // 发布登录成功事件
        eventPublisher.publishEvent(LoginEvent.success(username, userIdentity.getUserCode(), clientIp, userAgent, sessionResult.getToken()));

        // 构建成功响应
        LoginResp resp = new LoginResp();
        resp.setLoginStatus(LoginStatus.SUCCESS.getCode());
        resp.setLoginMessage(LoginStatus.SUCCESS.getMessage());
        resp.setToken(sessionResult.getToken());
        resp.setUserCode(userIdentity.getUserCode());
        resp.setUsername(userIdentity.getUsername());
        resp.setNickname(userIdentity.getNickname());
        resp.setAvatar(userIdentity.getAvatar());
        resp.setGender(userIdentity.getGender());
        return resp;
    }

    /**
     * 登出。
     *
     * <p>从 IdentityContext 取当前 token → SessionManager.destroySession → 发布 LogoutEvent → 清理上下文。</p>
     */
    public void logout() {
        String token = IdentityContext.getToken();
        if (StringUtils.isBlank(token)) {
            log.debug("未登录状态调用登出，跳过");
            return;
        }
        String username = IdentityContext.getUsername();
        log.info("用户 {} 登出", username);

        // 委托 SessionManager 销毁会话
        String sessionId = Md5Tool.md5(token);
        sessionManager.destroySession(sessionId, DestroyReason.LOGOUT);

        // 发布登出事件
        eventPublisher.publishEvent(new LogoutEvent(username, token));

        // 清理身份上下文
        IdentityContext.clear();
    }

    @Transactional(rollbackFor = Exception.class)
    public void changePassword(ChangePasswordReq request) {
        Assert.notNull(request.getOldPassword(), "旧密码不能为空");
        Assert.notNull(request.getNewPassword(), "新密码不能为空");

        // 从 IdentityContext 获取当前用户
        UserIdentity userIdentity = IdentityContext.get();
        Assert.notNull(userIdentity, "当前用户未登录");
        String userCode = userIdentity.getUserCode();
        log.info("用户 {} 开始修改密码", userCode);

        String oldPassword = request.getOldPassword();
        String newPassword = request.getNewPassword();
        String privateKey = iamPortalConfig.getPrivateKey();
        if (StringUtils.isNotBlank(privateKey)) {
            if (oldPassword.length() > 32) {
                oldPassword = RsaTool.decryptByPrivateKey(oldPassword, privateKey);
            }
            if (newPassword.length() > 32) {
                newPassword = RsaTool.decryptByPrivateKey(newPassword, privateKey);
            }
        }

        // 旧密码校验
        IamUserAuthPassword currentPwd = ssoLoginMapper.getPasswordByUserCode(userCode);
        if (currentPwd == null) {
            throw UserException.of("用户密码记录不存在");
        }
        if (!passwordEncoder.matches(oldPassword, currentPwd.getSalt(), currentPwd.getPassword())) {
            throw UserException.of("旧密码错误");
        }

        doUpdatePassword(userCode, newPassword, currentPwd);
    }

    /**
     * 密码过期自助修改 — 免登录态公开接口，靠用户名 + 旧密码 + 验证码建立身份信任。
     *
     * <p>流程：RSA 解密 → 验证码校验（一次性消费）→ 定位用户 → 旧密码校验 → 新旧密码相同检查 →
     * doUpdatePassword（强度校验 → 历史密码检查 → 改密 → 会话失效 → 事件）。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public void changeExpiredPassword(ExpiredPasswordChangeReq req) {
        log.info("密码过期自助修改，username={}", req.getUsername());

        // RSA 解密
        String oldPassword = req.getOldPassword();
        String newPassword = req.getNewPassword();
        String privateKey = iamPortalConfig.getPrivateKey();
        if (StringUtils.isNotBlank(privateKey)) {
            if (oldPassword.length() > 32) {
                oldPassword = RsaTool.decryptByPrivateKey(oldPassword, privateKey);
            }
            if (newPassword.length() > 32) {
                newPassword = RsaTool.decryptByPrivateKey(newPassword, privateKey);
            }
        }

        // 验证码校验（按 captchaType 分支，一次性消费）
        if (!verifyCaptcha(req.getCaptchaType(), req.getCaptchaId(), req.getCaptchaCode(), req.getCaptchaTrack())) {
            throw UserException.of("验证码错误或已失效");
        }

        // 定位用户（防用户名枚举，与登录口径一致）
        IamUserAuthDto dto = ssoLoginMapper.getUserAuth4PasswordByUsername(req.getUsername());
        if (dto == null) {
            throw UserException.of("用户名或旧密码错误");
        }

        // 旧密码校验
        if (!passwordEncoder.matches(oldPassword, dto.getSalt(), dto.getPassword())) {
            throw UserException.of("用户名或旧密码错误");
        }

        // 新密码不能与旧密码相同
        if (oldPassword.equals(newPassword)) {
            throw UserException.of("新密码不能与旧密码相同");
        }

        // 乐观锁需要 version，DTO 不含，按 userCode 精确查询
        IamUserAuthPassword currentPwd = ssoLoginMapper.getPasswordByUserCode(dto.getUserCode());
        if (currentPwd == null) {
            throw UserException.of("用户密码记录不存在");
        }

        doUpdatePassword(dto.getUserCode(), newPassword, currentPwd);
    }

    // ========== 内部方法 ==========

    /**
     * 验证码参数齐备判断：pow/tianai 方案要求 captchaId + captchaTrack，其他方案要求 captchaId + captchaCode。
     */
    private boolean captchaParamsReady(String captchaType, String captchaId, String captchaCode, String captchaTrack) {
        if (StringUtils.isBlank(captchaId)) {
            return false;
        }
        return isTianaiCaptcha(captchaType)
            ? StringUtils.isNotBlank(captchaTrack)
            : StringUtils.isNotBlank(captchaCode);
    }

    /**
     * 双方案验证码校验：pow/tianai 委托 TIANAI 二次校验，其他/缺省走图片验证码。
     */
    private boolean verifyCaptcha(String captchaType, String captchaId, String captchaCode, String captchaTrack) {
        if (isTianaiCaptcha(captchaType)) {
            return captchaService.verifyTianai(captchaId, captchaTrack);
        }
        return captchaService.verify(captchaId, captchaCode);
    }

    /**
     * pow 为当前方案值，tianai 为历史兼容值，两者均走 TIANAI matching 通道。
     */
    private static boolean isTianaiCaptcha(String captchaType) {
        return "pow".equals(captchaType) || "tianai".equals(captchaType);
    }

    /**
     * 改密公共收尾：新密码强度校验 → 历史密码检查 → 编码并更新密码（乐观锁）→ 记录变更历史 → 全会话失效 → 发布 PasswordChangedEvent。
     */
    private void doUpdatePassword(String userCode, String newPassword, IamUserAuthPassword currentPwd) {
        // 新密码强度：CheckPwdUtil 评分，60 以上通过
        if (CheckPwdUtil.checkPwdTopLevel(newPassword) < 60) {
            throw UserException.of(CheckPwdUtil.PWD_IS_WEAK_WARN);
        }

        // 历史密码检查（可配置，默认 5）
        int historySize = iamPortalConfig.getPasswordHistorySize() != null ? iamPortalConfig.getPasswordHistorySize() : 5;
        List<IamUserPasswordHis> historyList = ssoLoginMapper.getPasswordHisByUserCode(userCode, historySize);
        for (IamUserPasswordHis his : historyList) {
            if (passwordEncoder.matches(newPassword, his.getSalt(), his.getPassword())) {
                throw UserException.of("新密码不能与最近" + historySize + "次使用过的密码相同");
            }
        }

        // 编码新密码
        String encryptedPassword = passwordEncoder.encode(newPassword, null);
        String newSalt = "";

        IamUserAuthPassword updatePwd = new IamUserAuthPassword();
        updatePwd.setUserCode(userCode);
        updatePwd.setPassword(encryptedPassword);
        updatePwd.setSalt(newSalt);
        updatePwd.setVersion(currentPwd.getVersion());
        ssoLoginMapper.updatePasswordByUserCode(updatePwd);

        // 记录密码变更历史
        IamUserPasswordHis his = new IamUserPasswordHis();
        his.setUserCode(userCode);
        his.setPassword(encryptedPassword);
        his.setSalt(newSalt);
        his.setCreateBy(userCode);
        his.setUpdateBy(userCode);
        ssoLoginMapper.insertPasswordHis(his);

        // 全会话失效
        sessionManager.destroyAllSessions(userCode, DestroyReason.PASSWORD_CHANGED);
        log.info("用户 {} 修改密码成功，所有会话已失效", userCode);

        // 发布事件
        eventPublisher.publishEvent(new PasswordChangedEvent(userCode));
    }

    /**
     * 构建认证失败的响应，并发布 LoginFailedEvent（审计用真实状态 auditStatus，响应用对外状态 respStatus）。
     */
    private LoginResp failResp(LoginStatus auditStatus, LoginStatus respStatus, String username, String clientIp, String userAgent) {
        eventPublisher.publishEvent(LoginEvent.failed(username, clientIp, userAgent, auditStatus));

        LoginResp resp = new LoginResp();
        resp.setLoginStatus(respStatus.getCode());
        resp.setLoginMessage(respStatus.getMessage());
        return resp;
    }
}
