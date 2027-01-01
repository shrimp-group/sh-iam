package com.wkclz.iam.session.filter;

import com.alibaba.fastjson2.JSON;
import com.wkclz.core.identity.IdentityContext;
import com.wkclz.iam.session.bean.Session;
import com.wkclz.iam.session.bean.SessionConstants;
import com.wkclz.iam.session.cache.AuthCacheManager;
import com.wkclz.iam.session.config.IamSessionConfig;
import com.wkclz.iam.session.service.AuthPermissionService;
import com.wkclz.iam.session.service.SessionStore;
import com.wkclz.tool.tools.Md5Tool;
import jakarta.annotation.Resource;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * MFA 强制拦截过滤器 — 会话认证之后、接口权限判断之前，拦截未完成 MFA 安全验证的会话。
 *
 * <p>过滤器链顺序：RequestRecordFilter(LOWEST_PRECEDENCE - 10) → SessionAuthFilter(LOWEST_PRECEDENCE - 5)
 * → <b>MfaEnforceFilter(LOWEST_PRECEDENCE - 4)</b> → AuthPermissionFilter(LOWEST_PRECEDENCE - 3)
 * → RequestControlFilter(LOWEST_PRECEDENCE)。</p>
 *
 * <p>仅独立部署生效（配置 {@code iam.session.app-code}）：应用 mfa_methods 配置含 TOTP 即强制（本期唯一已实现方式），
 * 会话 metadata 携带 {@code mfaVerified=1} 标记放行，否则 403 引导完成 MFA 验证。
 * 放行条件（任一满足即放行）：总开关关闭（{@code iam.session.mfa-enforce-enabled}）/
 * 合并部署（GLOBAL 不拦截）/ 白名单（本地 WhiteListMatcher ∪ DB 白名单）/
 * 无身份（SessionAuthFilter 已 401）/ 应用未强制 MFA / 会话已验证；
 * 强制判定与会话读取异常 fail-open 放行。</p>
 */
@Slf4j
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 4)
public class MfaEnforceFilter extends OncePerRequestFilter {

    @Resource
    private IamSessionConfig config;
    @Resource
    private SessionStore sessionStore;
    @Resource
    private WhiteListMatcher whiteListMatcher;
    @Resource
    private AuthPermissionService authPermissionService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        String method = request.getMethod();
        String uri = request.getRequestURI();

        // 1. 总开关：关闭则全量放行
        if (!Boolean.TRUE.equals(config.getMfaEnforceEnabled())) {
            chain.doFilter(request, response);
            return;
        }
        // 2. 鉴权资源键：合并部署（GLOBAL）不拦截，与 requireMfa 内部判断双保险
        String ownerKey = StringUtils.isNotBlank(config.getAppCode()) ? config.getAppCode() : AuthCacheManager.GLOBAL_KEY;
        if (AuthCacheManager.GLOBAL_KEY.equals(ownerKey)) {
            chain.doFilter(request, response);
            return;
        }
        // 3. 白名单（本地 ∪ DB）→ 放行
        if (whiteListMatcher.isWhiteListed(uri) || authPermissionService.isApiWhiteListed(ownerKey, method, uri)) {
            chain.doFilter(request, response);
            return;
        }
        // 4. 无身份 → 放行（SessionAuthFilter 已 401）
        if (IdentityContext.get() == null) {
            chain.doFilter(request, response);
            return;
        }
        // 5. MFA 强制判定：应用未强制 → 放行（判定异常 fail-open 放行）
        boolean enforced;
        try {
            enforced = authPermissionService.requireMfa(ownerKey);
        } catch (Exception e) {
            log.error("MFA 强制判定异常，fail-open 放行: ownerKey={}, method={}, uri={}", ownerKey, method, uri, e);
            chain.doFilter(request, response);
            return;
        }
        if (!enforced) {
            chain.doFilter(request, response);
            return;
        }
        // 6. 会话已验证 → 放行
        if (isSessionVerified(uri)) {
            chain.doFilter(request, response);
            return;
        }
        // 7. 拦截：引导完成 MFA 安全验证
        log.warn("MFA 验证拦截: userCode={}, ownerKey={}, method={}, uri={}", IdentityContext.get().getUserCode(), ownerKey, method, uri);
        writeForbidden(response, "请先完成 MFA 安全验证");
    }

    /**
     * 会话 MFA 验证标记检查：token 定位会话，metadata 携带 {@code mfaVerified=1} 即已验证；
     * 会话读取异常 fail-open 放行（返回 true）。
     */
    private boolean isSessionVerified(String uri) {
        String token = IdentityContext.getToken();
        if (StringUtils.isBlank(token)) {
            return false;
        }
        try {
            Session session = sessionStore.get(Md5Tool.md5(token));
            return session != null && SessionConstants.METADATA_MFA_VERIFIED_VALUE
                .equals(session.getMetadata().get(SessionConstants.METADATA_MFA_VERIFIED));
        } catch (Exception e) {
            log.error("会话 MFA 标记读取异常，fail-open 放行: uri={}", uri, e);
            return true;
        }
    }

    private void writeForbidden(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(JSON.toJSONString(new ErrorResponse(message)).getBytes(StandardCharsets.UTF_8));
    }

    private record ErrorResponse(String message) {
    }
}
