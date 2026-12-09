package com.amazondata.oplog.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.common.BizException;
import com.amazondata.common.RowValues;
import com.amazondata.oplog.dto.OperationLogPage;
import com.amazondata.oplog.dto.OperationOptions;
import com.amazondata.oplog.mapper.ProductOperationLogMapper;
import com.amazondata.oplog.service.ProductOperationLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ProductOperationLogServiceImpl implements ProductOperationLogService {

    private final ProductOperationLogMapper mapper;

    public ProductOperationLogServiceImpl(ProductOperationLogMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public OperationLogPage page(int page, int pageSize, String search, String tagId) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String keyword = search == null ? "" : search.trim();
        Long typeFilter = parseTypeFilter(tagId);
        String scope = CurrentUser.operationScope();

        long total = mapper.count(keyword, typeFilter, scope);
        List<Map<String, Object>> rows = total == 0
                ? List.of()
                : mapper.selectPage(keyword, typeFilter, scope, size, (current - 1) * size).stream()
                        .map(RowValues::serializeRow)
                        .toList();
        return new OperationLogPage(rows, total, current, size, Math.max((total + size - 1) / size, 1));
    }

    @Override
    public OperationOptions options() {
        List<Map<String, Object>> types = mapper.selectTypes(CurrentUser.operationScope()).stream()
                .map(RowValues::serializeRow)
                .toList();
        List<Map<String, Object>> products = mapper.selectProducts(CurrentUser.operationScope()).stream()
                .map(RowValues::serializeRow)
                .toList();
        return new OperationOptions(types, products);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Map<String, Object> payload) {
        LogPayload values = validate(payload);
        mapper.insert(values.asin(), values.asinCountry(), values.tagId(), values.remark(),
                values.productInfo(), values.operateDate());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", mapper.selectLastInsertId());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(long id, Map<String, Object> payload) {
        LogPayload values = validate(payload);
        int affected = mapper.update(id, values.asin(), values.asinCountry(), values.tagId(),
                values.remark(), values.productInfo(), values.operateDate());
        if (affected == 0 && mapper.selectById(id) == null) {
            throw BizException.notFound("商品操作记录不存在");
        }
    }

    private LogPayload validate(Map<String, Object> payload) {
        if (payload == null) {
            throw BizException.badRequest("请求内容格式不正确");
        }
        String asinCountry = trim(payload.get("asin_country"));
        String remark = trim(payload.get("remark"));
        long tagId;
        try {
            tagId = Long.parseLong(trim(payload.get("tag_id")));
        } catch (NumberFormatException ex) {
            throw BizException.badRequest("请选择有效的操作类型");
        }
        LocalDate operateDate;
        try {
            operateDate = LocalDate.parse(trim(payload.get("operate_date")));
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest("请选择有效的操作日期");
        }
        if (asinCountry.isEmpty() || asinCountry.length() > 100) {
            throw BizException.badRequest("请选择有效商品");
        }
        if (tagId <= 0 || remark.length() > 4000) {
            throw BizException.badRequest("操作类型无效或备注超过 4000 个字符");
        }

        Map<String, Object> product = mapper.selectProduct(asinCountry);
        if (product == null) {
            throw BizException.badRequest("商品不存在或已停用");
        }
        String scope = CurrentUser.operationScope();
        if (scope != null && !scope.equals(RowValues.text(product.get("operation")))
                && !RowValues.text(product.get("operation")).isEmpty()) {
            throw BizException.forbidden("没有该产品的数据权限");
        }
        if (mapper.selectEnabledTag(tagId, scope) == null) {
            throw BizException.badRequest("所选操作类型不存在或已停用");
        }
        String productInfo = "{\"asin_country\":\"" + asinCountry.replace("\"", "\\\"") + "\"}";
        return new LogPayload(RowValues.text(product.get("asin")), asinCountry, tagId, remark,
                productInfo, operateDate);
    }

    private Long parseTypeFilter(String tagId) {
        String text = trim(tagId);
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ex) {
            throw BizException.badRequest("操作类型无效");
        }
    }

    private String trim(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private record LogPayload(String asin, String asinCountry, long tagId, String remark,
                              String productInfo, LocalDate operateDate) {
    }
}