package com.amazondata.inventory.controller;

import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.Result;
import com.amazondata.inventory.dto.InventoryAnalysis;
import com.amazondata.inventory.dto.InventoryForecast;
import com.amazondata.inventory.dto.InventoryIgnoreRequest;
import com.amazondata.inventory.dto.InventoryImportResult;
import com.amazondata.inventory.dto.InventoryKpi;
import com.amazondata.inventory.dto.InventoryPage;
import com.amazondata.inventory.service.InventoryAnalysisService;
import com.amazondata.inventory.service.InventoryDataService;
import com.amazondata.inventory.service.InventoryKpiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "库存列表", description = "库存列表分页查询、重点listing报告CSV多文件导入、库存分析（断货预测）")
@RestController
@RequestMapping("/api/inventory-data")
public class InventoryDataController {

    private final InventoryDataService service;
    private final InventoryAnalysisService analysisService;
    private final InventoryKpiService kpiService;

    public InventoryDataController(InventoryDataService service, InventoryAnalysisService analysisService,
                                   InventoryKpiService kpiService) {
        this.service = service;
        this.analysisService = analysisService;
        this.kpiService = kpiService;
    }

    @Operation(summary = "库存基础概览 · 运营维度核心库存 KPI（按运营分组，支持运营筛选与数据权限）")
    @GetMapping("/kpi/by-operation")
    public Result<InventoryKpi> kpiByOperation(@RequestParam(defaultValue = "") String operation) {
        return Result.ok(kpiService.byOperation(operation));
    }

    @Operation(summary = "库存基础概览 · 区域维度核心库存 KPI（按区域分组，支持运营筛选与数据权限）")
    @GetMapping("/kpi/by-region")
    public Result<InventoryKpi> kpiByRegion(@RequestParam(defaultValue = "") String operation) {
        return Result.ok(kpiService.byRegion(operation));
    }

    @Operation(summary = "库存分析（断货预测）")
    @GetMapping("/analysis")
    public Result<InventoryAnalysis> analysis(@RequestParam(defaultValue = "") String category,
                                              @RequestParam(defaultValue = "") String search,
                                              @RequestParam(defaultValue = "false") boolean ignored) {
        return Result.ok(analysisService.analysis(category, search, ignored));
    }

    @Operation(summary = "库存预测（点击查看预测）")
    @GetMapping("/analysis/forecast")
    public Result<InventoryForecast> forecast(@RequestParam(name = "seller_sku_site") String sellerSkuSite,
                                              @RequestParam(name = "monthly_sales", required = false) Integer monthlySales,
                                              @RequestParam(name = "days", required = false) Integer days,
                                              @RequestParam(name = "tests", required = false) String tests) {
        return Result.ok(analysisService.forecast(sellerSkuSite, monthlySales, days, tests));
    }

    @Operation(summary = "忽略 / 取消忽略 SKU")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping("/analysis/ignore")
    public Result<Boolean> ignore(@RequestBody InventoryIgnoreRequest request) {
        analysisService.setIgnored(request.sellerSkuSite(), Boolean.TRUE.equals(request.ignored()));
        return Result.ok(true);
    }

    @Operation(summary = "库存列表分页")
    @GetMapping
    public Result<InventoryPage> page(@RequestParam(defaultValue = "1") int page,
                                      @RequestParam(name = "page_size", defaultValue = "20") int pageSize,
                                      @RequestParam(defaultValue = "") String search,
                                      @RequestParam(name = "import_date", defaultValue = "") String importDate,
                                      @RequestParam(name = "site_code", defaultValue = "") String siteCode) {
        return Result.ok(service.page(page, pageSize, search, importDate, siteCode));
    }

    @Operation(summary = "导入库存列表文件（支持多个 csv/xlsx 一起上传）")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping("/import")
    public Result<InventoryImportResult> importFiles(@RequestPart("files") MultipartFile[] files) {
        return Result.ok(service.importFiles(files));
    }
}
