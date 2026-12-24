package io.github.stone.sesame.dingtalk;

import com.fasterxml.jackson.core.type.TypeReference;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.util.JsonUtil;

/**
 * DD 群配置块：盲贴、群消息、互贴、应贴、浇水。
 *
 * <p>GR 把群/成员配置放在一个 groups 列表里；ST 按字段抽取为可跟随/独立的配置块。
 * 跟随字段应用时会为全局已配置但账号侧缺少的群/成员补最小占位，再按字段写入。</p>
 */
public final class DdGroupBlocks {

    public static final String BLIND = "blind";
    public static final String DAILY_MESSAGE = "dailyMessage";
    public static final String EMOTION = "emotion";
    public static final String BE = "be";
    public static final String WATER = "water";

    /** 群配置的字段级跟随键（与标量字段共用 config_inherit.json 的 fields 独立标记）。 */
    public static final String GF_WATER_DAILY = "groupWaterDaily";
    public static final String GF_WATER_TOTAL = "groupWaterTotal";
    public static final String GF_WATER_SPECIAL = "groupWaterSpecial";
    public static final String GF_WATER_REMIND = "groupWaterRemind";
    public static final String GF_WATER_PLAN = "groupWaterPlan";
    public static final String GF_DAILY_MESSAGE = "groupDailyMessage";
    public static final String GF_BLIND = "groupBlind";
    public static final String GF_EMOTION = "groupEmotion";
    public static final String GF_BE = "groupBe";

    public static final String[] ALL_GROUP_FIELDS = {
            GF_WATER_DAILY, GF_WATER_TOTAL, GF_WATER_SPECIAL, GF_WATER_REMIND,
            GF_WATER_PLAN, GF_DAILY_MESSAGE, GF_BLIND, GF_EMOTION, GF_BE
    };

    private DdGroupBlocks() {
    }

    public static String[] fieldsForBlock(String block) {
        if (BLIND.equals(block)) {
            return new String[]{GF_BLIND};
        }
        if (DAILY_MESSAGE.equals(block)) {
            return new String[]{GF_DAILY_MESSAGE};
        }
        if (EMOTION.equals(block)) {
            return new String[]{GF_EMOTION};
        }
        if (BE.equals(block)) {
            return new String[]{GF_BE};
        }
        if (WATER.equals(block)) {
            return new String[]{GF_WATER_DAILY, GF_WATER_TOTAL, GF_WATER_SPECIAL,
                    GF_WATER_REMIND, GF_WATER_PLAN};
        }
        return new String[0];
    }

