package com.amazondata.user.service.impl;

import com.amazondata.auth.MenuTree;
import com.amazondata.auth.PasswordHasher;
import com.amazondata.auth.Permissions;
import com.amazondata.auth.mapper.AuthMapper;
import com.amazondata.common.BizException;
import com.amazondata.common.RowValues;
import com.amazondata.user.dto.UserPage;
import com.amazondata.user.mapper.UserMapper;
import com.amazondata.user.service.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class UserServiceImpl implements UserService {

    private static final Pattern USERNAME_PATTERN =
            Pattern.compile("^[A-Za-z0-9_.\\-\u4e00-\u9fa5]{2,64}$");

    private final UserMapper mapper;
    private final AuthMapper authMapper;

    public UserServiceImpl(UserMapper mapper, AuthMapper authMapper) {
        this.mapper = mapper;
        this.authMapper = authMapper;
    }

    @Override
    public UserPage page(int page, int pageSize, String search) {
        int current = Math.max(page, 1);
        int size = Math.min(Math.max(pageSize, 1), 200);
        String keyword = search == null ? "" : search.trim();

        long total = mapper.count(keyword);
        List<Map<String, Object>> rows = new ArrayList<>();
        if (total > 0) {
            List<Map<String, Object>> records = mapper.selectPage(keyword, size, (current - 1) * size);
            List<Long> ids = records.stream()
                    .map(record -> ((Number) record.get("id")).longValue())
                    .toList();
            Map<Long, List<Map<String, Object>>> rolesByUser = new LinkedHashMap<>();
            for (Map<String, Object> link : mapper.selectRoleLinks(ids)) {
                long userId = ((Number) link.get("user_id")).longValue();
                Map<String, Object> role = new LinkedHashMap<>();
                role.put("id", link.get("role_id"));
                role.put("role_name", RowValues.text(link.get("role_name")));
                rolesByUser.computeIfAbsent(userId, ignored -> new ArrayList<>()).add(role);
            }
            Map<Long, List<Long>> menusByUser = new LinkedHashMap<>();
            for (Map<String, Object> link : mapper.selectMenuLinks(ids)) {
                long userId = ((Number) link.get("user_id")).longValue();
                long menuId = ((Number) link.get("menu_id")).longValue();
                menusByUser.computeIfAbsent(userId, ignored -> new ArrayList<>()).add(menuId);
            }
            for (Map<String, Object> record : records) {
                Map<String, Object> row = RowValues.serializeRow(record);
                long userId = ((Number) record.get("id")).longValue();
                row.put("roles", rolesByUser.getOrDefault(userId, List.of()));
                row.put("menu_ids", menusByUser.getOrDefault(userId, List.of()));
                rows.add(row);
            }
        }
        return new UserPage(rows, total, current, size, Math.max((total + size - 1) / size, 1));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(Map<String, Object> payload) {
        String username = text(payload.get("username"));
        String password = raw(payload.get("password"));
        String realName = text(payload.get("real_name"));
        String remark = text(payload.get("remark"));
        int status = intValue(payload.get("status"), 1, "状态必须是有效数字");

        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw BizException.badRequest("用户名需为 2-64 位中文、字母、数字、下划线、点或短横线");
        }
        if (password.length() < 6 || password.length() > 64) {
            throw BizException.badRequest("密码长度需为 6-64 位");
        }
        if (realName.length() > 64 || remark.length() > 255) {
            throw BizException.badRequest("姓名最多 64 个字符，备注最多 255 个字符");
        }
        if (status != 0 && status != 1) {
            throw BizException.badRequest("状态只能为启用或停用");
        }
        List<Long> roleIds = parseRoleIds(payload.get("role_ids"));
        ensureRolesEnabled(roleIds);
        List<Long> menuIds = parseMenuIds(payload.get("menu_ids"));
        ensureMenusEnabled(menuIds);
        ensureMenusRequired(roleIds, menuIds);
        if (mapper.selectByUsername(username) != null) {
            throw BizException.conflict("用户名已存在");
        }

        mapper.insert(username, PasswordHasher.sha256Hex(password), realName.isEmpty() ? null : realName,
                status, remark.isEmpty() ? null : remark);
        long userId = mapper.selectLastInsertId();
        for (Long roleId : roleIds) {
            mapper.insertRole(userId, roleId);
        }
        for (Long menuId : menuIds) {
            mapper.insertMenu(userId, menuId);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", userId);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(long id, Map<String, Object> payload, long operatorId) {
        Map<String, Object> record = mapper.selectById(id);
        if (record == null) {
            throw BizException.notFound("用户不存在");
        }
        String realName = text(payload.get("real_name"));
        String remark = text(payload.get("remark"));
        int status = intValue(payload.get("status"), RowValues.intValue(record.get("status"), 1), "状态必须是有效数字");
        if (realName.length() > 64 || remark.length() > 255) {
            throw BizException.badRequest("姓名最多 64 个字符，备注最多 255 个字符");
        }
        if (status != 0 && status != 1) {
            throw BizException.badRequest("状态只能为启用或停用");
        }
        if (id == operatorId && status == 0) {
            throw BizException.badRequest("不能停用当前登录账号");
        }

        String password = raw(payload.get("password"));
        if (!password.isEmpty() && (password.length() < 6 || password.length() > 64)) {
            throw BizException.badRequest("密码长度需为 6-64 位");
        }

        List<Long> roleIds = parseRoleIds(payload.get("role_ids"));
        ensureRolesEnabled(roleIds);
        ensureAdminRemains(id, status, roleIds);
        boolean hasMenuPayload = payload.containsKey("menu_ids");
        List<Long> menuIds = hasMenuPayload ? parseMenuIds(payload.get("menu_ids")) : null;
        if (menuIds != null) {
            ensureMenusEnabled(menuIds);
            ensureMenusRequired(roleIds, menuIds);
        }

        mapper.updateBasic(id, realName.isEmpty() ? null : realName, status, remark.isEmpty() ? null : remark);
        if (!password.isEmpty()) {
            mapper.updatePassword(id, PasswordHasher.sha256Hex(password));
        }
        mapper.deleteRoles(id);
        for (Long roleId : roleIds) {
            mapper.insertRole(id, roleId);
        }
        if (menuIds != null) {
            mapper.deleteMenus(id);
            for (Long menuId : menuIds) {
                mapper.insertMenu(id, menuId);
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deactivate(long id, long operatorId) {
        Map<String, Object> record = mapper.selectById(id);
        if (record == null) {
            throw BizException.notFound("用户不存在");
        }
        if (id == operatorId) {
            throw BizException.badRequest("不能停用当前登录账号");
        }
        if (RowValues.intValue(record.get("status"), 0) == 1 && currentRoleNames(id).contains(Permissions.ROLE_ADMIN)
                && mapper.countEnabledAdmins() <= 1) {
            throw BizException.badRequest("至少需要保留一个启用的管理员账号");
        }
        mapper.deactivate(id);
    }

    @Override
    public List<Map<String, Object>> roles() {
        return authMapper.selectRoles().stream()
                .map(RowValues::serializeRow)
                .toList();
    }

    @Override
    public List<Map<String, Object>> menus() {
        return MenuTree.build(authMapper.selectAllEnabledMenus());
    }

    /** 目标账号原本是启用状态的管理员、修改后不再是，且这是最后一个管理员时拒绝。 */
    private void ensureAdminRemains(long id, int newStatus, List<Long> roleIds) {
        boolean wasEnabledAdmin = RowValues.intValue(mapper.selectById(id).get("status"), 0) == 1
                && currentRoleNames(id).contains(Permissions.ROLE_ADMIN);
        if (!wasEnabledAdmin) {
            return;
        }
        boolean willBeEnabledAdmin = newStatus == 1 && roleIdNames(roleIds).contains(Permissions.ROLE_ADMIN);
        if (!willBeEnabledAdmin && mapper.countEnabledAdmins() <= 1) {
            throw BizException.badRequest("至少需要保留一个启用的管理员账号");
        }
    }

    private Set<String> currentRoleNames(long userId) {
        return new LinkedHashSet<>(authMapper.selectRolesByUserId(userId).stream()
                .map(role -> RowValues.text(role.get("role_name")))
                .toList());
    }

    private Set<String> roleIdNames(List<Long> roleIds) {
        Set<Long> wanted = new LinkedHashSet<>(roleIds);
        Set<String> names = new LinkedHashSet<>();
        for (Map<String, Object> role : authMapper.selectRoles()) {
            long roleId = ((Number) role.get("id")).longValue();
            if (wanted.contains(roleId)) {
                names.add(RowValues.text(role.get("role_name")));
            }
        }
        return names;
    }

    private void ensureRolesEnabled(List<Long> roleIds) {
        List<Long> enabled = mapper.selectEnabledRoleIds(roleIds);
        if (enabled.size() != roleIds.size()) {
            throw BizException.badRequest("存在不存在或已停用的角色");
        }
    }

    private List<Long> parseRoleIds(Object value) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            throw BizException.badRequest("请至少选择一个角色");
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (Object item : list) {
            if (item instanceof Number number) {
                ids.add(number.longValue());
            } else if (item instanceof String text && text.matches("\\d+")) {
                ids.add(Long.parseLong(text));
            } else {
                throw BizException.badRequest("角色 ID 格式不正确");
            }
        }
        if (ids.isEmpty()) {
            throw BizException.badRequest("请至少选择一个角色");
        }
        return new ArrayList<>(ids);
    }

    /** 菜单 ID 解析：允许为空列表。 */
    private List<Long> parseMenuIds(Object value) {
        if (value == null) {
            return new ArrayList<>();
        }
        if (!(value instanceof List<?> list)) {
            throw BizException.badRequest("菜单 ID 格式不正确");
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (Object item : list) {
            if (item instanceof Number number) {
                ids.add(number.longValue());
            } else if (item instanceof String text && text.matches("\\d+")) {
                ids.add(Long.parseLong(text));
            } else {
                throw BizException.badRequest("菜单 ID 格式不正确");
            }
        }
        return new ArrayList<>(ids);
    }

    private void ensureMenusEnabled(List<Long> menuIds) {
        if (menuIds == null || menuIds.isEmpty()) {
            return;
        }
        List<Long> enabled = mapper.selectEnabledMenuIds(menuIds);
        if (enabled.size() != menuIds.size()) {
            throw BizException.badRequest("存在不存在或已停用的菜单");
        }
    }

    /** 非管理员账号必须至少分配一个菜单（管理员默认拥有全部菜单）。 */
    private void ensureMenusRequired(List<Long> roleIds, List<Long> menuIds) {
        if (roleIdNames(roleIds).contains(Permissions.ROLE_ADMIN)) {
            return;
        }
        if (menuIds == null || menuIds.isEmpty()) {
            throw BizException.badRequest("请至少为该账号分配一个菜单");
        }
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    /** 密码原样使用，不做 trim，避免把有效字符去掉。 */
    private String raw(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private int intValue(Object value, int defaultValue, String message) {
        if (value == null || String.valueOf(value).isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            throw BizException.badRequest(message);
        }
    }
}