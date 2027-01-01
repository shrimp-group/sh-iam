package com.wkclz.iam.portal.bean.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * MFA 验证状态响应
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Schema(description = "MFA 验证状态响应")
public class MfaStatusResp {

    @Schema(description = "是否已绑定 TOTP")
    private Boolean totpBound;

    @Schema(description = "当前会话是否已通过 MFA 验证")
    private Boolean sessionVerified;

}
