package com.amazondata.adpush.service;

import com.amazondata.adpush.dto.AdGroupPage;
import com.amazondata.adpush.dto.AdMonitorDashboard;
import com.amazondata.adpush.dto.AdMonitorMeta;
import com.amazondata.adpush.dto.AdPushImportResult;
import com.amazondata.adpush.dto.AdPushPage;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 广告监控：推广表文件夹导入、产品（基本链接）维度看板与广告组明细。
 */
public interface AdProductPushService {

    AdPushPage page(int page, int pageSize, String search, String statDate, String country);

    /** 导入一个文件夹内的全部推广表文件。 */
    AdPushImportResult importFolder(List<MultipartFile> files);

    /** 筛选项元数据：有数据的周期范围、币种与广告组合（portfolio 列表按 currency 限定）。 */
    AdMonitorMeta meta(String currency);

    /** 产品（基本链接）维度广告看板：汇总 + 趋势 + 产品广告明细。 */
    AdMonitorDashboard dashboard(String mode, String start, String end, String currency,
                                 String portfolio, String search, int page, int pageSize);

    /** 单个产品（ASIN + 国家/地区）的广告组明细。 */
    AdGroupPage adGroups(String asin, String country, String site, String start, String end, String currency,
                         String portfolio, int page, int pageSize);
}
