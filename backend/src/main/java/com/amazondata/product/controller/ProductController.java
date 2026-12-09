package com.amazondata.product.controller;

import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.PageResult;
import com.amazondata.common.Result;
import com.amazondata.product.dto.ProductQuery;
import com.amazondata.product.dto.ProductUpsertRequest;
import com.amazondata.product.entity.Product;
import com.amazondata.product.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "商品")
@Validated
@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @Operation(summary = "分页查询商品")
    @GetMapping
    public Result<PageResult<Product>> page(@Valid ProductQuery query) {
        return Result.ok(productService.pageQuery(query));
    }

    @Operation(summary = "商品详情")
    @GetMapping("/{id}")
    public Result<Product> detail(@PathVariable Long id) {
        return Result.ok(productService.detail(id));
    }

    @Operation(summary = "新建商品")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping
    public Result<Product> create(@Valid @RequestBody ProductUpsertRequest request) {
        return Result.ok(productService.create(request));
    }

    @Operation(summary = "更新商品")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PutMapping("/{id}")
    public Result<Product> update(@PathVariable Long id, @Valid @RequestBody ProductUpsertRequest request) {
        return Result.ok(productService.update(id, request));
    }

    @Operation(summary = "删除商品")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        productService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "类目下拉选项")
    @GetMapping("/categories")
    public Result<List<String>> categories() {
        return Result.ok(productService.categories());
    }
}
