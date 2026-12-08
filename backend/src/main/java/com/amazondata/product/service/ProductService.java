package com.amazondata.product.service;

import com.amazondata.common.PageResult;
import com.amazondata.product.dto.ProductQuery;
import com.amazondata.product.dto.ProductUpsertRequest;
import com.amazondata.product.entity.Product;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

public interface ProductService extends IService<Product> {

    PageResult<Product> pageQuery(ProductQuery query);

    Product detail(Long id);

    Product create(ProductUpsertRequest request);

    Product update(Long id, ProductUpsertRequest request);

    void delete(Long id);

    List<String> categories();
}
