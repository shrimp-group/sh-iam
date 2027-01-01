package com.wkclz.iam.admin.service;

import com.wkclz.core.exception.UserException;
import com.wkclz.iam.admin.mapper.IamUserSecurityMapper;
import com.wkclz.iam.common.entity.IamUserSecurity;
import com.wkclz.iam.common.enums.SecurityType;
import com.wkclz.iam.portal.service.MfaService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 用户安全绑定服务
 */
@Slf4j
@Service
public class IamUserSecurityService {

    @Resource
    private IamUserSecurityMapper mapper;
    @Resource
    private MfaService mfaService;

    /**
     * 管理员重置用户 MFA 绑定：逻辑删除 TOTP 绑定并清理该用户全部活跃会话的验证标记。
     */
    public void resetMfa(String userCode) {
        log.info("管理员重置用户 MFA 绑定: userCode={}", userCode);
        IamUserSecurity bound = mapper.selectByUserCodeAndType(userCode, SecurityType.TOTP.name());
        if (bound == null) {
            throw UserException.of("用户未绑定TOTP");
        }
        mapper.deleteByUserCodeAndType(userCode, SecurityType.TOTP.name());
        mfaService.clearVerifiedFlag(userCode);
        log.info("管理员重置用户 MFA 绑定成功: userCode={}", userCode);
    }

}
