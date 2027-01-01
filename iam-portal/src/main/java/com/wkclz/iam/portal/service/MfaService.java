package com.wkclz.iam.portal.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.wkclz.core.exception.SystemException;
import com.wkclz.core.exception.UserException;
import com.wkclz.iam.common.entity.IamUserSecurity;
import com.wkclz.iam.common.enums.SecurityType;
import com.wkclz.iam.portal.bean.resp.MfaPrepareResp;
import com.wkclz.iam.portal.bean.resp.MfaStatusResp;
import com.wkclz.iam.portal.config.IamPortalConfig;
import com.wkclz.iam.portal.helper.TotpHelper;
import com.wkclz.iam.portal.mapper.PortalUserSecurityMapper;
import com.wkclz.iam.session.bean.Session;
import com.wkclz.iam.session.bean.SessionConstants;
import com.wkclz.iam.session.service.SessionStore;
import com.wkclz.tool.tools.Md5Tool;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * MFA 安全验证服务 — TOTP 待绑定密钥/绑定/解绑/动态码验证与会话验证标记管理。
 *
 * <p>待绑定密钥暂存 Redis（5 分钟 TTL）；验证通过按时间步写防重放键（90 秒 TTL 覆盖 ±1 窗口生命周期）；
 * 会话验证标记写入 metadata（mfaVerified=1），绑定变更时反向清理全部活跃会话标记。</p>
 *
 * @author shrimp
 */
@Slf4j
@Service
public class MfaService {

    /** 待绑定密钥 Redis Key 前缀 */
    private static final String PENDING_KEY_PREFIX = "iam:totp:pending:";
    /** 待绑定密钥有效期（分钟） */
    private static final long PENDING_TTL_MINUTES = 5;
    /** 防重放 Redis Key 前缀 */
    private static final String USED_STEP_KEY_PREFIX = "iam:totp:used:";
    /** 防重放键有效期（秒），覆盖 ±1 窗口的动态码生命周期 */
    private static final long USED_STEP_TTL_SECONDS = 90;
    /** 绑定二维码边长（像素，正方形） */
    private static final int QR_SIZE = 200;
    /** 二维码图片格式 */
    private static final String QR_IMAGE_FORMAT = "PNG";
    /** 二维码 data URI 前缀 */
    private static final String QR_DATA_PREFIX = "data:image/png;base64,";

    @Resource
    private IamPortalConfig config;
    @Resource
    private SessionStore sessionStore;
    @Resource
    private PortalUserSecurityMapper mapper;
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 查询 MFA 验证状态：用户级 TOTP 绑定情况 + 当前会话验证标记。
     */
    public MfaStatusResp status(String userCode, String token) {
        log.info("查询 MFA 状态: userCode={}", userCode);
        boolean totpBound = mapper.selectByUserCodeAndType(userCode, SecurityType.TOTP.name()) != null;
        Session session = currentSession(token);
        boolean sessionVerified = session != null
            && SessionConstants.METADATA_MFA_VERIFIED_VALUE
            .equals(session.getMetadata().get(SessionConstants.METADATA_MFA_VERIFIED));
        MfaStatusResp resp = new MfaStatusResp();
        resp.setTotpBound(totpBound);
        resp.setSessionVerified(sessionVerified);
        return resp;
    }

    /**
     * 生成 TOTP 待绑定密钥：密钥暂存 Redis（5 分钟 TTL），返回密钥与认证器扫码 URI。
     */
    public MfaPrepareResp prepare(String userCode, String account) {
        log.info("生成 TOTP 待绑定密钥: userCode={}", userCode);
        String secret = TotpHelper.generateSecret();
        String otpauthUri = TotpHelper.buildOtpauthUri(config.getTotpIssuer(), account, secret);
        stringRedisTemplate.opsForValue().set(PENDING_KEY_PREFIX + userCode, secret, PENDING_TTL_MINUTES, TimeUnit.MINUTES);
        MfaPrepareResp resp = new MfaPrepareResp();
        resp.setSecret(secret);
        resp.setOtpauthUri(otpauthUri);
        resp.setQrCodeBase64(toQrCodeBase64(otpauthUri));
        return resp;
    }

    /**
     * 绑定 TOTP：校验待绑定密钥与动态码 → 新增或更新绑定（乐观锁）→ 消费 pending → 标记当前会话已验证。
     */
    public void bind(String userCode, String code, String token) {
        log.info("绑定 TOTP: userCode={}", userCode);
        String pendingKey = PENDING_KEY_PREFIX + userCode;
        String pending = stringRedisTemplate.opsForValue().get(pendingKey);
        if (StringUtils.isBlank(pending)) {
            throw UserException.of("待绑定密钥不存在或已过期，请重新获取");
        }
        if (TotpHelper.verifyStep(code, pending, currentTimeMillis()) < 0) {
            throw UserException.of("动态码错误");
        }
        IamUserSecurity existing = mapper.selectByUserCodeAndType(userCode, SecurityType.TOTP.name());
        if (existing != null) {
            existing.setSecurityValue(pending);
            existing.setUpdateBy(userCode);
            mapper.updateValue(existing);
        } else {
            IamUserSecurity entity = new IamUserSecurity();
            entity.setUserCode(userCode);
            entity.setSecurityType(SecurityType.TOTP.name());
            entity.setSecurityValue(pending);
            entity.setCreateBy(userCode);
            entity.setUpdateBy(userCode);
            mapper.insert(entity);
        }
        stringRedisTemplate.delete(pendingKey);
        markSessionVerified(token);
        log.info("绑定 TOTP 成功: userCode={}", userCode);
    }

