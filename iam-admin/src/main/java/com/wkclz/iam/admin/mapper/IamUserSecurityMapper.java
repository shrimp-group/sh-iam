package com.wkclz.iam.admin.mapper;

import com.wkclz.iam.common.entity.IamUserSecurity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 管理员重置用户 MFA 绑定数据访问
 */
@Mapper
public interface IamUserSecurityMapper {

    IamUserSecurity selectByUserCodeAndType(@Param("userCode") String userCode, @Param("securityType") String securityType);

    int deleteByUserCodeAndType(@Param("userCode") String userCode, @Param("securityType") String securityType);

}
