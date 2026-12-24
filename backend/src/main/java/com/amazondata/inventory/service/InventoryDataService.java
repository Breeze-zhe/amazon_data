package com.amazondata.inventory.service;

import com.amazondata.inventory.dto.InventoryImportResult;
import com.amazondata.inventory.dto.InventoryPage;
import org.springframework.web.multipart.MultipartFile;

/**
 * 库存列表：分页查询与重点listing报告 CSV 多文件导入。
 */
public interface InventoryDataService {

    InventoryPage page(int page, int pageSize, String search, String importDate, String siteCode);

    InventoryImportResult importFiles(MultipartFile[] files);
}
