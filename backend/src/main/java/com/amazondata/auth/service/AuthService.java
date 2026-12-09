package com.amazondata.auth.service;

import com.amazondata.auth.LoginUser;
import com.amazondata.auth.dto.AuthSession;
import com.amazondata.auth.dto.LoginRequest;
import com.amazondata.auth.dto.UserProfile;

public interface AuthService {

    AuthSession login(LoginRequest request);

    UserProfile profile(long userId);

    /** 每次请求按主键重新装载用户与角色，停用账号立即失效。 */
    LoginUser loadLoginUser(long userId);
}