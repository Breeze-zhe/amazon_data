package com.amazondata.product.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class ProductQuery {

    @Min(1)
    private long page = 1;

    @Min(1)
    @Max(200)
    private long size = 10;

    /** 模糊匹配 ASIN / 标题 / 品牌 */
    private String keyword;

    private String category;

    private BigDecimal minPrice;

    private BigDecimal maxPrice;

    /** price | rating | reviewCount | bsr | createdAt */
    private String sortField = "createdAt";

    /** asc | desc */
    private String sortOrder = "desc";
}
