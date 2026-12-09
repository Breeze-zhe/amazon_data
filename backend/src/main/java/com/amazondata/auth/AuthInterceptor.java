package com.amazondata.auth;

import com.amazondata.auth.service.AuthService;
import com.amazondata.common.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 鉴权拦截器：
 * <ol>
 *   <li>校验 Authorization: Bearer 令牌，失败返回 code=401；</li>
 *   <li>每次请求重新加载用户与角色，账号被停用后立即失效；</li>
 *   <li>按 @RequirePermission 校验权限点，失败返回 code=403。</li>
 * </ol>
 * HTTP 状态保持 200，业务结果放在 Result.code，与项目其他接口一致。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String LOGIN_USER_ATTRIBUTE = "loginUser";

    private final AuthService authService;
    private final TokenService tokenService;
    private final ObjectMapper objectMapper;

    public AuthInterceptor(AuthService authService, TokenService tokenService, ObjectMapper objectMapper) {
        this.authService = authService;
        this.tokenService = tokenService;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String token = bearerToken(request);
        var payload = tokenService.parse(token);
        if (payload.isEmpty()) {
            write(response, Result.fail(401, "请先登录"));
            return false;
        }

        LoginUser user;
        try {
            user = authService.loadLoginUser(payload.get().uid());
        } catch (RuntimeException ex) {
            write(response, Result.fail(401, ex.getMessage()));
            return false;
        }
        request.setAttribute(LOGIN_USER_ATTRIBUTE, user);

        if (handler instanceof HandlerMethod handlerMethod) {
            RequirePermission required = handlerMethod.getMethodAnnotation(RequirePermission.class);
            if (required == null) {
                required = handlerMethod.getBeanType().getAnnotation(RequirePermission.class);
            }
            if (required != null && !user.can(required.value())) {
                write(response, Result.fail(403, "当前账号没有该操作权限"));
                return false;
            }
        }
        return true;
    }

    private String bearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return header.substring(7).trim();
        }
        return null;
    }

    private void write(HttpServletResponse response, Result<?> result) {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        try {
            response.getWriter().write(objectMapper.writeValueAsString(result));
        } catch (IOException ex) {
            throw new IllegalStateException("写入鉴权响应失败", ex);
        }
    }
}