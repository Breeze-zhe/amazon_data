package com.amazondata.todo.service.impl;

import com.amazondata.common.BizException;
import com.amazondata.common.RowValues;
import com.amazondata.todo.dto.TodoPage;
import com.amazondata.todo.mapper.TodoMapper;
import com.amazondata.todo.service.TodoService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class TodoServiceImpl implements TodoService {

    private final TodoMapper mapper;

    public TodoServiceImpl(TodoMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public TodoPage list(String metric) {
        String normalized = "pending".equals(metric) ? "pending" : "";
        List<Map<String, Object>> rows = mapper.selectList("pending".equals(normalized)).stream()
                .map(RowValues::serializeRow)
                .toList();
        return new TodoPage(rows, rows.size(), normalized);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Map<String, Object> payload) {
        if (payload == null) {
            throw BizException.badRequest("JSON object is required");
        }
        String content = trim(payload.get("content"));
        String remark = trim(payload.get("remark"));
        if (content.isEmpty()) {
            throw BizException.badRequest("事项内容不能为空");
        }
        if (content.length() > 500) {
            throw BizException.badRequest("事项内容不能超过 500 个字符");
        }
        if (remark.length() > 1000) {
            throw BizException.badRequest("备注不能超过 1000 个字符");
        }

        int status = intValue(payload.get("status"), 0, "状态或重要程度格式不正确");
        int important = intValue(payload.get("important"), 3, "状态或重要程度格式不正确");
        if (status != 0 && status != 1) {
            throw BizException.badRequest("状态只能是未完成或已完成");
        }
        if (important < 1 || important > 5) {
            throw BizException.badRequest("重要程度必须在 1 到 5 之间");
        }

        LocalDate createDate = parseDate(payload.get("create_date"), LocalDate.now(), "创建日期格式不正确");
        LocalDate endDate = parseDate(payload.get("end_date"), null, "截止日期格式不正确");

        mapper.insert(createDate, content, status, endDate, important, remark.isEmpty() ? null : remark);
        return RowValues.serializeRow(mapper.selectById(mapper.selectLastInsertId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> complete(long id) {
        Map<String, Object> record = mapper.selectById(id);
        if (record == null) {
            throw BizException.notFound("待办事项不存在");
        }
        if (!"1".equals(RowValues.text(record.get("status")))) {
            mapper.complete(id);
        }
        Map<String, Object> row = RowValues.serializeRow(mapper.selectById(id));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("row", row);
        payload.put("message", "待办事项已完成");
        return payload;
    }

    private String trim(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private int intValue(Object value, int defaultValue, String message) {
        if (value == null || String.valueOf(value).isBlank()) {
            return defaultValue;
        }
        try {
            String text = String.valueOf(value).trim();
            if (text.contains(".")) {
                throw new NumberFormatException(text);
            }
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(message);
        }
    }

    private LocalDate parseDate(Object value, LocalDate defaultValue, String message) {
        String text = trim(value);
        if (text.isEmpty()) {
            return defaultValue;
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException ex) {
            throw BizException.badRequest(message);
        }
    }

}