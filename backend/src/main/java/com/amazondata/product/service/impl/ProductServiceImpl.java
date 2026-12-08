package com.amazondata.product.service.impl;

import com.amazondata.common.BizException;
import com.amazondata.common.PageResult;
import com.amazondata.product.dto.ProductQuery;
import com.amazondata.product.dto.ProductUpsertRequest;
import com.amazondata.product.entity.Product;
import com.amazondata.product.mapper.ProductMapper;
import com.amazondata.product.service.ProductService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class ProductServiceImpl extends ServiceImpl<ProductMapper, Product> implements ProductService {

    /** 排序字段白名单：前端传 camelCase，落到真实列名，避免拼接注入。 */
    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "price", "price",
            "rating", "rating",
            "reviewCount", "review_count",
            "bsr", "bsr",
            "createdAt", "created_at"
    );

    @Override
    public PageResult<Product> pageQuery(ProductQuery query) {
        QueryWrapper<Product> wrapper = new QueryWrapper<>();
        if (StringUtils.hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            wrapper.and(w -> w.like("asin", keyword)
                    .or().like("title", keyword)
                    .or().like("brand", keyword));
        }
        if (StringUtils.hasText(query.getCategory())) {
            wrapper.eq("category", query.getCategory().trim());
        }
        if (query.getMinPrice() != null) {
            wrapper.ge("price", query.getMinPrice());
        }
        if (query.getMaxPrice() != null) {
            wrapper.le("price", query.getMaxPrice());
        }
        String column = SORT_COLUMNS.getOrDefault(query.getSortField(), "created_at");
        boolean asc = "asc".equalsIgnoreCase(query.getSortOrder());
        wrapper.orderBy(true, asc, column);

        Page<Product> page = page(new Page<>(query.getPage(), query.getSize()), wrapper);
        return PageResult.of(page);
    }

    @Override
    public Product detail(Long id) {
        Product product = getById(id);
        if (product == null) {
            throw BizException.notFound("商品不存在：" + id);
        }
        return product;
    }

    @Override
    public Product create(ProductUpsertRequest request) {
        ensureAsinAvailable(request.getAsin(), null);
        Product product = new Product();
        BeanUtils.copyProperties(request, product);
        save(product);
        // 重新读取，回填数据库生成的 created_at / updated_at
        return getById(product.getId());
    }

    @Override
    public Product update(Long id, ProductUpsertRequest request) {
        Product existing = detail(id);
        ensureAsinAvailable(request.getAsin(), id);
        BeanUtils.copyProperties(request, existing);
        updateById(existing);
        return existing;
    }

    @Override
    public void delete(Long id) {
        if (!removeById(id)) {
            throw BizException.notFound("商品不存在：" + id);
        }
    }

    @Override
    public List<String> categories() {
        return list(new QueryWrapper<Product>().select("DISTINCT category").isNotNull("category"))
                .stream()
                .map(Product::getCategory)
                .filter(Objects::nonNull)
                .sorted()
                .toList();
    }

    private void ensureAsinAvailable(String asin, Long excludeId) {
        Product found = getOne(new QueryWrapper<Product>().eq("asin", asin).last("limit 1"));
        if (found != null && !found.getId().equals(excludeId)) {
            throw BizException.badRequest("ASIN 已存在：" + asin);
        }
    }
}
