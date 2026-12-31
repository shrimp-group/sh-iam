package com.wkclz.iam.admin.service;

import com.wkclz.core.exception.ValidationException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * BizCodeChecker 编码格式校验：空值跳过（由调用方走自动生成分支），非空不合规即抛 ValidationException
 */
class BizCodeCheckerTest {

    @Test
    void validCodesPass() {
        assertDoesNotThrow(() -> BizCodeChecker.checkApiCode("api_user_login"));
        assertDoesNotThrow(() -> BizCodeChecker.checkMenuCode("menu_system_user"));
        assertDoesNotThrow(() -> BizCodeChecker.checkRoleCode("role_admin"));
        // 长度上界：api_ + 46 位 = 总长 50 合规
        assertDoesNotThrow(() -> BizCodeChecker.checkApiCode("api_a" + "0".repeat(45)));
    }

    @Test
    void missingPrefixRejected() {
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkApiCode("user_login"));
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkMenuCode("system_user"));
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkRoleCode("admin"));
        // 仅前缀，非前缀部分为空
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkApiCode("api_"));
    }

    @Test
    void wrongPrefixRejected() {
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkApiCode("menu_x"));
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkMenuCode("api_x"));
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkRoleCode("menu_x"));
    }

    @Test
    void uppercaseRejected() {
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkApiCode("api_UserLogin"));
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkMenuCode("menu_System"));
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkRoleCode("role_Admin"));
    }

    @Test
    void specialCharRejected() {
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkApiCode("api_user-login"));
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkMenuCode("menu_user@login"));
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkRoleCode("role_admin#1"));
    }

    @Test
    void overLengthRejected() {
        // 总长 51 超长
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkApiCode("api_a" + "0".repeat(46)));
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkMenuCode("menu_a" + "0".repeat(45)));
        assertThrows(ValidationException.class, () -> BizCodeChecker.checkRoleCode("role_a" + "0".repeat(45)));
    }

    @Test
    void blankSkipped() {
        // null/空串不校验：空值由调用方走自动生成分支
        assertDoesNotThrow(() -> BizCodeChecker.checkApiCode(null));
        assertDoesNotThrow(() -> BizCodeChecker.checkMenuCode(null));
        assertDoesNotThrow(() -> BizCodeChecker.checkRoleCode(null));
        assertDoesNotThrow(() -> BizCodeChecker.checkApiCode(""));
        assertDoesNotThrow(() -> BizCodeChecker.checkMenuCode(""));
        assertDoesNotThrow(() -> BizCodeChecker.checkRoleCode(""));
    }
}
