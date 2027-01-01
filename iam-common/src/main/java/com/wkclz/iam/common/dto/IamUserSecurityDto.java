package com.wkclz.iam.common.dto;

import com.wkclz.iam.common.entity.IamUserSecurity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * Description Create by sh-generator
 * @author shrimp
 * @table IamUserSecurity (用户安全绑定) 数据库实例扩展，代码重新生成不覆盖
 */

@Data
@EqualsAndHashCode(callSuper = false)
public class IamUserSecurityDto extends IamUserSecurity {




    /**
     * entity 转 Dto
     * @param source
     * @return
     */
    public static IamUserSecurityDto copy(IamUserSecurity source) {
        IamUserSecurityDto target = new IamUserSecurityDto();
        IamUserSecurity.copy(source, target);
        return target;
    }
}
