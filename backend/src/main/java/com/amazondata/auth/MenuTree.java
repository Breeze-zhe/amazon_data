package com.amazondata.auth;

import com.amazondata.common.RowValues;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 sys_menu 的平铺记录组装成前端菜单树。
 */
public final class MenuTree {

    private MenuTree() {
    }

    /**
     * @param flat selectAllEnabledMenus / selectEnabledMenusByUserId 的结果，已按 sort_no, id 排序
     * @return 顶级菜单列表，每项含 id、parent_id、label、path、icon、permission、menu_type、children
     */
    public static List<Map<String, Object>> build(List<Map<String, Object>> flat) {
        Map<Long, Map<String, Object>> nodes = new LinkedHashMap<>();
        for (Map<String, Object> row : flat) {
            Map<String, Object> node = new LinkedHashMap<>();
            long id = asLong(row.get("id"));
            node.put("id", id);
            node.put("parent_id", asLong(row.get("parent_id")));
            node.put("label", RowValues.text(row.get("menu_name")));
            node.put("path", RowValues.text(row.get("route_path")));
            node.put("icon", RowValues.text(row.get("icon")));
            node.put("permission", RowValues.text(row.get("permission")));
            node.put("menu_type", asInt(row.get("menu_type"), 2));
            node.put("sort_no", asInt(row.get("sort_no"), 100));
            node.put("children", new ArrayList<Map<String, Object>>());
            nodes.put(id, node);
        }
        List<Map<String, Object>> roots = new ArrayList<>();
        for (Map<String, Object> node : nodes.values()) {
            long parentId = (long) node.get("parent_id");
            Map<String, Object> parent = parentId == 0 ? null : nodes.get(parentId);
            if (parent == null) {
                roots.add(node);
            } else {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> children = (List<Map<String, Object>>) parent.get("children");
                children.add(node);
            }
        }
        // 目录下没有任何已分配的子菜单时不展示
        roots.removeIf(node -> asInt(node.get("menu_type"), 2) == 1
                && ((Collection<?>) node.get("children")).isEmpty());
        return roots;
    }

    private static long asLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(RowValues.text(value));
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private static int asInt(Object value, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }
}
