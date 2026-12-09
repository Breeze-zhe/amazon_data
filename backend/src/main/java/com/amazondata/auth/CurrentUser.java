package com.amazondata.auth;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * 从当前请求取登录用户与数据范围，避免每个 controller 都显式透传。
 * 登录信息由 AuthInterceptor 写入请求属性。
 */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static LoginUser get() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        Object value = attributes.getAttribute(AuthInterceptor.LOGIN_USER_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return value instanceof LoginUser user ? user : null;
    }

    /** 数据权限范围；null 表示不限制。 */
    public static String operationScope() {
        return DataScope.operationOf(get());
    }
}