package com.amazondata.auth;

import java.util.List;

/**
 * 数据权限：运营角色只能看到 amazon_data.operation 等于其登录用户名的数据；
 * 管理员与只读角色不受限（与需求约定一致）。
 */
public final class DataScope {

    private DataScope() {
    }

    /**
     * @return 需要限制的 operation 值；返回 null 表示不限制
     */
    public static String operationOf(LoginUser user) {
        if (user == null) {
            return null;
        }
        List<String> roles = user.roles();
        if (roles.contains(Permissions.ROLE_ADMIN)) {
            return null;
        }
        if (roles.contains(Permissions.ROLE_OPERATOR)) {
            return user.username();
        }
        return null;
    }
}