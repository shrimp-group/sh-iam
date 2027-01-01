package com.wkclz.iam.common.enums;

/**
 * MFA 多因素验证方式枚举。
 *
 * <p>应用级配置 iam_app.mfa_methods（逗号分隔枚举名）与验证分发共用。</p>
 */
public enum MfaType {

    /**
     * TOTP 认证器
     */
    TOTP("TOTP认证器"),

    /**
     * 短信验证码（暂未实现，预留）
     */
    SMS("短信验证码(暂未实现,预留)");

    private final String desc;

    MfaType(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

}
