package com.wkclz.iam.admin.service;

import com.wkclz.core.enums.ResultCode;
import com.wkclz.core.exception.UserException;
import com.wkclz.core.exception.ValidationException;
import com.wkclz.iam.admin.mapper.IamRoleMapper;
import com.wkclz.iam.common.dto.IamRoleDto;
import com.wkclz.iam.common.entity.IamRole;
import com.wkclz.iam.session.event.PermissionChangeEvent;
import com.wkclz.mybatis.service.BaseService;
import com.wkclz.redis.helper.RedisIdGenerator;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Description Create by sh-generator
 * @author shrimp
 * @table iam_role (角色) 单表服务类，代码重新生成不覆盖. 只建议完成单表的逻辑，或主表为 iam_role 的逻辑. 其他逻辑放 custom 中
 */

@Service
public class IamRoleService extends BaseService<IamRole, IamRoleMapper> {

    private static final Logger log = LoggerFactory.getLogger(IamRoleService.class);


    @Autowired
    private RedisIdGenerator redisIdGenerator;

    @Autowired
    private ApplicationEventPublisher eventPublisher;


    public List<IamRoleDto> roleList(IamRole entity) {
        return mapper.getAppRoleList(entity.getAppCode());
    }

    public List<IamRoleDto> roleTree(IamRole entity) {
        // 查询所有角色
        List<IamRoleDto> roles = mapper.getAppRole4Tree(entity.getAppCode());
        // 构建角色树
        return buildRoleTree(roles);
    }

    private List<IamRoleDto> buildRoleTree(List<IamRoleDto> roles) {
        List<IamRoleDto> tree = new ArrayList<>();
        Map<String, IamRoleDto> roleMap = roles.stream()
                .collect(Collectors.toMap(IamRoleDto::getRoleCode, t -> t, (v1, v2) -> v1, LinkedHashMap::new));

        for (IamRoleDto roleDto : roleMap.values()) {
            String parentCode = roleDto.getParentCode();
            // 如果是顶级角色（父编码为"0"），直接放入tree
            if ("0".equals(parentCode)) {
                tree.add(roleDto);
            } else {
                // 否则，放入父角色的children列表
                IamRoleDto parentNode = roleMap.get(parentCode);
                if (parentNode != null) {
                    List<IamRoleDto> children = parentNode.getChildren();
                    if (children == null) {
                        children = new ArrayList<>();
                        parentNode.setChildren(children);
                    }
                    parentNode.getChildren().add(roleDto);
                }
            }
        }
        return tree;
    }


    @Transactional(rollbackFor = Exception.class)
    public IamRole create(IamRole entity) {
        log.info("创建角色, entity={}", entity);
        // 用户指定编码时校验格式
        if (StringUtils.isNotBlank(entity.getRoleCode())) {
            BizCodeChecker.checkRoleCode(entity.getRoleCode());
        }
        if (StringUtils.isBlank(entity.getRoleCode())) {
            entity.setRoleCode(redisIdGenerator.generateBase32IdWithPrefix("role_"));
        }
        duplicateCheck(entity);
        mapper.insert(entity);
        publishAppChanged(entity.getAppCode());
        return entity;
    }

    @Transactional(rollbackFor = Exception.class)
    public IamRole update(IamRole entity) {
        log.info("更新角色, entity={}", entity);
        duplicateCheck(entity);
        IamRole oldEntity = selectById(entity.getId());
        if (oldEntity == null) {
            throw ValidationException.of(ResultCode.RECORD_NOT_EXIST);
        }
        // 编码不可维护
        entity.setRoleCode(null);
        IamRole.copyIfNotNull(entity, oldEntity);
        updateByIdSelective(oldEntity);
        publishAppChanged(oldEntity.getAppCode());
        return oldEntity;
    }

    @Transactional(rollbackFor = Exception.class)
    public IamRole save(IamRole entity) {
        return entity.getId() == null ? create(entity) : update(entity);
    }

    @Transactional(rollbackFor = Exception.class)
    public IamRole remove(IamRole entity) {
        IamRole oldEntity = selectById(entity.getId());
        if (oldEntity == null) {
            throw ValidationException.of(ResultCode.RECORD_NOT_EXIST);
        }
        // 检查角色下是否有子角色
        IamRole param = new IamRole();
        param.setParentCode(oldEntity.getRoleCode());
        long childrenRoleCount = selectCountByEntity(param);
        if (childrenRoleCount > 0) {
            throw ValidationException.of("请先删除子角色");
        }
        log.info("删除角色, roleCode={}, roleName={}", oldEntity.getRoleCode(), oldEntity.getRoleName());
        deleteById(oldEntity);
        publishAppChanged(oldEntity.getAppCode());
        return oldEntity;
    }

    /**
     * 发布应用静态资源变更事件（appCode 为空跳过）
     */
    private void publishAppChanged(String appCode) {
        if (appCode == null || appCode.isEmpty()) {
            log.warn("appCode 为空，跳过权限变更发布");
            return;
        }
        eventPublisher.publishEvent(PermissionChangeEvent.appChanged(appCode));
        log.info("已发布权限变更事件: type=APP_STATIC, key={}", appCode);
    }

    private void duplicateCheck(IamRole entity) {
        // 唯一条件为空，直接通过
        if (StringUtils.isBlank(entity.getRoleCode())) {
            return;
        }

        // 唯一条件不为空，请设置唯一条件
        IamRole param = new IamRole();
        // 唯一条件：roleCode + appCode
        param.setRoleCode(entity.getRoleCode());
        param = selectOneByEntity(param);
        if (param == null) {
            return;
        }
        if (param.getId().equals(entity.getId())) {
            return;
        }
        // 查到有值，为新增或 id 不一样场景，为数据重复
        throw UserException.of(ResultCode.RECORD_DUPLICATE);
    }

}

