package com.wkclz.iam.session.enums;

/**
 * MFA 多因素验证方式枚举。
 *
 * <p>共用枚举统一收敛于 iam-session（依赖链上游，iam-portal / iam-admin 经依赖传递可用），
 * 应用级配置 iam_app.mfa_methods（逗号分隔枚举名）与验证分发共用。</p>
 */
public enum MfaType {

    /**
     * TOTP 认证器
     */
    TOTP("TOTP认证器"),

    /**
     * 短信验证码
     */
    SMS("短信验证码");

    private final String desc;

    MfaType(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

}
