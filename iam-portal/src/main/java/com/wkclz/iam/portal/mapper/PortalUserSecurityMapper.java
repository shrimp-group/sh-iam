package com.wkclz.iam.portal.mapper;

import com.wkclz.iam.common.entity.IamUserSecurity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 用户安全绑定 Mapper（MFA TOTP 绑定）。
 */
@Mapper
public interface PortalUserSecurityMapper {

    /**
     * 按用户编码与绑定类型查询未删除绑定。
     */
    IamUserSecurity selectByUserCodeAndType(@Param("userCode") String userCode,
                                            @Param("securityType") String securityType);

    /**
     * 插入绑定（不含 id，含创建/更新人）。
     */
    int insert(IamUserSecurity entity);

    /**
     * 按 id 更新绑定值（乐观锁）。
     */
    int updateValue(IamUserSecurity entity);

    /**
     * 按用户编码与绑定类型逻辑删除（写入删除时间戳与更新人）。
     */
    int deleteByUserCodeAndType(@Param("userCode") String userCode,
                                @Param("securityType") String securityType,
                                @Param("updateBy") String updateBy);
}
