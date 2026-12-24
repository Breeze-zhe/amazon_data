package com.amazondata.stock.controller;

import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.Result;
import com.amazondata.stock.dto.StockImportResult;
import com.amazondata.stock.dto.StockMatrix;
import com.amazondata.stock.dto.StockPage;
import com.amazondata.stock.service.StockDataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@Tag(name = "库存跟进", description = "最新备货日期的库存列表、SKU 历史、Excel 导入")
@RestController
@RequestMapping("/api/stock-data")
public class StockDataController {

    private final StockDataService service;

    public StockDataController(StockDataService service) {
        this.service = service;
    }

    @Operation(summary = "最新日期库存分页")
    @GetMapping
    public Result<StockPage> page(@RequestParam(defaultValue = "1") int page,
                                  @RequestParam(name = "page_size", defaultValue = "50") int pageSize,
                                  @RequestParam(defaultValue = "") String search,
                                  @RequestParam(defaultValue = "") String metric) {
        return Result.ok(service.page(page, pageSize, search, metric));
    }

    @Operation(summary = "按 Seller SKU 查询库存历史")
    @GetMapping("/history")
    public Result<Map<String, Object>> history(@RequestParam(name = "seller_sku", defaultValue = "") String sellerSku) {
        return Result.ok(service.history(sellerSku));
    }

    @Operation(summary = "备货看板：SKU × 最近 N 周的矩阵")
    @GetMapping("/matrix")
    public Result<StockMatrix> matrix(@RequestParam(defaultValue = "1") int page,
                                      @RequestParam(name = "page_size", defaultValue = "20") int pageSize,
                                      @RequestParam(defaultValue = "") String search,
                                      @RequestParam(defaultValue = "") String metric,
                                      @RequestParam(name = "weeks", defaultValue = "8") int weeks) {
        return Result.ok(service.matrix(page, pageSize, search, metric, weeks));
    }

    @Operation(summary = "导入库存 Excel")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping("/import")
    public Result<StockImportResult> importExcel(@RequestPart("file") MultipartFile file) {
        return Result.ok(service.importExcel(file));
    }
}