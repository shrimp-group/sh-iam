package com.wkclz.iam.portal.rest;

import com.wkclz.core.base.R;
import com.wkclz.iam.portal.Route;
import com.wkclz.iam.portal.bean.resp.PictureCaptchaResp;
import com.wkclz.iam.portal.bean.resp.TianaiCaptchaResp;
import com.wkclz.iam.portal.service.CaptchaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(Route.PREFIX)
@Validated
@Tag(name = "验证码", description = "验证码接口")
public class CaptchaRest {

    @Autowired
    private CaptchaService captchaService;

    @GetMapping(Route.PUBLIC_CAPTCHA_CHART)
    @Operation(summary = "获取图形验证码")
    public R<PictureCaptchaResp> getCaptcha() {
        return R.ok(captchaService.generate());
    }

    @GetMapping(Route.PUBLIC_CAPTCHA_TIANAI)
    @Operation(summary = "获取TIANAI行为验证码")
    public R<TianaiCaptchaResp> getTianaiCaptcha() {
        return R.ok(captchaService.generateTianai());
    }
}
