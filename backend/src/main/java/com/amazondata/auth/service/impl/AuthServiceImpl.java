package com.amazondata.auth.service.impl;

import com.amazondata.auth.DataScope;
import com.amazondata.auth.LoginUser;
import com.amazondata.auth.MenuTree;
import com.amazondata.auth.PasswordHasher;
import com.amazondata.auth.Permissions;
import com.amazondata.auth.TokenService;
import com.amazondata.auth.dto.AuthSession;
import com.amazondata.auth.dto.DataScopeInfo;
import com.amazondata.auth.dto.LoginRequest;
import com.amazondata.auth.dto.UserProfile;
import com.amazondata.auth.mapper.AuthMapper;
import com.amazondata.auth.service.AuthService;
import com.amazondata.common.BizException;
import com.amazondata.common.RowValues;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AuthServiceImpl implements AuthService {

    private final AuthMapper mapper;
    private final TokenService tokenService;

    public AuthServiceImpl(AuthMapper mapper, TokenService tokenService) {
        this.mapper = mapper;
        this.tokenService = tokenService;
    }

    @Override
    public AuthSession login(LoginRequest request) {
        String username = request == null || request.username() == null ? "" : request.username().trim();
        String password = request == null || request.password() == null ? "" : request.password();
        if (username.isEmpty() || password.isEmpty()) {
            throw BizException.badRequest("请输入用户名和密码");
        }
        Map<String, Object> record = mapper.selectUserByUsername(username);
        if (record == null || !PasswordHasher.matches(password, RowValues.text(record.get("password")))) {
            throw BizException.unauthorized("用户名或密码错误");
        }
        if (RowValues.intValue(record.get("status"), 0) != 1) {
            throw BizException.forbidden("账号已停用，请联系管理员");
        }

        long userId = ((Number) record.get("id")).longValue();
        List<String> roles = roleNames(userId);
        Set<String> permissions = Permissions.ofRoles(roles);
        String token = tokenService.issue(userId, RowValues.text(record.get("username")));
        mapper.updateLastLogin(userId);

        LoginUser user = new LoginUser(userId, RowValues.text(record.get("username")),
                RowValues.text(record.get("real_name")), roles, permissions);
        return new AuthSession(token, tokenService.expiresAt(), toProfile(user));
    }

    @Override
    public UserProfile profile(long userId) {
        return toProfile(loadLoginUser(userId));
    }

    @Override
    public LoginUser loadLoginUser(long userId) {
        Map<String, Object> record = mapper.selectUserById(userId);
        if (record == null || RowValues.intValue(record.get("status"), 0) != 1) {
            throw BizException.unauthorized("登录状态已失效，请重新登录");
        }
        List<String> roles = roleNames(userId);
        return new LoginUser(userId, RowValues.text(record.get("username")),
                RowValues.text(record.get("real_name")), roles, Permissions.ofRoles(roles));
    }

    private UserProfile toProfile(LoginUser user) {
        String scope = DataScope.operationOf(user);
        DataScopeInfo dataScope = new DataScopeInfo(scope != null, scope, user.roles());
        List<Map<String, Object>> menus = menuTree(user.id(), user.roles());
        return new UserProfile(user.id(), user.username(), user.realName(),
                user.roles(), user.permissions(), menus, dataScope);
    }

    /** 管理员返回全部启用菜单；其余账号返回 sys_user_menu 中分配且启用的菜单。 */
    private List<Map<String, Object>> menuTree(long userId, List<String> roles) {
        List<Map<String, Object>> flat = roles.contains(Permissions.ROLE_ADMIN)
                ? mapper.selectAllEnabledMenus()
                : mapper.selectEnabledMenusByUserId(userId);
        return MenuTree.build(flat);
    }

    private List<String> roleNames(long userId) {
        List<String> names = new ArrayList<>();
        for (Map<String, Object> role : mapper.selectRolesByUserId(userId)) {
            String name = RowValues.text(role.get("role_name"));
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        return names;
    }
}