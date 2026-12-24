package com.amazondata.adpush.service;

import com.amazondata.adpush.dto.AdPushImportResult;
import com.amazondata.adpush.dto.AdPushPage;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 广告监控：推广表文件夹导入与广告组维度列表。
 */
public interface AdProductPushService {

    AdPushPage page(int page, int pageSize, String search, String statDate, String country);

    /** 导入一个文件夹内的全部推广表文件。 */
    AdPushImportResult importFolder(List<MultipartFile> files);
}
