package com.amazondata.order.controller;

import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.Result;
import com.amazondata.order.dto.OrderFilters;
import com.amazondata.order.dto.OrderHistory;
import com.amazondata.order.dto.OrderImportResult;
import com.amazondata.order.dto.OrderOverview;
import com.amazondata.order.dto.OrderPage;
import com.amazondata.order.dto.OrderPareto;
import com.amazondata.order.dto.WeekRatioSummary;
import com.amazondata.order.dto.WeekRatioTable;
import com.amazondata.order.service.OrderService;
import com.amazondata.order.service.WeekRatioService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "订单列表", description = "近 30 天订单视图、单商品订单趋势、xlsx 导入")
@RestController
@RequestMapping("/api/order-data")
public class OrderController {

    private final OrderService service;
    private final WeekRatioService weekRatioService;

    public OrderController(OrderService service, WeekRatioService weekRatioService) {
        this.service = service;
        this.weekRatioService = weekRatioService;
    }

    @Operation(summary = "订单列表（按最新订单日聚合 30 天）")
    @GetMapping
    public Result<OrderPage> page(@RequestParam(defaultValue = "1") int page,
                                  @RequestParam(name = "page_size", defaultValue = "50") int pageSize,
                                  @RequestParam(defaultValue = "") String operation,
                                  @RequestParam(defaultValue = "") String asin,
                                  @RequestParam(name = "country_name", defaultValue = "") String countryName) {
        return Result.ok(service.page(page, pageSize, operation, asin, countryName));
    }

    @Operation(summary = "运营 / 站点筛选项")
    @GetMapping("/filters")
    public Result<OrderFilters> filters() {
        return Result.ok(service.filters());
    }

    @Operation(summary = "单商品订单趋势")
    @GetMapping("/history")
    public Result<OrderHistory> history(@RequestParam(name = "asin_country", defaultValue = "") String asinCountry,
                                        @RequestParam(name = "start_date", defaultValue = "") String startDate,
                                        @RequestParam(name = "end_date", defaultValue = "") String endDate) {
        return Result.ok(service.history(asinCountry, startDate, endDate));
    }

    @Operation(summary = "数据概览：昨日订单量与近 30 天每日订单量")
    @GetMapping("/overview")
    public Result<OrderOverview> overview() {
        return Result.ok(service.overview());
    }

    @Operation(summary = "数据概览 · 产品帕累托：区间内各产品销售额降序 + 累计占比（带缓存，订单导入后失效）")
    @GetMapping("/pareto")
    public Result<OrderPareto> pareto(@RequestParam(name = "start_date", defaultValue = "") String startDate,
                                      @RequestParam(name = "end_date", defaultValue = "") String endDate) {
        return Result.ok(service.pareto(startDate, endDate));
    }

    @Operation(summary = "数据概览 · 周度环比：最近 4 周销量与 4 张实时环比卡片")
    @GetMapping("/week-ratio/summary")
    public Result<WeekRatioSummary> weekRatioSummary() {
        return Result.ok(weekRatioService.summary());
    }

    @Operation(summary = "数据概览 · 周度环比：增长/下降前十（读 amz_task_week_growth / amz_task_week_decline）")
    @GetMapping("/week-ratio/products")
    public Result<WeekRatioTable> weekRatioProducts(@RequestParam(defaultValue = "growth") String direction) {
        return Result.ok(weekRatioService.products(direction));
    }

    @Operation(summary = "导入订单 .xlsx")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping("/import")
    public Result<OrderImportResult> importExcel(@RequestPart("file") MultipartFile file) {
        return Result.ok(service.importExcel(file));
    }
}