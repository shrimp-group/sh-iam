package com.wkclz.iam.admin.service;

import com.wkclz.core.exception.ValidationException;
import org.apache.commons.lang3.StringUtils;

import java.util.regex.Pattern;

/**
 * 业务编码格式校验：接口/菜单/角色编码，仅约束用户显式指定的编码，自动生成编码由生成器保证格式
 */
public final class BizCodeChecker {

    /**
     * 前缀 + 非前缀部分小写字母开头，仅允许小写字母、数字、下划线，总长不超过 50
     */
    private static final Pattern API_CODE_PATTERN = Pattern.compile("^api_[a-z][a-z0-9_]{0,45}$");
    private static final Pattern MENU_CODE_PATTERN = Pattern.compile("^menu_[a-z][a-z0-9_]{0,44}$");
    private static final Pattern ROLE_CODE_PATTERN = Pattern.compile("^role_[a-z][a-z0-9_]{0,44}$");

    private BizCodeChecker() {
    }

    public static void checkApiCode(String apiCode) {
        check(API_CODE_PATTERN, apiCode, "接口编码必须以 api_ 开头，非前缀部分仅允许小写字母、数字、下划线，总长不超过 50");
    }

    public static void checkMenuCode(String menuCode) {
        check(MENU_CODE_PATTERN, menuCode, "菜单编码必须以 menu_ 开头，非前缀部分仅允许小写字母、数字、下划线，总长不超过 50");
    }

    public static void checkRoleCode(String roleCode) {
        check(ROLE_CODE_PATTERN, roleCode, "角色编码必须以 role_ 开头，非前缀部分仅允许小写字母、数字、下划线，总长不超过 50");
    }

    private static void check(Pattern pattern, String code, String message) {
        if (StringUtils.isNotBlank(code) && !pattern.matcher(code).matches()) {
            throw ValidationException.of(message);
        }
    }
}
