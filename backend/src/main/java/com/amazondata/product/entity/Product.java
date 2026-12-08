package com.amazondata.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 商品主数据。created_at / updated_at 由数据库默认值与 ON UPDATE 维护。
 */
@Data
@TableName("amz_product")
public class Product {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String asin;

    private String title;

    private String brand;

    private String category;

    private BigDecimal price;

    private BigDecimal rating;

    private Integer reviewCount;

    private String seller;

    private Integer bsr;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updatedAt;
}
