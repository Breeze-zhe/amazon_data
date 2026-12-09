package com.amazondata.auth;

import java.util.List;
import java.util.Set;

/**
 * 当前登录用户：角色名称与计算后的权限集合。
 */
public record LoginUser(long id, String username, String realName,
                        List<String> roles, Set<String> permissions) {

    public boolean can(String permission) {
        return permission != null && permissions.contains(permission);
    }
}