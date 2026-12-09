package com.amazondata.auth.controller;

import com.amazondata.auth.AuthInterceptor;
import com.amazondata.auth.LoginUser;
import com.amazondata.auth.dto.AuthSession;
import com.amazondata.auth.dto.LoginRequest;
import com.amazondata.auth.dto.UserProfile;
import com.amazondata.auth.service.AuthService;
import com.amazondata.common.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "登录", description = "账号密码登录（amz_user / amz_role / amz_user_role）")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService service;

    public AuthController(AuthService service) {
        this.service = service;
    }

    @Operation(summary = "登录")
    @PostMapping("/login")
    public Result<AuthSession> login(@RequestBody LoginRequest request) {
        return Result.ok(service.login(request));
    }

    @Operation(summary = "当前登录用户")
    @GetMapping("/me")
    public Result<UserProfile> me(@RequestAttribute(AuthInterceptor.LOGIN_USER_ATTRIBUTE) LoginUser user) {
        return Result.ok(service.profile(user.id()));
    }

    /** 令牌是无状态的，退出只需前端丢弃；这里保留接口用于统一交互。 */
    @Operation(summary = "退出登录")
    @PostMapping("/logout")
    public Result<Map<String, Object>> logout() {
        return Result.ok(Map.of("message", "已退出登录"));
    }
}