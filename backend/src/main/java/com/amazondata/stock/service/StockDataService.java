package com.amazondata.stock.service;

import com.amazondata.stock.dto.StockImportResult;
import com.amazondata.stock.dto.StockPage;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface StockDataService {

    StockPage page(int page, int pageSize, String search, String metric);

    /** 按 Seller SKU 查询全部库存历史。 */
    Map<String, Object> history(String sellerSku);

    StockImportResult importExcel(MultipartFile file);
}