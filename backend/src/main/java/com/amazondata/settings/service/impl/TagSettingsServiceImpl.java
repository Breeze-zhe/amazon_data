package com.amazondata.settings.service.impl;

import com.amazondata.auth.CurrentUser;
import com.amazondata.common.BizException;
import com.amazondata.common.RowValues;
import com.amazondata.settings.dto.SettingsPage;
import com.amazondata.settings.mapper.TagSettingsMapper;
import com.amazondata.settings.service.TagSettingsService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class TagSettingsServiceImpl implements TagSettingsService {

    private static final Pattern RGB_PATTERN = Pattern.compile(
            "(?:RGB)?\\s*\\(?\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*\\)?",
            Pattern.CASE_INSENSITIVE);

    private final TagSettingsMapper mapper;

    public TagSettingsServiceImpl(TagSettingsMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public SettingsPage groups(int page, int pageSize, String search) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String keyword = search == null ? "" : search.trim();
        long total = mapper.countGroups(keyword);
        List<Map<String, Object>> rows = total == 0
                ? List.of()
                : mapper.selectGroups(keyword, size, (current - 1) * size).stream()
                        .map(RowValues::serializeRow)
                        .toList();
        return new SettingsPage(rows, total, current, size, Math.max((total + size - 1) / size, 1));
    }

    @Override
    public SettingsPage tags(int page, int pageSize, String search) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String keyword = search == null ? "" : search.trim();
        String scope = CurrentUser.operationScope();
        long total = mapper.countTags(keyword, scope);
        List<Map<String, Object>> rows = total == 0
                ? List.of()
                : mapper.selectTags(keyword, scope, size, (current - 1) * size).stream()
                        .map(RowValues::serializeRow)
                        .toList();
        return new SettingsPage(rows, total, current, size, Math.max((total + size - 1) / size, 1));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public long createGroup(Map<String, Object> payload) {
        GroupPayload values = parseGroup(payload);
        try {
            mapper.insertGroup(values.groupName(), values.sortNo(), values.status(), values.remark());
        } catch (DuplicateKeyException ex) {
            throw BizException.conflict("标签组名称已存在");
        }
        return mapper.selectLastInsertId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateGroup(long id, Map<String, Object> payload) {
        GroupPayload values = parseGroup(payload);
        try {
            int affected = mapper.updateGroup(id, values.groupName(), values.sortNo(), values.status(), values.remark());
            if (affected == 0 && mapper.selectGroupById(id) == null) {
                throw BizException.notFound("标签组不存在");
            }
        } catch (DuplicateKeyException ex) {
            throw BizException.conflict("标签组名称已存在");
        }
    }

    @Override
    public void deactivateGroup(long id) {
        int affected = mapper.deactivateGroup(id);
        if (affected == 0 && mapper.selectGroupById(id) == null) {
            throw BizException.notFound("标签组不存在");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public long createTag(Map<String, Object> payload) {
        TagPayload values = parseTag(payload);
        if (mapper.selectGroupById(values.groupId()) == null) {
            throw BizException.badRequest("所选标签组不存在");
        }
        try {
            mapper.insertTag(values.groupId(), values.tagName(), values.color(), values.sortNo(),
                    values.status(), CurrentUser.operationScope(), values.remark());
        } catch (DuplicateKeyException ex) {
            throw BizException.conflict("该标签组中已存在同名标签");
        }
        return mapper.selectLastInsertId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateTag(long id, Map<String, Object> payload) {
        TagPayload values = parseTag(payload);
        ensureEditable(id);
        if (mapper.selectGroupById(values.groupId()) == null) {
            throw BizException.badRequest("所选标签组不存在");
        }
        try {
            int affected = mapper.updateTag(id, values.groupId(), values.tagName(), values.color(),
                    values.sortNo(), values.status(), values.remark());
            if (affected == 0 && mapper.selectTagById(id) == null) {
                throw BizException.notFound("标签不存在");
            }
        } catch (DuplicateKeyException ex) {
            throw BizException.conflict("该标签组中已存在同名标签");
        }
    }

    @Override
    public void deactivateTag(long id) {
        ensureEditable(id);
        int affected = mapper.deactivateTag(id);
        if (affected == 0 && mapper.selectTagById(id) == null) {
            throw BizException.notFound("标签不存在");
        }
    }

    /** 运营只能维护自己创建的标签；管理员/只读（后者无 tag:write 权限）不受限。 */
    private void ensureEditable(long id) {
        String scope = CurrentUser.operationScope();
        if (scope == null) {
            return;
        }
        Map<String, Object> record = mapper.selectTagById(id);
        if (record == null) {
            throw BizException.notFound("标签不存在");
        }
        if (!scope.equals(RowValues.text(record.get("operation")))) {
            throw BizException.forbidden("只能维护自己创建的标签");
        }
    }

    private GroupPayload parseGroup(Map<String, Object> payload) {
        if (payload == null) {
            throw BizException.badRequest("请求内容格式不正确");
        }
        String name = trim(payload.get("group_name"));
        String remark = trim(payload.get("remark"));
        int sortNo = requireInt(payload.get("sort_no"), 0, "排序和状态必须是有效数字");
        int status = requireInt(payload.get("status"), 1, "排序和状态必须是有效数字");
        if (name.isEmpty() || name.length() > 64) {
            throw BizException.badRequest("标签组名称为必填，且不能超过 64 个字符");
        }
        if (remark.length() > 255 || (status != 0 && status != 1)) {
            throw BizException.badRequest("备注最多 255 个字符，状态只能为启用或停用");
        }
        return new GroupPayload(name, sortNo, status, remark.isEmpty() ? null : remark);
    }

    private TagPayload parseTag(Map<String, Object> payload) {
        if (payload == null) {
            throw BizException.badRequest("请求内容格式不正确");
        }
        String name = trim(payload.get("tag_name"));
        String color = trim(payload.get("color"));
        String remark = trim(payload.get("remark"));
        long groupId;
        try {
            groupId = Long.parseLong(trim(payload.get("group_id")));
        } catch (NumberFormatException ex) {
            throw BizException.badRequest("标签组、排序和状态必须是有效数字");
        }
        int sortNo = requireInt(payload.get("sort_no"), 0, "标签组、排序和状态必须是有效数字");
        int status = requireInt(payload.get("status"), 1, "标签组、排序和状态必须是有效数字");
        if (!color.isEmpty()) {
            Matcher matcher = RGB_PATTERN.matcher(color);
            if (!matcher.matches()
                    || Integer.parseInt(matcher.group(1)) > 255
                    || Integer.parseInt(matcher.group(2)) > 255
                    || Integer.parseInt(matcher.group(3)) > 255) {
                throw BizException.badRequest("请选择有效颜色");
            }
            color = "RGB(" + Integer.parseInt(matcher.group(1)) + ","
                    + Integer.parseInt(matcher.group(2)) + ","
                    + Integer.parseInt(matcher.group(3)) + ")";
        }
        if (name.isEmpty() || name.length() > 64 || color.length() > 50
                || remark.length() > 255 || (status != 0 && status != 1)) {
            throw BizException.badRequest("请检查必填项及字段长度；状态只能为启用或停用");
        }
        return new TagPayload(groupId, name, color.isEmpty() ? null : color, sortNo, status,
                remark.isEmpty() ? null : remark);
    }

    private String trim(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private int requireInt(Object value, int defaultValue, String message) {
        if (value == null || String.valueOf(value).isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(message.isEmpty() ? "数值格式不正确" : message);
        }
    }

    private record GroupPayload(String groupName, int sortNo, int status, String remark) {
    }

    private record TagPayload(long groupId, String tagName, String color, int sortNo, int status, String remark) {
    }
}