    public static JSONObject extract(DdConfigV2 config) {
        JSONObject out = new JSONObject();
        if (config == null) {
            return out;
        }
        try {
            JSONArray blind = new JSONArray();
            JSONArray dailyMessage = new JSONArray();
            JSONArray emotion = new JSONArray();
            JSONArray be = new JSONArray();
            JSONArray plannedTargets = new JSONArray();

            for (DdConfig.Group group : config.getGroups()) {
                if (group == null) {
                    continue;
                }
                String cid = group.cid == null ? "" : group.cid;
                if (cid.isEmpty()) {
                    continue;
                }

                JSONObject blindEntry = new JSONObject();
                blindEntry.put("cid", cid);
                blindEntry.put("name", group.name == null ? "" : group.name);
                blindEntry.put("blindEmotionEnabled", group.blindEmotionEnabled);
                blindEntry.put("blindTimeRange", group.blindTimeRange == null ? "" : group.blindTimeRange);
                blindEntry.put("blindEnergy", group.blindEnergy);
                blindEntry.put("blindRegex", group.blindRegex == null ? "" : group.blindRegex);
                blind.put(blindEntry);

                JSONObject dailyEntry = new JSONObject();
                dailyEntry.put("cid", cid);
                dailyEntry.put("name", group.name == null ? "" : group.name);
                dailyEntry.put("dailyMessageEnabled", group.dailyMessageEnabled);
                dailyEntry.put("dailyMessageTimeRange",
                        group.dailyMessageTimeRange == null ? "" : group.dailyMessageTimeRange);
                dailyEntry.put("dailyMessages", group.dailyMessages == null ? "" : group.dailyMessages);
                dailyMessage.put(dailyEntry);

                JSONObject emotionEntry = new JSONObject();
                emotionEntry.put("cid", cid);
                emotionEntry.put("name", group.name == null ? "" : group.name);
                emotionEntry.put("targets", targetsEnergyJson(group.targets));
                emotion.put(emotionEntry);

                JSONObject beEntry = new JSONObject();
                beEntry.put("cid", cid);
                beEntry.put("name", group.name == null ? "" : group.name);
                beEntry.put("beRemindRange", group.beRemindRange == null ? "" : group.beRemindRange);
                beEntry.put("beRemindMode", group.beRemindMode == null ? "" : group.beRemindMode);
                // 角色组已升级为全局共用列表(顶层 roleGroups), 群块只保留成员角色标记 memberRoles
                beEntry.put("memberRoles", new JSONObject(JsonUtil.toJsonString(group.memberRoles)));
                beEntry.put("targets", targetsBeJson(group.targets));
                be.put(beEntry);
            }

            out.put(BLIND, blind);
            out.put(DAILY_MESSAGE, dailyMessage);
            out.put(EMOTION, emotion);
            out.put(BE, be);

            JSONObject water = new JSONObject();
            water.put("cooperateWaterList", new JSONObject(JsonUtil.toJsonString(config.getCooperateWaterList())));
            water.put("cooperateWaterTotalLimitList",
                    new JSONObject(JsonUtil.toJsonString(config.getCooperateWaterTotalLimitList())));
            water.put("specialWaterList", new JSONObject(JsonUtil.toJsonString(config.getSpecialWaterList())));
            water.put("remindWaterGroups", new JSONArray(JsonUtil.toJsonString(config.getRemindWaterGroups())));
            for (DdConfig.Group group : config.getGroups()) {
                if (group == null || group.cid == null || group.cid.isEmpty()) {
                    continue;
                }
                for (DdConfig.Target target : group.targets) {
                    if (target == null || target.uid <= 0L) {
                        continue;
                    }
                    JSONObject t = new JSONObject();
                    t.put("cid", group.cid);
                    t.put("uid", target.uid);
                    t.put("plannedWater", target.plannedWater);
                    plannedTargets.put(t);
                }
            }
            water.put("targets", plannedTargets);
            out.put(WATER, water);
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static void apply(DdConfigV2 config, JSONObject blocks, Set<String> follow) {
        if (config == null || blocks == null || follow == null || follow.isEmpty()) {
            return;
        }
        if (follow.contains(BLIND)) {
            applyBlind(config, blocks.optJSONArray(BLIND));
        }
        if (follow.contains(DAILY_MESSAGE)) {
            applyDailyMessage(config, blocks.optJSONArray(DAILY_MESSAGE));
        }
        if (follow.contains(EMOTION)) {
            applyEmotion(config, blocks.optJSONArray(EMOTION));
        }
        if (follow.contains(BE)) {
            applyBe(config, blocks.optJSONArray(BE));
        }
        if (follow.contains(WATER)) {
            applyWater(config, blocks.optJSONObject(WATER));
        }
    }

    /** 按字段级跟随状态应用全局群配置。 */
    public static void applyFields(DdConfigV2 config, JSONObject blocks, Set<String> followFields) {
        if (config == null || blocks == null || followFields == null || followFields.isEmpty()) {
            return;
        }
        ensureGroupsForFields(config, blocks, followFields);
        // 跟随字段先按全局当前内容重建，全局已删除的旧群/成员设置也会清掉。
        if (followFields.contains(GF_BLIND)) {
            resetBlindField(config);
        }
        if (followFields.contains(GF_DAILY_MESSAGE)) {
            resetDailyMessageField(config);
        }
        if (followFields.contains(GF_EMOTION)) {
            resetEmotionField(config);
        }
        if (followFields.contains(GF_BE)) {
            resetBeField(config);
        }
        if (followFields.contains(GF_WATER_PLAN)) {
            resetWaterPlanField(config);
        }
        if (followFields.contains(GF_BLIND)) {
            applyBlind(config, blocks.optJSONArray(BLIND));
        }
        if (followFields.contains(GF_DAILY_MESSAGE)) {
            applyDailyMessage(config, blocks.optJSONArray(DAILY_MESSAGE));
        }
        if (followFields.contains(GF_EMOTION)) {
            applyEmotion(config, blocks.optJSONArray(EMOTION));
        }
        if (followFields.contains(GF_BE)) {
            applyBe(config, blocks.optJSONArray(BE));
        }
        JSONObject water = blocks.optJSONObject(WATER);
        if (followFields.contains(GF_WATER_DAILY)) {
            applyWaterDaily(config, water);
        }
        if (followFields.contains(GF_WATER_TOTAL)) {
            applyWaterTotal(config, water);
        }
        if (followFields.contains(GF_WATER_SPECIAL)) {
            applyWaterSpecial(config, water);
        }
        if (followFields.contains(GF_WATER_REMIND)) {
            applyWaterRemind(config, water);
        }
        if (followFields.contains(GF_WATER_PLAN)) {
            applyWaterPlan(config, water);
        }
    }

    private static void ensureGroupsForFields(DdConfigV2 config, JSONObject blocks,
                                              Set<String> fields) {
        if (fields.contains(GF_BLIND)) {
            ensureArrayGroups(config, blocks.optJSONArray(BLIND));
        }
        if (fields.contains(GF_DAILY_MESSAGE)) {
            ensureArrayGroups(config, blocks.optJSONArray(DAILY_MESSAGE));
        }
        if (fields.contains(GF_EMOTION)) {
            ensureArrayGroups(config, blocks.optJSONArray(EMOTION));
            ensureTargetPlaceholders(config, blocks.optJSONArray(EMOTION));
        }
        if (fields.contains(GF_BE)) {
            ensureArrayGroups(config, blocks.optJSONArray(BE));
            ensureTargetPlaceholders(config, blocks.optJSONArray(BE));
        }
        JSONObject water = blocks.optJSONObject(WATER);
        boolean waterAny = fields.contains(GF_WATER_DAILY) || fields.contains(GF_WATER_TOTAL)
                || fields.contains(GF_WATER_SPECIAL) || fields.contains(GF_WATER_REMIND)
                || fields.contains(GF_WATER_PLAN);
        if (waterAny && water != null) {
            for (String mapName : new String[]{"cooperateWaterList",
                    "cooperateWaterTotalLimitList", "specialWaterList"}) {
                JSONObject map = water.optJSONObject(mapName);
                if (map != null) {
                    java.util.Iterator<String> it = map.keys();
                    while (it.hasNext()) {
                        ensureGroup(config, it.next(), "");
                    }
                }
            }
            JSONArray remind = water.optJSONArray("remindWaterGroups");
            if (remind != null) {
                for (int i = 0; i < remind.length(); i++) {
                    ensureGroup(config, remind.optString(i, ""), "");
                }
            }
            JSONArray targets = water.optJSONArray("targets");
            if (targets != null) {
                for (int i = 0; i < targets.length(); i++) {
                    JSONObject entry = targets.optJSONObject(i);
                    if (entry != null) {
                        ensureGroup(config, entry.optString("cid", ""),
                                entry.optString("name", ""));
                    }
                }
            }
            if (fields.contains(GF_WATER_PLAN)) {
                ensureWaterTargetPlaceholders(config, water);
            }
        }
    }

    private static void resetBlindField(DdConfigV2 config) {
        for (DdConfig.Group group : config.getGroups()) {
            if (group == null) {
                continue;
            }
            group.blindEmotionEnabled = false;
            group.blindTimeRange = "0:00-23:00";
            group.blindEnergy = 99;
            group.blindRegex = DdConfig.DEFAULT_BLIND_REGEX;
        }
    }

    private static void resetDailyMessageField(DdConfigV2 config) {
        for (DdConfig.Group group : config.getGroups()) {
            if (group == null) {
                continue;
            }
            group.dailyMessageEnabled = false;
            group.dailyMessageTimeRange = "01:00-12:00";
            group.dailyMessages = "";
        }
    }

    private static void resetEmotionField(DdConfigV2 config) {
        for (DdConfig.Group group : config.getGroups()) {
            if (group == null || group.targets == null) {
                continue;
            }
            for (DdConfig.Target target : group.targets) {
                if (target != null) {
                    target.energy = 0;
                }
            }
        }
    }

    private static void resetBeField(DdConfigV2 config) {
        for (DdConfig.Group group : config.getGroups()) {
            if (group == null) {
                continue;
            }
            group.beRemindRange = "18:00-23:00";
            group.beRemindMode = "none";
            group.memberRoles = new java.util.LinkedHashMap<>();
            if (group.targets != null) {
                for (DdConfig.Target target : group.targets) {
                    if (target != null) {
                        target.beEmotionEnergy = 0;
                        target.expectGive = 0;
                        target.expectReceive = 0;
                    }
                }
            }
        }
    }

    private static void resetWaterPlanField(DdConfigV2 config) {
        for (DdConfig.Group group : config.getGroups()) {
            if (group == null || group.targets == null) {
                continue;
            }
            for (DdConfig.Target target : group.targets) {
                if (target != null) {
                    target.plannedWater = 0;
                }
            }
        }
    }

    private static void ensureArrayGroups(DdConfigV2 config, JSONArray arr) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject entry = arr.optJSONObject(i);
            if (entry != null) {
                ensureGroup(config, entry.optString("cid", ""), entry.optString("name", ""));
            }
        }
    }

