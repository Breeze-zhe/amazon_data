package com.amazondata.auth.dto;

import java.util.List;

/**
 * 当前登录用户的数据范围描述，前端据此提示「仅显示本人数据」。
 */
public record DataScopeInfo(boolean restricted, String operation, List<String> roles) {
}