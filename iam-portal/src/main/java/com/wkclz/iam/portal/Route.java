package com.wkclz.iam.portal;

import com.wkclz.core.annotation.Router;

@Router(module = "iam-portal", prefix = Route.PREFIX)
public interface Route {

    String PREFIX = "/iam-portal";

    // 登录模块
    String PUBLIC_CAPTCHA_CHART = "/public/captcha/chart";
    String PUBLIC_SSO_LOGIN = "/public/sso/login";
    String PUBLIC_SSO_LOGOUT = "/public/sso/logout";
    String PUBLIC_SSO_REFRESH_TOKEN = "/public/sso/refresh-token";
    String PUBLIC_SSO_APP_INFO = "/public/sso/app-info";
    String PUBLIC_SSO_FORGOT_PASSWORD = "/public/sso/forgot-password";
    String PUBLIC_SSO_RESET_PASSWORD = "/public/sso/reset-password";


    String USER_MENU_TREE = "/user/menu/tree";
    String USER_MENU_TREE_RUOYI = "/user/menu/tree/ruoyi";

    // 权限资源远程取数（iam-session 远程形态，AK 验签）
    String PUBLIC_AUTH_APP_RESOURCE = "/public/auth/app-resource";
    String PUBLIC_AUTH_USER_ROLES = "/public/auth/user-roles";
    String PUBLIC_AUTH_CHANGES = "/public/auth/changes";

    // 注册模块
    String PUBLIC_SSO_REGISTER = "/public/sso/register";
    String PUBLIC_SSO_REGISTER_VERIFY = "/public/sso/register/verify";

    // 个人中心模块
    String USER_INFO = "/user/info";
    String USER_UPDATE = "/user/update";
    String USER_CHANGE_PASSWORD = "/user/change-password";
    String USER_BIND_PHONE = "/user/bind-phone";
    String USER_BIND_EMAIL = "/user/bind-email";
    String USER_LOGIN_RECORDS = "/user/login-records";
    String USER_OPERATE_RECORDS = "/user/operate-records";

    // MFA 安全验证模块
    String USER_MFA_STATUS = "/user/mfa/status";
    String USER_MFA_TOTP_PREPARE = "/user/mfa/totp/prepare";
    String USER_MFA_TOTP_BIND = "/user/mfa/totp/bind";
    String USER_MFA_TOTP_UNBIND = "/user/mfa/totp/unbind";
    String USER_MFA_VERIFY = "/user/mfa/verify";

    // 用户选择
    String USER_OPTIONS = "/user/options";

    // 门户模块
    String PORTAL_INDEX_DATA = "/portal/index-data";
    String PORTAL_NOTICES = "/portal/notices";
    String PORTAL_STATISTICS = "/portal/statistics";
    String PORTAL_TODO_LIST = "/portal/todo-list";
    String PORTAL_APP_OPTIONS = "/portal/app-options";

}
