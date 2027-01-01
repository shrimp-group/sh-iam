package com.wkclz.iam.session.filter;

import com.wkclz.core.identity.IdentityContext;
import com.wkclz.core.identity.UserIdentity;
import com.wkclz.iam.session.bean.Session;
import com.wkclz.iam.session.bean.SessionConstants;
import com.wkclz.iam.session.config.IamSessionConfig;
import com.wkclz.iam.session.service.AuthPermissionService;
import com.wkclz.iam.session.service.SessionStore;
import com.wkclz.tool.tools.Md5Tool;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MfaEnforceFilter 单元测试 — 总开关/部署形态/白名单/身份/强制判定/会话 MFA 标记全分支与 fail-open。
 */
class MfaEnforceFilterTest {

    private static final String URI = "/iam-admin/user/page";
    private static final String APP = "appA";
    private static final String USER = "user_1";
    private static final String SESSION_ID = Md5Tool.md5("token");

    private IamSessionConfig config;
    private WhiteListMatcher whiteListMatcher;
    private AuthPermissionService authPermissionService;
    private SessionStore sessionStore;
    private MfaEnforceFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        config = new IamSessionConfig();
        whiteListMatcher = mock(WhiteListMatcher.class);
        authPermissionService = mock(AuthPermissionService.class);
        sessionStore = mock(SessionStore.class);
        // 过滤器为 @Resource 字段注入，测试经反射装配（对齐主代码注入风格）
        filter = new MfaEnforceFilter();
        ReflectionTestUtils.setField(filter, "config", config);
        ReflectionTestUtils.setField(filter, "whiteListMatcher", whiteListMatcher);
        ReflectionTestUtils.setField(filter, "authPermissionService", authPermissionService);
        ReflectionTestUtils.setField(filter, "sessionStore", sessionStore);
        request = new MockHttpServletRequest("GET", URI);
        response = new MockHttpServletResponse();
        chain = mock(FilterChain.class);
        // 默认独立部署（配置 appCode）+ 已认证身份 + 总开关开启（@Value 默认值不生效，需显式设置），合并部署用例单独改回
        config.setAppCode(APP);
        config.setMfaEnforceEnabled(true);
        UserIdentity identity = new UserIdentity();
        identity.setUserCode(USER);
        IdentityContext.set(identity, "token");
    }

    @AfterEach
    void tearDown() {
        IdentityContext.clear();
    }

    @Test
    void mergedDeploySkips() throws ServletException, IOException {
        // 合并部署（未配置 app-code → ownerKey=GLOBAL）不拦截，且不触发 MFA 强制判定
        config.setAppCode(null);
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        verify(authPermissionService, never()).requireMfa(anyString());
    }

    @Test
    void disabledSwitchSkips() throws ServletException, IOException {
        // 总开关关闭（iam.session.mfa-enforce-enabled=false）→ 全量放行
        config.setMfaEnforceEnabled(false);
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        verify(authPermissionService, never()).requireMfa(anyString());
    }

    @Test
    void whiteListSkips() throws ServletException, IOException {
        // 本地白名单命中 → 放行
        when(whiteListMatcher.isWhiteListed(URI)).thenReturn(true);
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        verify(authPermissionService, never()).requireMfa(anyString());
    }

    @Test
    void dbWhiteListSkips() throws ServletException, IOException {
        // DB 白名单命中（本地未命中）→ 放行
        when(whiteListMatcher.isWhiteListed(URI)).thenReturn(false);
        when(authPermissionService.isApiWhiteListed(APP, "GET", URI)).thenReturn(true);
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        verify(authPermissionService).isApiWhiteListed(APP, "GET", URI);
        verify(authPermissionService, never()).requireMfa(anyString());
    }

    @Test
    void noIdentitySkips() throws ServletException, IOException {
        // 无身份（SessionAuthFilter 已 401）→ 放行
        IdentityContext.clear();
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        verify(authPermissionService, never()).requireMfa(anyString());
    }

    @Test
    void notEnforcedSkips() throws ServletException, IOException {
        // 应用未强制 MFA（mfa_methods 不含 TOTP）→ 放行，不读会话
        when(authPermissionService.requireMfa(APP)).thenReturn(false);
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        verify(sessionStore, never()).get(anyString());
    }

    @Test
    void verifiedSessionPasses() throws ServletException, IOException {
        // 应用强制 MFA + 会话携带 mfaVerified=1 标记 → 放行
        when(authPermissionService.requireMfa(APP)).thenReturn(true);
        Session session = new Session();
        session.setSessionId(SESSION_ID);
        session.setSubjectId(USER);
        session.addMetadata(SessionConstants.METADATA_MFA_VERIFIED, SessionConstants.METADATA_MFA_VERIFIED_VALUE);
        when(sessionStore.get(SESSION_ID)).thenReturn(session);
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        verify(sessionStore).get(SESSION_ID);
        assertEquals(200, response.getStatus());
    }

    @Test
    void unverifiedSessionRejected() throws ServletException, IOException {
        // 应用强制 MFA + 会话无 MFA 标记 → 403 拦截，引导完成 MFA 验证
        when(authPermissionService.requireMfa(APP)).thenReturn(true);
        Session session = new Session();
        session.setSessionId(SESSION_ID);
        when(sessionStore.get(SESSION_ID)).thenReturn(session);
        filter.doFilter(request, response, chain);
        verify(chain, never()).doFilter(request, response);
        assertEquals(403, response.getStatus());
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals("{\"message\":\"请先完成 MFA 安全验证\"}", body);
    }

    @Test
    void sessionMissingRejected() throws ServletException, IOException {
        // 应用强制 MFA + 会话缺失（Redis 无对应会话）→ 403 拦截
        when(authPermissionService.requireMfa(APP)).thenReturn(true);
        when(sessionStore.get(SESSION_ID)).thenReturn(null);
        filter.doFilter(request, response, chain);
        verify(chain, never()).doFilter(request, response);
        assertEquals(403, response.getStatus());
    }

    @Test
    void requireMfaErrorFailOpen() throws ServletException, IOException {
        // MFA 强制判定异常 → fail-open 放行
        when(authPermissionService.requireMfa(APP)).thenThrow(new RuntimeException("cache error"));
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
    }

    @Test
    void sessionStoreErrorFailOpen() throws ServletException, IOException {
        // 会话读取异常 → fail-open 放行
        when(authPermissionService.requireMfa(APP)).thenReturn(true);
        when(sessionStore.get(SESSION_ID)).thenThrow(new RuntimeException("redis error"));
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
    }
}
