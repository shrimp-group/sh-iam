package com.wkclz.iam.common.enums;

/**
 * 用户安全绑定类型枚举（iam_user_security.security_type）。
 *
 * <p>本期仅 TOTP，未来可扩展 IP_RANGE 等非 MFA 绑定。</p>
 */
public enum SecurityType {

    /**
     * TOTP 动态码绑定
     */
    TOTP("TOTP动态码绑定");

    private final String desc;

    SecurityType(String desc) {
        this.desc = desc;
    }

    public String getDesc() {
        return desc;
    }

}
