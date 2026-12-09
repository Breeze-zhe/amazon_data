package com.amazondata.daydata.service;

import com.amazondata.daydata.dto.DayDataPage;
import com.amazondata.daydata.dto.DayTrend;

public interface DayDataService {

    DayDataPage page(int page, int pageSize, String search, String operation, String date, String metric);

    /** 详情弹窗里的近 7 天趋势，同样受数据范围限制。 */
    DayTrend trend(long dataId, String endDate);
}