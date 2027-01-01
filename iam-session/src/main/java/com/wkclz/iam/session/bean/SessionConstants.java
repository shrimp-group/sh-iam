package com.wkclz.iam.session.bean;

/**
 * iam-session 模块常量池。
 *
 * <p>跨类共享常量集中于此，供 iam-session 过滤器与 iam-portal / iam-admin 服务共用。</p>
 */
public final class SessionConstants {

    /** 会话扩展属性：MFA 验证已通过标记键 */
    public static final String METADATA_MFA_VERIFIED = "mfaVerified";

    /** 会话扩展属性：MFA 验证已通过标记值 */
    public static final String METADATA_MFA_VERIFIED_VALUE = "1";

    private SessionConstants() {
    }
}
