package com.wkclz.iam.portal.rest;

import com.wkclz.core.base.R;
import com.wkclz.core.identity.IdentityContext;
import com.wkclz.core.identity.UserIdentity;
import com.wkclz.iam.portal.Route;
import com.wkclz.iam.portal.bean.req.MfaCodeReq;
import com.wkclz.iam.portal.bean.resp.MfaPrepareResp;
import com.wkclz.iam.portal.bean.resp.MfaStatusResp;
import com.wkclz.iam.portal.service.MfaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * MFA 安全验证接口 — TOTP 绑定/解绑/验证与会话验证状态。
 *
 * @author shrimp
 */
@RestController
@RequestMapping(Route.PREFIX)
@Validated
@Tag(name = "MFA 安全验证", description = "TOTP 绑定与验证接口")
public class MfaRest {

    @Autowired
    private MfaService mfaService;

    @GetMapping(Route.USER_MFA_STATUS)
    @Operation(summary = "查询 MFA 验证状态")
    public R<MfaStatusResp> status() {
        UserIdentity identity = IdentityContext.get();
        if (identity == null || StringUtils.isBlank(identity.getUserCode())) {
            return R.error("userCode is blank");
        }
        return R.ok(mfaService.status(identity.getUserCode(), IdentityContext.getToken()));
    }

    @PostMapping(Route.USER_MFA_TOTP_PREPARE)
    @Operation(summary = "获取 TOTP 待绑定密钥")
    public R<MfaPrepareResp> prepare() {
        UserIdentity identity = IdentityContext.get();
        if (identity == null || StringUtils.isBlank(identity.getUserCode())) {
            return R.error("userCode is blank");
        }
        return R.ok(mfaService.prepare(identity.getUserCode(), identity.getUsername()));
    }

    @PostMapping(Route.USER_MFA_TOTP_BIND)
    @Operation(summary = "绑定 TOTP")
    public R<Void> bind(@Valid @RequestBody MfaCodeReq req) {
        UserIdentity identity = IdentityContext.get();
        if (identity == null || StringUtils.isBlank(identity.getUserCode())) {
            return R.error("userCode is blank");
        }
        mfaService.bind(identity.getUserCode(), req.getCode(), IdentityContext.getToken());
        return R.ok();
    }

    @PostMapping(Route.USER_MFA_TOTP_UNBIND)
    @Operation(summary = "解绑 TOTP")
    public R<Void> unbind(@Valid @RequestBody MfaCodeReq req) {
        UserIdentity identity = IdentityContext.get();
        if (identity == null || StringUtils.isBlank(identity.getUserCode())) {
            return R.error("userCode is blank");
        }
        mfaService.unbind(identity.getUserCode(), req.getCode(), identity.getUserCode());
        return R.ok();
    }

    @PostMapping(Route.USER_MFA_VERIFY)
    @Operation(summary = "验证 TOTP 动态码")
    public R<Void> verify(@Valid @RequestBody MfaCodeReq req) {
        UserIdentity identity = IdentityContext.get();
        if (identity == null || StringUtils.isBlank(identity.getUserCode())) {
            return R.error("userCode is blank");
        }
        mfaService.verify(identity.getUserCode(), req.getCode(), IdentityContext.getToken());
        return R.ok();
    }
}
