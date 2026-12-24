package com.amazondata.shipment.controller;

import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.Result;
import com.amazondata.shipment.dto.ShipmentImportResult;
import com.amazondata.shipment.dto.ShipmentPage;
import com.amazondata.shipment.service.ShipmentOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "发运单信息", description = "发运单分页列表、汇总指标、sku维度文件导入")
@RestController
@RequestMapping("/api/shipment-orders")
public class ShipmentOrderController {

    private final ShipmentOrderService service;

    public ShipmentOrderController(ShipmentOrderService service) {
        this.service = service;
    }

    @Operation(summary = "发运单分页列表")
    @GetMapping
    public Result<ShipmentPage> page(@RequestParam(defaultValue = "1") int page,
                                     @RequestParam(name = "page_size", defaultValue = "20") int pageSize,
                                     @RequestParam(defaultValue = "") String search,
                                     @RequestParam(defaultValue = "") String status) {
        return Result.ok(service.page(page, pageSize, search, status));
    }

    @Operation(summary = "导入 sku 维度文件（csv/xlsx）")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping("/import")
    public Result<ShipmentImportResult> importExcel(@RequestPart("file") MultipartFile file) {
        return Result.ok(service.importExcel(file));
    }
}
