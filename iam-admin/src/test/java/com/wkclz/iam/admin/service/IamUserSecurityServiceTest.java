package com.wkclz.iam.admin.service;

import com.wkclz.core.exception.UserException;
import com.wkclz.iam.admin.mapper.IamUserSecurityMapper;
import com.wkclz.iam.common.entity.IamUserSecurity;
import com.wkclz.iam.portal.service.MfaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 管理员重置用户 MFA 绑定测试 — 未绑定抛异常、成功时删除绑定并清理会话验证标记。
 */
@ExtendWith(MockitoExtension.class)
class IamUserSecurityServiceTest {

    @Mock
    private IamUserSecurityMapper mapper;
    @Mock
    private MfaService mfaService;

    private IamUserSecurityService service;

    @BeforeEach
    void setUp() {
        service = new IamUserSecurityService();
        ReflectionTestUtils.setField(service, "mapper", mapper);
        ReflectionTestUtils.setField(service, "mfaService", mfaService);
    }

    @Test
    void notBoundThrows() {
        when(mapper.selectByUserCodeAndType("user_1", "TOTP")).thenReturn(null);

        UserException ex = assertThrows(UserException.class, () -> service.resetMfa("user_1"));
        assertEquals("用户未绑定TOTP", ex.getMessage());
        verify(mfaService, never()).clearVerifiedFlag(anyString());
        verify(mapper, never()).deleteByUserCodeAndType(anyString(), anyString());
    }

    @Test
    void resetSuccessDeletesBindingAndClearsFlag() {
        IamUserSecurity bound = new IamUserSecurity();
        bound.setId(1L);
        bound.setUserCode("user_1");
        when(mapper.selectByUserCodeAndType("user_1", "TOTP")).thenReturn(bound);

        service.resetMfa("user_1");

        verify(mapper).deleteByUserCodeAndType("user_1", "TOTP");
        verify(mfaService).clearVerifiedFlag("user_1");
    }

}
