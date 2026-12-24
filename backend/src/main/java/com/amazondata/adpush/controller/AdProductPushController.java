package com.amazondata.adpush.controller;

import com.amazondata.adpush.dto.AdPushImportResult;
import com.amazondata.adpush.dto.AdPushPage;
import com.amazondata.adpush.service.AdProductPushService;
import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "广告监控", description = "商品推广表文件夹导入、广告组维度列表")
@RestController
@RequestMapping("/api/ad-product-push")
public class AdProductPushController {

    private final AdProductPushService service;

    public AdProductPushController(AdProductPushService service) {
        this.service = service;
    }

    @Operation(summary = "广告监控分页列表")
    @GetMapping
    public Result<AdPushPage> page(@RequestParam(defaultValue = "1") int page,
                                   @RequestParam(name = "page_size", defaultValue = "20") int pageSize,
                                   @RequestParam(defaultValue = "") String search,
                                   @RequestParam(name = "stat_date", defaultValue = "") String statDate,
                                   @RequestParam(defaultValue = "") String country) {
        return Result.ok(service.page(page, pageSize, search, statDate, country));
    }

    @Operation(summary = "导入推广表文件夹（多个 xlsx/xls）")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping("/import")
    public Result<AdPushImportResult> importFolder(@RequestParam("files") List<MultipartFile> files) {
        return Result.ok(service.importFolder(files));
    }
}
