package com.amazondata.basic.service.impl;

import com.amazondata.basic.dto.BasicInfoPage;
import com.amazondata.basic.dto.RefreshResult;
import com.amazondata.basic.importer.ProductExcelSynchronizer;
import com.amazondata.basic.mapper.BasicInfoMapper;
import com.amazondata.basic.service.BasicInfoService;
import com.amazondata.basic.support.EditableFields;
import com.amazondata.auth.CurrentUser;
import com.amazondata.common.BizException;
import com.amazondata.common.DynamicSql;
import com.amazondata.common.RowValues;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class BasicInfoServiceImpl implements BasicInfoService {

    private static final Map<String, String> TAG_FIELDS = EditableFields.TAG_FIELDS;
    private static final Set<String> METRICS = Set.of("senior_a_missing", "deal_active", "title_unmodified");

    private final BasicInfoMapper mapper;
    private final ProductExcelSynchronizer synchronizer;
    private final JdbcTemplate jdbcTemplate;

    public BasicInfoServiceImpl(BasicInfoMapper mapper, ProductExcelSynchronizer synchronizer,
                                JdbcTemplate jdbcTemplate) {
        this.mapper = mapper;
        this.synchronizer = synchronizer;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public BasicInfoPage page(int page, int pageSize, String search, String operation, String metric) {
        int currentPage = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String normalizedMetric = METRICS.contains(metric) ? metric : "";
        String normalizedSearch = search == null ? "" : search.trim();
        String normalizedOperation = operation == null ? "" : operation.trim();
        int offset = (currentPage - 1) * size;
        String scope = CurrentUser.operationScope();

        long total = mapper.count(normalizedSearch, normalizedOperation, normalizedMetric, scope);
        List<Map<String, Object>> rows = total == 0
                ? List.of()
                : mapper.selectPage(normalizedSearch, normalizedOperation, normalizedMetric, scope, size, offset)
                        .stream()
                        .map(RowValues::serializeRow)
                        .toList();
        long totalPages = Math.max((total + size - 1) / size, 1);

        return new BasicInfoPage(rows, total, currentPage, size, totalPages,
                normalizedMetric, summary(scope));
    }

    private Map<String, Long> summary(String scope) {
        Map<String, Object> record = mapper.selectSummary(scope);
        Map<String, Long> summary = new LinkedHashMap<>();
        for (String key : List.of("senior_a_missing", "deal_active", "title_unmodified")) {
            summary.put(key, (long) RowValues.intValue(record == null ? null : record.get(key), 0));
        }
        return summary;
    }

    @Override
    public List<String> operations() {
        return mapper.selectOperations(CurrentUser.operationScope());
    }

    @Override
    public Map<String, Map<String, Object>> statusTags() {
        Map<String, Map<String, Object>> groups = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : TAG_FIELDS.entrySet()) {
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("status", 0);
            group.put("tags", new ArrayList<Map<String, Object>>());
            groups.put(entry.getKey(), group);
        }

        Map<String, String> groupNameToField = new LinkedHashMap<>();
        TAG_FIELDS.forEach((field, groupName) -> groupNameToField.put(groupName, field));

        for (Map<String, Object> record : mapper.selectStatusTags(CurrentUser.operationScope())) {
            String field = groupNameToField.get(RowValues.text(record.get("group_name")));
            if (field == null) {
                continue;
            }
            Map<String, Object> group = groups.get(field);
            group.put("status", RowValues.intValue(record.get("group_status"), 0));
            if (record.get("id") != null) {
                Map<String, Object> tag = new LinkedHashMap<>();
                tag.put("id", record.get("id"));
                tag.put("tag_name", RowValues.text(record.get("tag_name")));
                tag.put("color", RowValues.text(record.get("color")));
                tag.put("status", RowValues.intValue(record.get("tag_status"), 0));
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> tags = (List<Map<String, Object>>) group.get("tags");
                tags.add(tag);
            }
        }
        return groups;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(long id, Map<String, Object> payload) {
        Map<String, Object> updates = EditableFields.normalize(payload);
        Map<String, Object> current = mapper.selectById(id);
        if (current == null) {
            throw BizException.notFound("记录不存在");
        }
        String scope = CurrentUser.operationScope();
        if (scope != null && !scope.equals(RowValues.text(current.get("operation")))) {
            throw BizException.forbidden("没有该产品的数据权限");
        }
        validateStatusTags(updates, current);
        DynamicSql.updateById(jdbcTemplate, "amazon_data", "id", id, updates);
        return RowValues.serializeRow(mapper.selectById(id));
    }

    /** 状态标签字段必须指向正确分组、且处于启用状态的标签（除非原本就是该值）。 */
    private void validateStatusTags(Map<String, Object> updates, Map<String, Object> current) {
        Set<Integer> tagIds = new LinkedHashSet<>();
        for (Map.Entry<String, String> entry : TAG_FIELDS.entrySet()) {
            Object value = updates.get(entry.getKey());
            if (value instanceof Integer tagId) {
                tagIds.add(tagId);
            }
        }
        if (tagIds.isEmpty()) {
            return;
        }
        Map<Integer, Map<String, Object>> tags = new LinkedHashMap<>();
        for (Map<String, Object> record : mapper.selectTagsByIds(new ArrayList<>(tagIds))) {
            tags.put(RowValues.intValue(record.get("id"), 0), record);
        }
        for (Map.Entry<String, String> entry : TAG_FIELDS.entrySet()) {
            String field = entry.getKey();
            if (!(updates.get(field) instanceof Integer tagId)) {
                continue;
            }
            Map<String, Object> tag = tags.get(tagId);
            if (tag == null || !entry.getValue().equals(RowValues.text(tag.get("group_name")))) {
                throw BizException.badRequest(field + " 必须引用「" + entry.getValue() + "」分组下的标签");
            }
            String tagOperation = RowValues.text(tag.get("operation"));
            String scope = CurrentUser.operationScope();
            if (scope != null && !tagOperation.isEmpty() && !scope.equals(tagOperation)) {
                throw BizException.forbidden(field + " 引用了其他运营的标签");
            }
            boolean unchanged = current.get(field) != null
                    && RowValues.intValue(current.get(field), -1) == tagId;
            boolean enabled = RowValues.intValue(tag.get("tag_status"), 0) == 1
                    && RowValues.intValue(tag.get("group_status"), 0) == 1;
            if (!enabled && !unchanged) {
                throw BizException.badRequest(field + " 必须引用启用中的标签");
            }
        }
    }

    @Override
    public RefreshResult refresh() {
        return synchronizer.synchronize();
    }

    @Override
    public RefreshResult importExcel(MultipartFile file) {
        return synchronizer.importFile(file);
    }
}