    /**
     * 解绑 TOTP：校验绑定存在与动态码 → 逻辑删除绑定 → 清理全部活跃会话验证标记。
     */
    public void unbind(String userCode, String code, String updateBy) {
        log.info("解绑 TOTP: userCode={}", userCode);
        IamUserSecurity bound = mapper.selectByUserCodeAndType(userCode, SecurityType.TOTP.name());
        if (bound == null) {
            throw UserException.of("用户未绑定TOTP");
        }
        if (TotpHelper.verifyStep(code, bound.getSecurityValue(), currentTimeMillis()) < 0) {
            throw UserException.of("动态码错误");
        }
        mapper.deleteByUserCodeAndType(userCode, SecurityType.TOTP.name(), updateBy);
        clearVerifiedFlag(userCode);
        log.info("解绑 TOTP 成功: userCode={}", userCode);
    }

    /**
     * 验证 TOTP 动态码：绑定存在校验 → 动态码校验 → 按时间步防重放 → 标记当前会话已验证。
     */
    public void verify(String userCode, String code, String token) {
        log.info("验证 TOTP 动态码: userCode={}", userCode);
        IamUserSecurity bound = mapper.selectByUserCodeAndType(userCode, SecurityType.TOTP.name());
        if (bound == null) {
            throw UserException.of("用户未绑定TOTP，请先绑定");
        }
        // 非TOTP绑定类型（如未来SMS）暂未实现
        if (!SecurityType.TOTP.name().equals(bound.getSecurityType())) {
            throw UserException.of("该验证方式暂未实现");
        }
        long step = TotpHelper.verifyStep(code, bound.getSecurityValue(), currentTimeMillis());
        if (step < 0) {
            throw UserException.of("动态码错误");
        }
        // 防重放：同一时间步的动态码仅允许验证一次
        String usedKey = USED_STEP_KEY_PREFIX + userCode + ":" + step;
        Boolean ok = stringRedisTemplate.opsForValue().setIfAbsent(usedKey, "1", USED_STEP_TTL_SECONDS, TimeUnit.SECONDS);
        if (!Boolean.TRUE.equals(ok)) {
            throw UserException.of("动态码已被使用，请等待下一周期");
        }
        markSessionVerified(token);
        log.info("验证 TOTP 动态码通过: userCode={}, step={}", userCode, step);
    }

    /**
     * 用户是否已绑定 TOTP（登录响应 mfaRequired 判定用）。
     */
    public boolean isTotpBound(String userCode) {
        log.info("查询 TOTP 绑定状态: userCode={}", userCode);
        return mapper.selectByUserCodeAndType(userCode, SecurityType.TOTP.name()) != null;
    }

    /**
     * 清理用户全部活跃会话的 MFA 验证标记（解绑后调用；无标记会话跳过不写）。
     */
    public void clearVerifiedFlag(String userCode) {
        log.info("清理会话 MFA 验证标记: userCode={}", userCode);
        List<String> sessionIds = sessionStore.getSessionIds(userCode);
        for (String sessionId : sessionIds) {
            Session session = sessionStore.get(sessionId);
            if (session != null && session.getMetadata().containsKey(SessionConstants.METADATA_MFA_VERIFIED)) {
                session.getMetadata().remove(SessionConstants.METADATA_MFA_VERIFIED);
                sessionStore.updateMetadata(sessionId, session.getMetadata());
            }
        }
    }

    /**
     * 当前时间戳（毫秒）— 测试固定时间的接缝
     */
    protected long currentTimeMillis() {
        return System.currentTimeMillis();
    }

    /**
     * otpauth URI 转二维码图片 Base64（PNG data URI，前端 img 直接可用）
     */
    private String toQrCodeBase64(String content) {
        try {
            BitMatrix matrix = new MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, QR_SIZE, QR_SIZE);
            try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                MatrixToImageWriter.writeToStream(matrix, QR_IMAGE_FORMAT, out);
                return QR_DATA_PREFIX + Base64.getEncoder().encodeToString(out.toByteArray());
            }
        } catch (Exception e) {
            log.error("二维码生成失败: error={}", e.getMessage(), e);
            throw SystemException.of("二维码生成失败");
        }
    }

    /**
     * 标记当前会话 MFA 验证已通过（token 空白或会话不存在时跳过）。
     */
    private void markSessionVerified(String token) {
        if (StringUtils.isBlank(token)) {
            log.warn("token 为空，跳过会话 MFA 标记");
            return;
        }
        String sessionId = Md5Tool.md5(token);
        Session session = sessionStore.get(sessionId);
        if (session == null) {
            log.warn("会话不存在，跳过 MFA 标记: sessionId={}", sessionId);
            return;
        }
        session.addMetadata(SessionConstants.METADATA_MFA_VERIFIED, SessionConstants.METADATA_MFA_VERIFIED_VALUE);
        sessionStore.updateMetadata(sessionId, session.getMetadata());
    }

    /**
     * 定位当前会话（token 空白或会话不存在返回 null）。
     */
    private Session currentSession(String token) {
        if (StringUtils.isBlank(token)) {
            return null;
        }
        return sessionStore.get(Md5Tool.md5(token));
    }
}
