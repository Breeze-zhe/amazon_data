package com.amazondata.basic.controller;

import com.amazondata.basic.dto.BasicInfoPage;
import com.amazondata.basic.dto.RefreshResult;
import com.amazondata.basic.service.BasicInfoService;
import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@Tag(name = "基本信息", description = "亚马逊产品链接主表：分页、状态标签、运营筛选、编辑、Excel 同步")
@RestController
@RequestMapping("/api/basic-info")
public class BasicInfoController {

    private final BasicInfoService service;

    public BasicInfoController(BasicInfoService service) {
        this.service = service;
    }

    @Operation(summary = "分页查询基本信息")
    @GetMapping
    public Result<BasicInfoPage> page(@RequestParam(defaultValue = "1") int page,
                                      @RequestParam(name = "page_size", defaultValue = "50") int pageSize,
                                      @RequestParam(defaultValue = "") String search,
                                      @RequestParam(defaultValue = "") String operation,
                                      @RequestParam(defaultValue = "") String metric) {
        return Result.ok(service.page(page, pageSize, search, operation, metric));
    }

    @Operation(summary = "状态标签组（产品/库存/广告/促销状态）")
    @GetMapping("/status-tags")
    public Result<Map<String, Map<String, Object>>> statusTags() {
        return Result.ok(service.statusTags());
    }

    @Operation(summary = "运营选项")
    @GetMapping("/operations")
    public Result<Map<String, List<String>>> operations() {
        return Result.ok(Map.of("operations", service.operations()));
    }

    @Operation(summary = "局部更新基本信息")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PatchMapping("/{id}")
    public Result<Map<String, Object>> update(@PathVariable long id, @RequestBody Map<String, Object> payload) {
        return Result.ok(service.update(id, payload));
    }

    @Operation(summary = "从 Excel 同步基本信息")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping("/refresh")
    public Result<RefreshResult> refresh() {
        return Result.ok(service.refresh());
    }
}