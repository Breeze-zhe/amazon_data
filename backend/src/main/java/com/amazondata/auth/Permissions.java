package com.amazondata.auth;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 权限常量与「角色 → 权限」映射。
 *
 * <p>角色来自 amz_role，用户与角色的关系来自 amz_user_role；
 * 权限点在本类中按角色名映射，未识别的角色只拥有登录后的只读权限。</p>
 */
public final class Permissions {

    /** 业务数据写入：基本信息编辑、待办、库存导入、订单导入、商品操作日志 */
    public static final String BUSINESS_WRITE = "business:write";

    /** 基础设置读取：标签组下拉等，运营也需要（建标签时选组） */
    public static final String SETTINGS_READ = "settings:read";

    /** 基础设置写入：标签组、标签的增改停用 */
    public static final String SETTINGS_WRITE = "settings:write";

    /** 标签维护：运营可新增自己的标签，管理员管理全部 */
    public static final String TAG_WRITE = "tag:write";

    /** 用户管理：账号与角色分配 */
    public static final String USER_MANAGE = "user:manage";

    public static final String ROLE_ADMIN = "管理员";
    public static final String ROLE_OPERATOR = "运营";
    public static final String ROLE_READONLY = "只读";

    private static final Map<String, Set<String>> BY_ROLE = Map.of(
            ROLE_ADMIN, Set.of(BUSINESS_WRITE, SETTINGS_READ, SETTINGS_WRITE, TAG_WRITE, USER_MANAGE),
            ROLE_OPERATOR, Set.of(BUSINESS_WRITE, SETTINGS_READ, TAG_WRITE),
            ROLE_READONLY, Set.of()
    );

    private Permissions() {
    }

    public static Set<String> ofRoles(Collection<String> roles) {
        Set<String> result = new LinkedHashSet<>();
        if (roles == null) {
            return result;
        }
        for (String role : roles) {
            result.addAll(BY_ROLE.getOrDefault(role, Set.of()));
        }
        return result;
    }
}