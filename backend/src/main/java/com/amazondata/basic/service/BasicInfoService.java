package com.amazondata.basic.service;

import com.amazondata.basic.dto.BasicInfoPage;
import com.amazondata.basic.dto.RefreshResult;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface BasicInfoService {

    BasicInfoPage page(int page, int pageSize, String search, String operation, String metric);

    List<String> operations();

    /** 四个状态标签组及其标签，供列表渲染与编辑下拉使用。 */
    Map<String, Map<String, Object>> statusTags();

    /** 局部更新，返回更新后的整行数据。 */
    Map<String, Object> update(long id, Map<String, Object> payload);

    /** 从配置的 Excel 同步基本信息。 */
    RefreshResult refresh();

    /** 上传 Excel 导入：按 ASIN + 国家新增或更新，不淘汰文件外的既有记录。 */
    RefreshResult importExcel(MultipartFile file);
}