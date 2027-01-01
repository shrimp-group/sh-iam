package com.wkclz.iam.portal.bean.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * TOTP 待绑定密钥响应
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Schema(description = "TOTP 待绑定密钥响应")
public class MfaPrepareResp {

    @Schema(description = "Base32 密钥")
    private String secret;

    @Schema(description = "认证器扫码 URI")
    private String otpauthUri;

    @Schema(description = "二维码图片 Base64（data:image/png;base64, 前缀，img 直接可用）")
    private String qrCodeBase64;

}
