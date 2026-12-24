package com.amazondata.adpush.controller;

import com.amazondata.adpush.dto.AdGroupPage;
import com.amazondata.adpush.dto.AdMonitorDashboard;
import com.amazondata.adpush.dto.AdMonitorMeta;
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

@Tag(name = "广告监控", description = "商品推广表文件夹导入、产品（基本链接）维度广告看板、广告组明细")
@RestController
@RequestMapping("/api/ad-product-push")
public class AdProductPushController {

    private final AdProductPushService service;

    public AdProductPushController(AdProductPushService service) {
        this.service = service;
    }

    @Operation(summary = "广告监控分页列表（广告组原始粒度）")
    @GetMapping
    public Result<AdPushPage> page(@RequestParam(defaultValue = "1") int page,
                                   @RequestParam(name = "page_size", defaultValue = "20") int pageSize,
                                   @RequestParam(defaultValue = "") String search,
                                   @RequestParam(name = "stat_date", defaultValue = "") String statDate,
                                   @RequestParam(defaultValue = "") String country) {
        return Result.ok(service.page(page, pageSize, search, statDate, country));
    }

    @Operation(summary = "广告监控筛选项元数据（周期范围、币种、广告组合；广告组合可按币种过滤）")
    @GetMapping("/meta")
    public Result<AdMonitorMeta> meta(@RequestParam(defaultValue = "") String currency) {
        return Result.ok(service.meta(currency));
    }

    @Operation(summary = "广告监控看板（产品/基本链接维度汇总 + 趋势 + 产品广告明细）")
    @GetMapping("/dashboard")
    public Result<AdMonitorDashboard> dashboard(@RequestParam(defaultValue = "week") String mode,
                                                @RequestParam(defaultValue = "") String start,
                                                @RequestParam(defaultValue = "") String end,
                                                @RequestParam(defaultValue = "") String currency,
                                                @RequestParam(defaultValue = "") String portfolio,
                                                @RequestParam(defaultValue = "") String search,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(name = "page_size", defaultValue = "20") int pageSize) {
        return Result.ok(service.dashboard(mode, start, end, currency, portfolio, search, page, pageSize));
    }

    @Operation(summary = "单个基本链接（ASIN + 站点账号 + 国家/地区）的广告组明细")
    @GetMapping("/ad-groups")
    public Result<AdGroupPage> adGroups(@RequestParam String asin,
                                        @RequestParam String country,
                                        @RequestParam(defaultValue = "") String site,
                                        @RequestParam(defaultValue = "") String start,
                                        @RequestParam(defaultValue = "") String end,
                                        @RequestParam(defaultValue = "") String currency,
                                        @RequestParam(defaultValue = "") String portfolio,
                                        @RequestParam(defaultValue = "1") int page,
                                        @RequestParam(name = "page_size", defaultValue = "20") int pageSize) {
        return Result.ok(service.adGroups(asin, country, site, start, end, currency, portfolio, page, pageSize));
    }

    @Operation(summary = "导入推广表文件夹（多个 xlsx/xls）")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping("/import")
    public Result<AdPushImportResult> importFolder(@RequestParam("files") List<MultipartFile> files) {
        return Result.ok(service.importFolder(files));
    }
}
