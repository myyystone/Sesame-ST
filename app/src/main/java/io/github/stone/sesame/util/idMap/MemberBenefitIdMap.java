package io.github.stone.sesame.util.idMap;

import com.fasterxml.jackson.core.type.TypeReference;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.JsonUtil;
import io.github.stone.sesame.util.Log;

/**
 * 会员积分权益缓存（双表结构，C0021 移植自 Love 1.6.4）。
 * <p>{@code idMap}：benefitId -> 权益名（供 UI 列表勾选展示）；
 * {@code detailMap}：benefitId -> itemId|strategyType|point|yuan|grabHour|pic（供兑换时直接取参数，避免重复查询详情）。
 */
public class MemberBenefitIdMap {
    private static final Map<String, String> idMap = new ConcurrentHashMap<>();

    private static final Map<String, String> detailMap = new ConcurrentHashMap<>();

    private static final Map<String, String> readOnlyIdMap = Collections.unmodifiableMap(idMap);

    /** detailMap 分隔符，各字段不允许包含该字符 */
    private static final String SEP = "|";

    public static Map<String, String> getMap() {
        return readOnlyIdMap;
    }

    /** 只读视图：benefitId -> detail 串 */
    public static Map<String, String> getDetailMap() {
        return Collections.unmodifiableMap(detailMap);
    }

    /** 仅写入名称（兼容旧调用，详情不更新） */
    public static synchronized void add(String key, String value) {
        idMap.put(key, value);
    }

    public static void addBenefitDetail(String benefitId, String name, String itemId, String strategyType, String point, String yuan, String grabHour) {
        addBenefitDetail(benefitId, name, itemId, strategyType, point, yuan, grabHour, "");
    }

    /** 完整收录一条权益（含商品图片 URL）：名称入 idMap，详情入 detailMap */
    public static synchronized void addBenefitDetail(String benefitId, String name, String itemId, String strategyType, String point, String yuan, String grabHour, String pic) {
        if (benefitId == null || benefitId.isEmpty()) {
            return;
        }
        if (name != null && !name.isEmpty()) {
            String oldName = idMap.get(benefitId);
            if (oldName == null || oldName.isEmpty()) {
                idMap.put(benefitId, name);
            }
        }
        detailMap.put(benefitId, safe(itemId) + SEP + safe(strategyType) + SEP + safe(point) + SEP + safe(yuan) + SEP + safe(grabHour) + SEP + safe(pic));
    }

    public static synchronized void remove(String key) {
        idMap.remove(key);
        detailMap.remove(key);
    }

    /** 兼容旧调用：名称与详情一起载入 */
    public static synchronized void load(String userId) {
        idMap.clear();
        detailMap.clear();
        try {
            String body = FileUtil.readFromFile(FileUtil.getMemberBenefitIdMapFile(userId));
            if (!body.isEmpty()) {
                Map<String, String> newMap = JsonUtil.parseObject(body, new TypeReference<Map<String, String>>() {
                });
                idMap.putAll(newMap);
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
        try {
            String body = FileUtil.readFromFile(FileUtil.getMemberBenefitDetailMapFile(userId));
            if (!body.isEmpty()) {
                Map<String, String> newMap = JsonUtil.parseObject(body, new TypeReference<Map<String, String>>() {
                });
                detailMap.putAll(newMap);
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
    }

    /** 兼容旧调用：名称与详情一起写回 */
    public static synchronized boolean save(String userId) {
        boolean a = FileUtil.write2File(JsonUtil.toJsonString(idMap), FileUtil.getMemberBenefitIdMapFile(userId));
        boolean b = FileUtil.write2File(JsonUtil.toJsonString(detailMap), FileUtil.getMemberBenefitDetailMapFile(userId));
        return a && b;
    }

    public static synchronized void clear() {
        idMap.clear();
        detailMap.clear();
    }

    /* ==================== 查询辅助 ==================== */

    /** 权益ID -> 权益名；未收录返回 null */
    public static String getRealName(String benefitId) {
        if (benefitId == null) {
            return null;
        }
        return idMap.get(benefitId);
    }

    /** 权益名 -> 权益ID（精确匹配）；未收录返回 null */
    public static String getBenefitId(String name) {
        if (name == null) {
            return null;
        }
        for (Map.Entry<String, String> e : idMap.entrySet()) {
            if (name.equals(e.getValue())) {
                return e.getKey();
            }
        }
        return null;
    }

    /** 关键词模糊匹配第一个权益名，返回 benefitId；未命中返回 null */
    public static String searchBenefitByKeyword(String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return null;
        }
        for (Map.Entry<String, String> e : idMap.entrySet()) {
            String v = e.getValue();
            if (v != null && v.contains(keyword)) {
                return e.getKey();
            }
        }
        return null;
    }

    public static String getItemId(String benefitId) {
        return detailPart(benefitId, 0);
    }

    public static String getStrategyType(String benefitId) {
        return detailPart(benefitId, 1);
    }

    public static String getPoint(String benefitId) {
        return detailPart(benefitId, 2);
    }

    public static String getYuan(String benefitId) {
        return detailPart(benefitId, 3);
    }

    public static String getGrabHour(String benefitId) {
        return detailPart(benefitId, 4);
    }

    /** 商品图片 URL（可能为空） */
    public static String getPic(String benefitId) {
        return detailPart(benefitId, 5);
    }

    private static String detailPart(String benefitId, int index) {
        if (benefitId == null) {
            return "";
        }
        String detail = detailMap.get(benefitId);
        if (detail == null || detail.isEmpty()) {
            return "";
        }
        String[] parts = detail.split("\\|", -1);
        if (index >= parts.length) {
            return "";
        }
        return parts[index];
    }

    private static String safe(String s) {
        return s == null ? "" : s.replace(SEP, "");
    }
}
