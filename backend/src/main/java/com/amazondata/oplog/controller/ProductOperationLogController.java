package com.amazondata.oplog.controller;

import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.Result;
import com.amazondata.oplog.dto.OperationLogPage;
import com.amazondata.oplog.dto.OperationOptions;
import com.amazondata.oplog.service.ProductOperationLogService;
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

import java.util.Map;

@Tag(name = "商品操作日志", description = "以 ASIN+国家 关联商品的操作记录")
@RestController
@RequestMapping("/api/product-operation-logs")
public class ProductOperationLogController {

    private final ProductOperationLogService service;

    public ProductOperationLogController(ProductOperationLogService service) {
        this.service = service;
    }

    @Operation(summary = "分页查询操作日志")
    @GetMapping
    public Result<OperationLogPage> page(@RequestParam(defaultValue = "1") int page,
                                         @RequestParam(name = "page_size", defaultValue = "50") int pageSize,
                                         @RequestParam(defaultValue = "") String search,
                                         @RequestParam(name = "tag_id", defaultValue = "") String tagId) {
        return Result.ok(service.page(page, pageSize, search, tagId));
    }

    @Operation(summary = "表单选项（操作类型、商品）")
    @GetMapping("/options")
    public Result<OperationOptions> options() {
        return Result.ok(service.options());
    }

    @Operation(summary = "新增操作日志")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping
    public Result<Map<String, Object>> create(@RequestBody Map<String, Object> payload) {
        return Result.ok(service.create(payload));
    }

    @Operation(summary = "更新操作日志")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PatchMapping("/{id}")
    public Result<Void> update(@PathVariable long id, @RequestBody Map<String, Object> payload) {
        service.update(id, payload);
        return Result.ok();
    }
}