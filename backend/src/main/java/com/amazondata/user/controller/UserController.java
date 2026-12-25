package com.amazondata.user.controller;

import com.amazondata.auth.AuthInterceptor;
import com.amazondata.auth.LoginUser;
import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.Result;
import com.amazondata.user.dto.UserPage;
import com.amazondata.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@Tag(name = "用户管理", description = "账号 CRUD、角色分配（仅管理员）")
@RestController
@RequestMapping("/api")
@RequirePermission(Permissions.USER_MANAGE)
public class UserController {

    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @Operation(summary = "用户分页")
    @GetMapping("/users")
    public Result<UserPage> page(@RequestParam(defaultValue = "1") int page,
                                 @RequestParam(name = "page_size", defaultValue = "50") int pageSize,
                                 @RequestParam(defaultValue = "") String search) {
        return Result.ok(service.page(page, pageSize, search));
    }

    @Operation(summary = "新增用户")
    @PostMapping("/users")
    public Result<Map<String, Object>> create(@RequestBody Map<String, Object> payload) {
        return Result.ok(service.create(payload));
    }

    @Operation(summary = "编辑用户（可重置密码）")
    @PatchMapping("/users/{id}")
    public Result<Void> update(@PathVariable long id,
                               @RequestBody Map<String, Object> payload,
                               @RequestAttribute(AuthInterceptor.LOGIN_USER_ATTRIBUTE) LoginUser operator) {
        service.update(id, payload, operator.id());
        return Result.ok();
    }

    @Operation(summary = "停用用户")
    @DeleteMapping("/users/{id}")
    public Result<Map<String, Object>> deactivate(@PathVariable long id,
                                                  @RequestAttribute(AuthInterceptor.LOGIN_USER_ATTRIBUTE) LoginUser operator) {
        service.deactivate(id, operator.id());
        return Result.ok(Map.of("logical_delete", true));
    }

    @Operation(summary = "角色列表")
    @GetMapping("/roles")
    public Result<Map<String, List<Map<String, Object>>>> roles() {
        return Result.ok(Map.of("roles", service.roles()));
    }

    @Operation(summary = "菜单树（sys_menu，供用户分配菜单勾选）")
    @GetMapping("/menus")
    public Result<Map<String, List<Map<String, Object>>>> menus() {
        return Result.ok(Map.of("menus", service.menus()));
    }
}