    /**
     * 全局配置页的临时配置对象需要先把全局块里已有 target 还原成占位成员，
     * 再走 apply。账号跟随仍用 apply，保持“不凭空创建账号群/成员”的边界。
     */
    public static void applyForGlobalConfig(DdConfigV2 config, JSONObject blocks,
                                            Set<String> follow) {
        if (config == null || blocks == null || follow == null || follow.isEmpty()) {
            return;
        }
        ensureGroupsForBlocks(config, blocks, follow);
        if (follow.contains(EMOTION)) {
            ensureTargetPlaceholders(config, blocks.optJSONArray(EMOTION));
        }
        if (follow.contains(BE)) {
            ensureTargetPlaceholders(config, blocks.optJSONArray(BE));
        }
        if (follow.contains(WATER)) {
            ensureWaterTargetPlaceholders(config, blocks.optJSONObject(WATER));
        }
        apply(config, blocks, follow);
    }

    private static void ensureGroupsForBlocks(DdConfigV2 config, JSONObject blocks,
                                              Set<String> follow) {
        for (String block : new String[]{BLIND, DAILY_MESSAGE, EMOTION, BE}) {
            if (!follow.contains(block)) {
                continue;
            }
            JSONArray arr = blocks.optJSONArray(block);
            if (arr == null) {
                continue;
            }
            for (int i = 0; i < arr.length(); i++) {
                JSONObject entry = arr.optJSONObject(i);
                if (entry == null) {
                    continue;
                }
                ensureGroup(config, entry.optString("cid", ""), entry.optString("name", ""));
            }
        }
        if (follow.contains(WATER)) {
            JSONObject water = blocks.optJSONObject(WATER);
            if (water != null) {
                for (String mapName : new String[]{"cooperateWaterList",
                        "cooperateWaterTotalLimitList", "specialWaterList"}) {
                    JSONObject map = water.optJSONObject(mapName);
                    if (map != null) {
                        java.util.Iterator<String> it = map.keys();
                        while (it.hasNext()) {
                            ensureGroup(config, it.next(), "");
                        }
                    }
                }
                JSONArray remind = water.optJSONArray("remindWaterGroups");
                if (remind != null) {
                    for (int i = 0; i < remind.length(); i++) {
                        ensureGroup(config, remind.optString(i, ""), "");
                    }
                }
                JSONArray targets = water.optJSONArray("targets");
                if (targets != null) {
                    for (int i = 0; i < targets.length(); i++) {
                        JSONObject entry = targets.optJSONObject(i);
                        if (entry != null) {
                            ensureGroup(config, entry.optString("cid", ""),
                                    entry.optString("name", ""));
                        }
                    }
                }
            }
        }
    }

