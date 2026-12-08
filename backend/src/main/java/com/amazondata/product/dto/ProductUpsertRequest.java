package com.amazondata.product.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class ProductUpsertRequest {

    @NotBlank(message = "ASIN 不能为空")
    @Pattern(regexp = "^[A-Z0-9]{10}$", message = "ASIN 必须是 10 位大写字母或数字")
    private String asin;

    @NotBlank(message = "商品标题不能为空")
    @Size(max = 500, message = "商品标题不能超过 500 字")
    private String title;

    @Size(max = 100, message = "品牌名不能超过 100 字")
    private String brand;

    @Size(max = 100, message = "类目名不能超过 100 字")
    private String category;

    @DecimalMin(value = "0", message = "价格不能为负")
    private BigDecimal price;

    @DecimalMin(value = "0", message = "评分不能为负")
    @DecimalMax(value = "5", message = "评分不能超过 5")
    private BigDecimal rating;

    @Min(value = 0, message = "评论数不能为负")
    private Integer reviewCount;

    @Size(max = 200, message = "卖家名不能超过 200 字")
    private String seller;

    @Min(value = 1, message = "BSR 排名必须大于 0")
    private Integer bsr;
}
