package com.amazondata.shipment.service;

import com.amazondata.shipment.dto.ShipmentImportResult;
import com.amazondata.shipment.dto.ShipmentPage;
import org.springframework.web.multipart.MultipartFile;

public interface ShipmentOrderService {

    /** 发运单分页列表。 */
    ShipmentPage page(int page, int pageSize, String search, String status);

    /** 导入「sku 维度」文件（CSV / Excel），按 seller_sku + 账号简称 过滤后入库。 */
    ShipmentImportResult importExcel(MultipartFile file);
}
