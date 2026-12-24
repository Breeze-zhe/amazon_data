package com.amazondata.stock.service;

import com.amazondata.stock.dto.StockImportResult;
import com.amazondata.stock.dto.StockMatrix;
import com.amazondata.stock.dto.StockPage;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface StockDataService {

    StockPage page(int page, int pageSize, String search, String metric);

    /** 按 Seller SKU 查询全部库存历史。 */
    Map<String, Object> history(String sellerSku);

    /** 备货看板：SKU × 最近 N 周的矩阵视图。 */
    StockMatrix matrix(int page, int pageSize, String search, String metric, int weekLimit);

    StockImportResult importExcel(MultipartFile file);
}