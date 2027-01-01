package com.wkclz.iam.portal.bean.req;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;

@Data
@EqualsAndHashCode(callSuper = false)
@Schema(description = "MFA 动态码请求")
public class MfaCodeReq implements Serializable {

    @NotBlank(message = "动态码不能为空")
    @Schema(description = "6 位动态码")
    private String code;

}
