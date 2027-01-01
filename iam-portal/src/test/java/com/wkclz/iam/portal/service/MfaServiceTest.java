package com.wkclz.iam.portal.service;

import com.wkclz.core.exception.UserException;
import com.wkclz.iam.common.entity.IamUserSecurity;
import com.wkclz.iam.portal.bean.resp.MfaPrepareResp;
import com.wkclz.iam.portal.bean.resp.MfaStatusResp;
import com.wkclz.iam.portal.config.IamPortalConfig;
import com.wkclz.iam.portal.mapper.PortalUserSecurityMapper;
import com.wkclz.iam.session.bean.Session;
import com.wkclz.iam.session.bean.SessionConstants;
import com.wkclz.iam.session.service.SessionStore;
import com.wkclz.tool.tools.Md5Tool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * MfaService 单元测试 — TOTP 绑定/解绑/验证、防重放与会话验证标记。
 *
 * <p>固定 RFC 6238 向量：T=59s → step 1 → 287082，经 currentTimeMillis 接缝注入（doReturn 防桩化时触发真实时钟）。</p>
 *
 * @author shrimp
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MfaService — TOTP 绑定与验证")
class MfaServiceTest {

    /** RFC 6238 向量时间：59s，命中步长 1 */
    private static final long FIXED_NOW = 59_000L;
    /** RFC 6238 测试密钥：Base32("12345678901234567890") */
    private static final String SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
    /** RFC 6238 向量：T=59s 的 6 位动态码 */
    private static final String CODE = "287082";
    private static final String USER_CODE = "UC001";
    private static final String TOKEN = "test-token";
    private static final long PENDING_TTL = 5L;
    private static final long USED_TTL = 90L;

    @Mock
    private PortalUserSecurityMapper mapper;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOps;
    @Mock
    private SessionStore sessionStore;

    @Captor
    private ArgumentCaptor<IamUserSecurity> securityCaptor;
    @Captor
    private ArgumentCaptor<Map<String, String>> metadataCaptor;

    private MfaService service;

