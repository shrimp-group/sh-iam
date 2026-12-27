package com.wkclz.iam.portal.bean.req;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;

/**
 * 密码过期自助修改请求 — 免登录态，靠用户名 + 旧密码 + 验证码建立身份信任。
 */
@Data
@Schema(description = "密码过期自助修改请求")
public class ExpiredPasswordChangeReq implements Serializable {

    @NotBlank(message = "用户名不能为空")
    @Schema(description = "用户名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String username;

    @NotBlank(message = "旧密码不能为空")
    @Schema(description = "旧密码（RSA 密文）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String oldPassword;

    @NotBlank(message = "新密码不能为空")
    @Schema(description = "新密码（RSA 密文）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String newPassword;

    @Schema(description = "验证码方案，pow 工作量证明（缺省按 image 图片验证码，tianai 为历史兼容值）")
    private String captchaType;

    @Schema(description = "验证码ID，image 方案与 captchaCode 配套必填，pow/tianai 方案与 captchaTrack 配套必填")
    private String captchaId;

    @Schema(description = "图片验证码，image 方案下与 captchaId 配套必填")
    private String captchaCode;

    @Schema(description = "TIANAI 二次校验数据 JSON（POW nonce 串/滑块 track），captchaType=pow/tianai 时必填")
    private String captchaTrack;
}
