package com.amazondata.settings.controller;

import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.Result;
import com.amazondata.settings.dto.SettingsPage;
import com.amazondata.settings.service.TagSettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "基础设置", description = "标签组与标签的配置（停用为逻辑删除，不物理删除）")
@RestController
@RequestMapping("/api/settings")
public class TagSettingsController {

    private final TagSettingsService service;

    public TagSettingsController(TagSettingsService service) {
        this.service = service;
    }

    @Operation(summary = "标签组分页")
    @RequirePermission(Permissions.SETTINGS_READ)
    @GetMapping("/tag-groups")
    public Result<SettingsPage> groups(@RequestParam(defaultValue = "1") int page,
                                       @RequestParam(name = "page_size", defaultValue = "50") int pageSize,
                                       @RequestParam(defaultValue = "") String search) {
        return Result.ok(service.groups(page, pageSize, search));
    }

    @Operation(summary = "新增标签组")
    @RequirePermission(Permissions.SETTINGS_WRITE)
    @PostMapping("/tag-groups")
    public Result<Map<String, Object>> createGroup(@RequestBody Map<String, Object> payload) {
        return Result.ok(Map.of("id", service.createGroup(payload)));
    }

    @Operation(summary = "更新标签组")
    @RequirePermission(Permissions.SETTINGS_WRITE)
    @PatchMapping("/tag-groups/{id}")
    public Result<Void> updateGroup(@PathVariable long id, @RequestBody Map<String, Object> payload) {
        service.updateGroup(id, payload);
        return Result.ok();
    }

    @Operation(summary = "停用标签组")
    @RequirePermission(Permissions.SETTINGS_WRITE)
    @DeleteMapping("/tag-groups/{id}")
    public Result<Map<String, Object>> deactivateGroup(@PathVariable long id) {
        service.deactivateGroup(id);
        return Result.ok(Map.of("logical_delete", true));
    }

    @Operation(summary = "标签分页")
    @RequirePermission(Permissions.TAG_WRITE)
    @GetMapping("/tags")
    public Result<SettingsPage> tags(@RequestParam(defaultValue = "1") int page,
                                     @RequestParam(name = "page_size", defaultValue = "50") int pageSize,
                                     @RequestParam(defaultValue = "") String search) {
        return Result.ok(service.tags(page, pageSize, search));
    }

    @Operation(summary = "新增标签")
    @RequirePermission(Permissions.TAG_WRITE)
    @PostMapping("/tags")
    public Result<Map<String, Object>> createTag(@RequestBody Map<String, Object> payload) {
        return Result.ok(Map.of("id", service.createTag(payload)));
    }

    @Operation(summary = "更新标签")
    @RequirePermission(Permissions.TAG_WRITE)
    @PatchMapping("/tags/{id}")
    public Result<Void> updateTag(@PathVariable long id, @RequestBody Map<String, Object> payload) {
        service.updateTag(id, payload);
        return Result.ok();
    }

    @Operation(summary = "停用标签")
    @RequirePermission(Permissions.TAG_WRITE)
    @DeleteMapping("/tags/{id}")
    public Result<Map<String, Object>> deactivateTag(@PathVariable long id) {
        service.deactivateTag(id);
        return Result.ok(Map.of("logical_delete", true));
    }
}