    @BeforeEach
    void setUp() {
        service = Mockito.spy(new MfaService());
        // 固定时间接缝（lenient：prepare/status 等用例不触达时间，避免严格桩误报）
        lenient().doReturn(FIXED_NOW).when(service).currentTimeMillis();
        IamPortalConfig config = new IamPortalConfig();
        config.setTotpIssuer("sh-iam");
        // Service 为 @Resource 字段注入，测试经反射装配（对齐主代码注入风格）
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "stringRedisTemplate", stringRedisTemplate);
        ReflectionTestUtils.setField(service, "sessionStore", sessionStore);
        ReflectionTestUtils.setField(service, "config", config);
    }

    @Nested
    @DisplayName("prepare 生成待绑定密钥")
    class Prepare {

        @Test
        @DisplayName("返回 Base32 密钥与 otpauth URI（issuer=sh-iam）与二维码 Base64，密钥写入 Redis 5 分钟")
        void returnsSecretAndUriAndWritesPending() {
            when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);

            MfaPrepareResp resp = service.prepare(USER_CODE, "user@example.com");

            assertNotNull(resp.getSecret());
            assertEquals(32, resp.getSecret().length());
            assertTrue(resp.getOtpauthUri().startsWith("otpauth://totp/"));
            assertTrue(resp.getOtpauthUri().contains("issuer=sh-iam"));
            assertTrue(resp.getOtpauthUri().contains("secret=" + resp.getSecret()));
            assertTrue(resp.getQrCodeBase64().startsWith("data:image/png;base64,"));
            assertTrue(resp.getQrCodeBase64().length() > "data:image/png;base64,".length());
            verify(valueOps).set(eq("iam:totp:pending:" + USER_CODE), eq(resp.getSecret()),
                eq(PENDING_TTL), eq(TimeUnit.MINUTES));
        }
    }

    @Nested
    @DisplayName("bind 绑定 TOTP")
    class Bind {

        @Test
        @DisplayName("待绑定密钥不存在或已过期 → 抛 UserException，不触达 DB")
        void pendingMissingRejected() {
            when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
            when(valueOps.get("iam:totp:pending:" + USER_CODE)).thenReturn(null);

            UserException ex = assertThrows(UserException.class,
                () -> service.bind(USER_CODE, CODE, TOKEN));
            assertEquals("待绑定密钥不存在或已过期，请重新获取", ex.getMessage());
            verifyNoInteractions(mapper);
        }

        @Test
        @DisplayName("动态码错误 → 抛 UserException，不写绑定")
        void wrongCodeRejected() {
            when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
            when(valueOps.get("iam:totp:pending:" + USER_CODE)).thenReturn(SECRET);

            UserException ex = assertThrows(UserException.class,
                () -> service.bind(USER_CODE, "000000", TOKEN));
            assertEquals("动态码错误", ex.getMessage());
            verify(mapper, never()).insert(any(IamUserSecurity.class));
        }

        @Test
        @DisplayName("绑定成功（新绑定）→ insert 捕获实体、pending 删除、会话标记 mfaVerified=1")
        void bindSuccessInsertsAndMarksSession() {
            when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
            when(valueOps.get("iam:totp:pending:" + USER_CODE)).thenReturn(SECRET);
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(null);
            when(sessionStore.get(Md5Tool.md5(TOKEN))).thenReturn(new Session());

            service.bind(USER_CODE, CODE, TOKEN);

            verify(mapper).insert(securityCaptor.capture());
            IamUserSecurity inserted = securityCaptor.getValue();
            assertEquals(USER_CODE, inserted.getUserCode());
            assertEquals("TOTP", inserted.getSecurityType());
            assertEquals(SECRET, inserted.getSecurityValue());
            assertEquals(USER_CODE, inserted.getCreateBy());
            assertEquals(USER_CODE, inserted.getUpdateBy());
            verify(stringRedisTemplate).delete("iam:totp:pending:" + USER_CODE);
            verify(sessionStore).updateMetadata(eq(Md5Tool.md5(TOKEN)), metadataCaptor.capture());
            assertEquals("1", metadataCaptor.getValue().get(SessionConstants.METADATA_MFA_VERIFIED));
        }

        @Test
        @DisplayName("已有未删除绑定 → 走 updateValue 更新路径，不 insert")
        void bindUpdatesExistingRow() {
            when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
            when(valueOps.get("iam:totp:pending:" + USER_CODE)).thenReturn(SECRET);
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(bound());

            service.bind(USER_CODE, CODE, TOKEN);

            verify(mapper).updateValue(securityCaptor.capture());
            assertEquals(SECRET, securityCaptor.getValue().getSecurityValue());
            assertEquals(USER_CODE, securityCaptor.getValue().getUpdateBy());
            verify(mapper, never()).insert(any(IamUserSecurity.class));
        }
    }

    @Nested
    @DisplayName("unbind 解绑 TOTP")
    class Unbind {

        @Test
        @DisplayName("未绑定 → 抛 UserException")
        void unbindNotBoundRejected() {
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(null);

            UserException ex = assertThrows(UserException.class,
                () -> service.unbind(USER_CODE, CODE, USER_CODE));
            assertEquals("用户未绑定TOTP", ex.getMessage());
        }

        @Test
        @DisplayName("动态码错误 → 抛 UserException，不删除绑定")
        void unbindWrongCodeRejected() {
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(bound());

            UserException ex = assertThrows(UserException.class,
                () -> service.unbind(USER_CODE, "000000", USER_CODE));
            assertEquals("动态码错误", ex.getMessage());
            verify(mapper, never()).deleteByUserCodeAndType(anyString(), anyString(), anyString());
        }

        @Test
        @DisplayName("解绑成功 → 删除绑定 + 清理会话标记（带标记会话重写，无标记会话跳过）")
        void unbindSuccessClearsFlag() {
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(bound());
            when(sessionStore.getSessionIds(USER_CODE)).thenReturn(List.of("sid-a", "sid-b"));
            Session flagged = new Session();
            flagged.setSessionId("sid-a");
            flagged.addMetadata(SessionConstants.METADATA_MFA_VERIFIED, "1");
            flagged.addMetadata("role", "admin");
            Session plain = new Session();
            plain.setSessionId("sid-b");
            when(sessionStore.get("sid-a")).thenReturn(flagged);
            when(sessionStore.get("sid-b")).thenReturn(plain);

            service.unbind(USER_CODE, CODE, USER_CODE);

            verify(mapper).deleteByUserCodeAndType(USER_CODE, "TOTP", USER_CODE);
            verify(sessionStore).updateMetadata(eq("sid-a"), metadataCaptor.capture());
            Map<String, String> metadata = metadataCaptor.getValue();
            assertFalse(metadata.containsKey(SessionConstants.METADATA_MFA_VERIFIED), "mfaVerified 应被移除");
            assertEquals("admin", metadata.get("role"), "其他 metadata 键保留");
            verify(sessionStore, never()).updateMetadata(eq("sid-b"), anyMap());
        }
    }

    @Nested
    @DisplayName("verify 验证动态码")
    class Verify {

        @Test
        @DisplayName("未绑定 → 抛 UserException 提示先绑定")
        void verifyNotBoundRejected() {
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(null);

            UserException ex = assertThrows(UserException.class,
                () -> service.verify(USER_CODE, CODE, TOKEN));
            assertEquals("用户未绑定TOTP，请先绑定", ex.getMessage());
        }

        @Test
        @DisplayName("动态码错误 → 抛 UserException，不写防重放键")
        void verifyWrongCodeRejected() {
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(bound());

            assertThrows(UserException.class, () -> service.verify(USER_CODE, "000000", TOKEN));
            verify(valueOps, never()).setIfAbsent(anyString(), anyString(), anyLong(), any(TimeUnit.class));
        }

        @Test
        @DisplayName("绑定类型非 TOTP（如未来 SMS）→ 抛 UserException 暂未实现")
        void verifyNonTotpTypeRejected() {
            IamUserSecurity sms = bound();
            sms.setSecurityType("SMS");
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(sms);

            UserException ex = assertThrows(UserException.class,
                () -> service.verify(USER_CODE, CODE, TOKEN));
            assertEquals("该验证方式暂未实现", ex.getMessage());
        }

        @Test
        @DisplayName("验证成功 → 防重放键写入（usedKey 含 step=1）并标记会话 mfaVerified=1")
        void verifySuccessMarksSession() {
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(bound());
            when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
            when(valueOps.setIfAbsent("iam:totp:used:" + USER_CODE + ":1", "1", USED_TTL, TimeUnit.SECONDS))
                .thenReturn(true);
            when(sessionStore.get(Md5Tool.md5(TOKEN))).thenReturn(new Session());

            service.verify(USER_CODE, CODE, TOKEN);

            verify(sessionStore).updateMetadata(eq(Md5Tool.md5(TOKEN)), metadataCaptor.capture());
            assertEquals("1", metadataCaptor.getValue().get(SessionConstants.METADATA_MFA_VERIFIED));
        }

        @Test
        @DisplayName("防重放：动态码已被使用 → 抛 UserException，不标记会话")
        void verifyReplayRejected() {
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(bound());
            when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
            when(valueOps.setIfAbsent(anyString(), anyString(), anyLong(), any(TimeUnit.class)))
                .thenReturn(false);

            UserException ex = assertThrows(UserException.class,
                () -> service.verify(USER_CODE, CODE, TOKEN));
            assertEquals("动态码已被使用，请等待下一周期", ex.getMessage());
            verify(sessionStore, never()).updateMetadata(anyString(), anyMap());
        }
    }

    @Nested
    @DisplayName("status 状态查询")
    class Status {

        @Test
        @DisplayName("已绑定 + 会话已验证 → true/true")
        void boundAndVerified() {
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(bound());
            Session session = new Session();
            session.addMetadata(SessionConstants.METADATA_MFA_VERIFIED, "1");
            when(sessionStore.get(Md5Tool.md5(TOKEN))).thenReturn(session);

            MfaStatusResp resp = service.status(USER_CODE, TOKEN);

            assertTrue(resp.getTotpBound());
            assertTrue(resp.getSessionVerified());
        }

        @Test
        @DisplayName("未绑定 + 空 token → false/false，不触达会话存储")
        void unboundAndBlankToken() {
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(null);

            MfaStatusResp resp = service.status(USER_CODE, " ");

            assertFalse(resp.getTotpBound());
            assertFalse(resp.getSessionVerified());
            verifyNoInteractions(sessionStore);
        }
    }

    @Nested
    @DisplayName("isTotpBound 绑定查询")
    class IsTotpBound {

        @Test
        @DisplayName("已绑定 → true；未绑定 → false")
        void boundAndUnbound() {
            when(mapper.selectByUserCodeAndType(USER_CODE, "TOTP")).thenReturn(bound());
            assertTrue(service.isTotpBound(USER_CODE));

            when(mapper.selectByUserCodeAndType("UC002", "TOTP")).thenReturn(null);
            assertFalse(service.isTotpBound("UC002"));
        }
    }

    // ========== 构造辅助 ==========

    private IamUserSecurity bound() {
        IamUserSecurity entity = new IamUserSecurity();
        entity.setId(1L);
        entity.setUserCode(USER_CODE);
        entity.setSecurityType("TOTP");
        entity.setSecurityValue(SECRET);
        entity.setVersion(0);
        return entity;
    }
}
