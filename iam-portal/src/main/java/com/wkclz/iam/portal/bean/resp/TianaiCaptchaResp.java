package com.wkclz.iam.portal.bean.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * TIANAI 行为验证码响应。
 */
@Data
@Schema(description = "TIANAI 行为验证码响应")
public class TianaiCaptchaResp implements Serializable {

    @Schema(description = "验证码ID")
    private String captchaId;

    @Schema(description = "前端渲染所需数据 JSON")
    private String captchaData;
}
