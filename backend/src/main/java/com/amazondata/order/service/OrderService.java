package com.amazondata.order.service;

import com.amazondata.order.dto.OrderFilters;
import com.amazondata.order.dto.OrderHistory;
import com.amazondata.order.dto.OrderImportResult;
import com.amazondata.order.dto.OrderPage;
import org.springframework.web.multipart.MultipartFile;

public interface OrderService {

    OrderPage page(int page, int pageSize, String operation, String asin, String countryName);

    OrderFilters filters();

    OrderHistory history(String asinCountry, String startDate, String endDate);

    OrderImportResult importExcel(MultipartFile file);
}