    private static void ensureGroup(DdConfigV2 config, String cid, String name) {
        if (cid == null || cid.isEmpty() || config == null) {
            return;
        }
        JSONObject lookup = new JSONObject();
        try {
            lookup.put("cid", cid);
        } catch (Throwable ignored) {
            return;
        }
        if (findGroup(config, lookup) != null) {
            return;
        }
        DdConfig.Group group = new DdConfig.Group();
        group.cid = cid;
        group.name = name == null || name.isEmpty() ? cid : name;
        group.enabled = true;
        config.getGroups().add(group);
    }

    private static void ensureWaterTargetPlaceholders(DdConfigV2 config, JSONObject water) {
        if (water == null) {
            return;
        }
        ensureTargetPlaceholders(config, water.optJSONArray("targets"));
    }

    private static void ensureTargetPlaceholders(DdConfigV2 config, JSONArray entries) {
        if (entries == null) {
            return;
        }
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            DdConfig.Group group = findGroup(config, entry);
            if (group == null) {
                continue;
            }
            if (group.targets == null) {
                group.targets = new java.util.ArrayList<>();
            }
            JSONArray targets = entry.optJSONArray("targets");
            if (targets == null) {
                continue;
            }
            for (int j = 0; j < targets.length(); j++) {
                JSONObject t = targets.optJSONObject(j);
                if (t == null || t.optLong("uid", 0L) <= 0L) {
                    continue;
                }
                DdConfig.Target target = findTarget(group, t);
                if (target == null) {
                    target = new DdConfig.Target(t.optLong("uid", 0L),
                            t.optString("name", ""));
                    group.targets.add(target);
                } else if ((target.name == null || target.name.isEmpty())
                        && t.has("name")) {
                    target.name = t.optString("name", "");
                }
            }
        }
    }

    private static void applyBlind(DdConfigV2 config, JSONArray arr) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject entry = arr.optJSONObject(i);
            DdConfig.Group group = findGroup(config, entry);
            if (group == null) {
                continue;
            }
            if (entry.has("blindEmotionEnabled")) {
                group.blindEmotionEnabled = entry.optBoolean("blindEmotionEnabled", false);
            }
            if (entry.has("blindTimeRange")) {
                group.blindTimeRange = entry.optString("blindTimeRange", "");
            }
            if (entry.has("blindEnergy")) {
                group.blindEnergy = entry.optInt("blindEnergy", 0);
            }
            if (entry.has("blindRegex")) {
                group.blindRegex = entry.optString("blindRegex", "");
            }
        }
    }

    private static void applyDailyMessage(DdConfigV2 config, JSONArray arr) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject entry = arr.optJSONObject(i);
            DdConfig.Group group = findGroup(config, entry);
            if (group == null) {
                continue;
            }
            if (entry.has("dailyMessageEnabled")) {
                group.dailyMessageEnabled = entry.optBoolean("dailyMessageEnabled", false);
            }
            if (entry.has("dailyMessageTimeRange")) {
                group.dailyMessageTimeRange = entry.optString("dailyMessageTimeRange", "");
            }
            if (entry.has("dailyMessages")) {
                group.dailyMessages = entry.optString("dailyMessages", "");
            }
        }
    }

    private static void applyEmotion(DdConfigV2 config, JSONArray arr) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject entry = arr.optJSONObject(i);
            DdConfig.Group group = findGroup(config, entry);
            if (group == null) {
                continue;
            }
            JSONArray targets = entry.optJSONArray("targets");
            if (targets == null) {
                continue;
            }
            for (int j = 0; j < targets.length(); j++) {
                JSONObject t = targets.optJSONObject(j);
                DdConfig.Target target = findTarget(group, t);
                if (target != null && t.has("energy")) {
                    target.energy = t.optInt("energy", 0);
                }
            }
        }
    }

    private static void applyBe(DdConfigV2 config, JSONArray arr) {
        if (arr == null) {
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject entry = arr.optJSONObject(i);
            DdConfig.Group group = findGroup(config, entry);
            if (group == null) {
                continue;
            }
            if (entry.has("beRemindRange")) {
                group.beRemindRange = entry.optString("beRemindRange", "");
            }
            if (entry.has("beRemindMode")) {
                group.beRemindMode = entry.optString("beRemindMode", "none");
            }
            if (entry.has("roleGroups")) {
                try {
                    group.roleGroups = JsonUtil.copyMapper().readValue(
                            entry.optJSONArray("roleGroups").toString(),
                            new TypeReference<List<DdConfig.RoleGroup>>() {
                            });
                } catch (Throwable ignored) {
                }
            }
            if (entry.has("memberRoles")) {
                try {
                    group.memberRoles = JsonUtil.copyMapper().readValue(
                            entry.optJSONObject("memberRoles").toString(),
                            new TypeReference<Map<Long, String>>() {
                            });
                } catch (Throwable ignored) {
                }
            }
            JSONArray targets = entry.optJSONArray("targets");
            if (targets == null) {
                continue;
            }
            for (int j = 0; j < targets.length(); j++) {
                JSONObject t = targets.optJSONObject(j);
                DdConfig.Target target = findTarget(group, t);
                if (target == null) {
                    continue;
                }
                if (t.has("beEmotionEnergy")) {
                    target.beEmotionEnergy = t.optInt("beEmotionEnergy", 0);
                }
                if (t.has("expectGive")) {
                    target.expectGive = t.optInt("expectGive", 0);
                }
                if (t.has("expectReceive")) {
                    target.expectReceive = t.optInt("expectReceive", 0);
                }
            }
        }
    }

    private static void applyWater(DdConfigV2 config, JSONObject water) {
        if (water == null) {
            return;
        }
        applyWaterDaily(config, water);
        applyWaterTotal(config, water);
        applyWaterSpecial(config, water);
        applyWaterRemind(config, water);
        applyWaterPlan(config, water);
    }

    private static void applyWaterDaily(DdConfigV2 config, JSONObject water) {
        if (water == null || !water.has("cooperateWaterList")) {
            return;
        }
        try {
            config.getCooperateWaterList().clear();
            config.getCooperateWaterList().putAll(JsonUtil.copyMapper().readValue(
                    water.optJSONObject("cooperateWaterList").toString(),
                    new TypeReference<Map<String, Integer>>() {
                    }));
        } catch (Throwable ignored) {
        }
    }

    private static void applyWaterTotal(DdConfigV2 config, JSONObject water) {
        if (water == null || !water.has("cooperateWaterTotalLimitList")) {
            return;
        }
        try {
            config.getCooperateWaterTotalLimitList().clear();
            config.getCooperateWaterTotalLimitList().putAll(JsonUtil.copyMapper().readValue(
                    water.optJSONObject("cooperateWaterTotalLimitList").toString(),
                    new TypeReference<Map<String, Integer>>() {
                    }));
        } catch (Throwable ignored) {
        }
    }

    private static void applyWaterSpecial(DdConfigV2 config, JSONObject water) {
        if (water == null || !water.has("specialWaterList")) {
            return;
        }
        try {
            config.getSpecialWaterList().clear();
            config.getSpecialWaterList().putAll(JsonUtil.copyMapper().readValue(
                    water.optJSONObject("specialWaterList").toString(),
                    new TypeReference<Map<String, Integer>>() {
                    }));
        } catch (Throwable ignored) {
        }
    }

    private static void applyWaterRemind(DdConfigV2 config, JSONObject water) {
        if (water == null || !water.has("remindWaterGroups")) {
            return;
        }
        try {
            config.getRemindWaterGroups().clear();
            config.getRemindWaterGroups().addAll(JsonUtil.copyMapper().readValue(
                    water.optJSONArray("remindWaterGroups").toString(),
                    new TypeReference<Set<String>>() {
                    }));
        } catch (Throwable ignored) {
        }
    }

    private static void applyWaterPlan(DdConfigV2 config, JSONObject water) {
        if (water == null) {
            return;
        }
        JSONArray targets = water.optJSONArray("targets");
        if (targets == null) {
            return;
        }
        for (int i = 0; i < targets.length(); i++) {
            JSONObject entry = targets.optJSONObject(i);
            if (entry == null) {
                continue;
            }
            DdConfig.Group group = findGroup(config, entry);
            if (group == null) {
                continue;
            }
            DdConfig.Target target = findTarget(group, entry);
            if (target != null && entry.has("plannedWater")) {
                target.plannedWater = entry.optInt("plannedWater", 0);
            }
        }
    }

    private static JSONArray targetsEnergyJson(List<DdConfig.Target> targets) {
        JSONArray arr = new JSONArray();
        try {
            if (targets != null) {
                for (DdConfig.Target target : targets) {
                    if (target == null || target.uid <= 0L) {
                        continue;
                    }
                    JSONObject t = new JSONObject();
                    t.put("uid", target.uid);
                    t.put("name", target.name == null ? "" : target.name);
                    t.put("energy", target.energy);
                    arr.put(t);
                }
            }
        } catch (Throwable ignored) {
        }
        return arr;
    }

    private static JSONArray targetsBeJson(List<DdConfig.Target> targets) {
        JSONArray arr = new JSONArray();
        try {
            if (targets != null) {
                for (DdConfig.Target target : targets) {
                    if (target == null || target.uid <= 0L) {
                        continue;
                    }
                    JSONObject t = new JSONObject();
                    t.put("uid", target.uid);
                    t.put("name", target.name == null ? "" : target.name);
                    t.put("beEmotionEnergy", target.beEmotionEnergy);
                    t.put("expectGive", target.expectGive);
                    t.put("expectReceive", target.expectReceive);
                    arr.put(t);
                }
            }
        } catch (Throwable ignored) {
        }
        return arr;
    }

    private static DdConfig.Group findGroup(DdConfigV2 config, JSONObject entry) {
        if (entry == null) {
            return null;
        }
        String cid = entry.optString("cid", "");
        if (cid.isEmpty()) {
            return null;
        }
        for (DdConfig.Group group : config.getGroups()) {
            if (group != null && cid.equals(group.cid)) {
                return group;
            }
        }
        return null;
    }

    private static DdConfig.Target findTarget(DdConfig.Group group, JSONObject entry) {
        if (group == null || group.targets == null || entry == null) {
            return null;
        }
        long uid = entry.optLong("uid", 0L);
        if (uid <= 0L) {
            return null;
        }
        for (DdConfig.Target target : group.targets) {
            if (target != null && target.uid == uid) {
                return target;
            }
        }
        return null;
    }
}
