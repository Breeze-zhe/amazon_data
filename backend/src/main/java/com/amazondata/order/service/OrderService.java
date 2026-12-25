package com.amazondata.order.service;

import com.amazondata.order.dto.OrderFilters;
import com.amazondata.order.dto.OrderHistory;
import com.amazondata.order.dto.OrderImportResult;
import com.amazondata.order.dto.OrderOverview;
import com.amazondata.order.dto.OrderPage;
import com.amazondata.order.dto.OrderPareto;
import org.springframework.web.multipart.MultipartFile;

public interface OrderService {

    OrderPage page(int page, int pageSize, String operation, String asin, String countryName);

    OrderFilters filters();

    OrderHistory history(String asinCountry, String startDate, String endDate);

    /** 数据概览：昨日订单量 + 最近 30 天每日订单量。 */
    OrderOverview overview();

    /** 数据概览 · 产品帕累托：区间内各产品销售额降序 + 累计占比（带内存缓存，订单导入后失效）。 */
    OrderPareto pareto(String startDate, String endDate);

    OrderImportResult importExcel(MultipartFile file);
}