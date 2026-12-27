package com.wkclz.iam.portal.bean.req;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;

/**
 * 登录请求。
 */
@Data
@Schema(description = "登录请求")
public class LoginReq implements Serializable {

    @NotBlank(message = "用户名不能为空")
    @Schema(description = "用户名", requiredMode = Schema.RequiredMode.REQUIRED)
    private String username;

    @NotBlank(message = "密码不能为空")
    @Schema(description = "密码", requiredMode = Schema.RequiredMode.REQUIRED)
    private String password;

    @Schema(description = "验证码方案，pow 工作量证明（缺省按 image 图片验证码，tianai 为历史兼容值）")
    private String captchaType;

    @Schema(description = "验证码ID")
    private String captchaId;

    @Schema(description = "验证码")
    private String captchaCode;

    @Schema(description = "TIANAI 二次校验数据 JSON（POW nonce 串/滑块 track），captchaType=pow/tianai 时必填")
    private String captchaTrack;
}
