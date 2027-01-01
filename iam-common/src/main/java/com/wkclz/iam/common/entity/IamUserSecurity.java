package com.wkclz.iam.common.entity;

import com.wkclz.core.base.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;




/**
 * Description Create by sh-generator
 * @author shrimp
 * @table iam_user_security (用户安全绑定) 重新生成代码会覆盖
 */

@Data
@EqualsAndHashCode(callSuper = false)
public class IamUserSecurity extends BaseEntity {

    /**
     * 用户编码
     */
    @Schema(description = "用户编码")
    private String userCode;

    /**
     * 安全绑定类型：SecurityType 枚举名(TOTP)
     */
    @Schema(description = "安全绑定类型：SecurityType 枚举名(TOTP)")
    private String securityType;

    /**
     * 绑定值：TOTP 存 Base32 密钥
     */
    @Schema(description = "绑定值：TOTP 存 Base32 密钥")
    private String securityValue;


    public static IamUserSecurity copy(IamUserSecurity source, IamUserSecurity target) {
        if (target == null ) { target = new IamUserSecurity();}
        if (source == null) { return target; }
        target.setId(source.getId());
        target.setUserCode(source.getUserCode());
        target.setSecurityType(source.getSecurityType());
        target.setSecurityValue(source.getSecurityValue());
        target.setSort(source.getSort());
        target.setCreateTime(source.getCreateTime());
        target.setCreateBy(source.getCreateBy());
        target.setUpdateTime(source.getUpdateTime());
        target.setUpdateBy(source.getUpdateBy());
        target.setRemark(source.getRemark());
        target.setVersion(source.getVersion());
        return target;
    }

    public static IamUserSecurity copyIfNotNull(IamUserSecurity source, IamUserSecurity target) {
        if (target == null ) { target = new IamUserSecurity();}
        if (source == null) { return target; }
        if (source.getId() != null) { target.setId(source.getId()); }
        if (source.getUserCode() != null) { target.setUserCode(source.getUserCode()); }
        if (source.getSecurityType() != null) { target.setSecurityType(source.getSecurityType()); }
        if (source.getSecurityValue() != null) { target.setSecurityValue(source.getSecurityValue()); }
        if (source.getSort() != null) { target.setSort(source.getSort()); }
        if (source.getCreateTime() != null) { target.setCreateTime(source.getCreateTime()); }
        if (source.getCreateBy() != null) { target.setCreateBy(source.getCreateBy()); }
        if (source.getUpdateTime() != null) { target.setUpdateTime(source.getUpdateTime()); }
        if (source.getUpdateBy() != null) { target.setUpdateBy(source.getUpdateBy()); }
        if (source.getRemark() != null) { target.setRemark(source.getRemark()); }
        if (source.getVersion() != null) { target.setVersion(source.getVersion()); }
        return target;
    }

}
