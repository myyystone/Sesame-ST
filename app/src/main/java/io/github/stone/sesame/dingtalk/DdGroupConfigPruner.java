package io.github.stone.sesame.dingtalk;

import android.text.TextUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.github.stone.sesame.data.ModelField;

/**
 * 清理已不在账号群列表中的群设置。
 *
 * <p>只在调用方拿到“成功且非空”的群列表后调用；空列表/查询失败不能清理。
 * 账号独立的群配置直接删；账号正在跟随全局的群配置块先转成账号独立副本，
 * 再删掉已退出群，避免影响其它账号或重新加群时旧设置复活。</p>
 *
 * <p>v21139 起：群列表可能因刚切号/刚启动拿到不完整结果，
 * “普通对账清理”（explicitRemoved=false）只清 群配置 entries 与独立的 免打扰/退群 名单，
 * <b>不再</b>自动删 日浇/总浇/专列/提醒群 这四个手工浇水列表；
 * 这四个列表只在明确知道某群已退出时（失效群检测 130003 确认 / 批量退群成功，explicitRemoved=true）
 * 才按该 cid 删除。</p>
 */
public final class DdGroupConfigPruner {

    private DdGroupConfigPruner() {
    }

    public static int pruneCurrent(Set<String> liveGroups) {
        return pruneAccount(DdGroupCache.currentAccountKey(), liveGroups);
    }

    /**
     * 明确知道某些群已退出（例如批量退群成功）时使用；即使这是最后一个群也清理。
     */
    public static int pruneRemoved(Set<String> removedCids) {
        if (removedCids == null || removedCids.isEmpty()) {
            return 0;
        }
        return pruneInternal(DdGroupCache.currentAccountKey(), removedCids, true);
    }

    /**
     * @return 清理掉的旧配置 key 数量；群列表为空/为空快照时返回 0 不误删。
     */
    public static int pruneAccount(String accountId, Set<String> liveGroups) {
        if (accountId == null || accountId.trim().isEmpty()
                || liveGroups == null || liveGroups.isEmpty()) {
            return 0;
        }
        return pruneInternal(accountId, liveGroups, false);
    }

    private static int pruneInternal(String accountId, Set<String> referenceCids,
                                     boolean explicitRemoved) {
        if (accountId == null || accountId.trim().isEmpty()) {
            return 0;
        }
        if (referenceCids == null || referenceCids.isEmpty()) {
            return 0;
        }
        String key = accountId.trim();
        if (!DdConfigV2.getUserConfigFile(key).isFile()) {
            return 0;
        }
        DdConfigV2 config;
        try {
            config = DdConfigV2.load(key);
        } catch (Throwable t) {
            return 0;
        }
        if (config == null) {
            return 0;
        }

        // 各账号独立的 免打扰/退群 名单；跟随全局的字段不归账号文件管，跳过（避免误改/误导日志）
        boolean muteIndependent = !DdGlobalConfig.isInherit(key, DdConfigV2.F_MUTE_GROUPS);
        boolean quitIndependent = !DdGlobalConfig.isInherit(key, DdConfigV2.F_QUIT_GROUPS);

        Set<String> groupKeys = new LinkedHashSet<>();
        if (explicitRemoved) {
            // 明确退出的群：可以把手工浇水列表里的该群一起清掉
            groupKeys.addAll(config.getCooperateWaterList().keySet());
            groupKeys.addAll(config.getCooperateWaterTotalLimitList().keySet());
            groupKeys.addAll(config.getSpecialWaterList().keySet());
            groupKeys.addAll(config.getRemindWaterGroups());
        }
        for (DdConfig.Group group : config.getGroups()) {
            if (group != null && !TextUtils.isEmpty(group.cid)) {
                groupKeys.add(group.cid);
            }
        }
        Set<String> allKeys = new LinkedHashSet<>(groupKeys);
        if (muteIndependent) {
            allKeys.addAll(listValue(config, DdConfigV2.F_MUTE_GROUPS));
        }
        if (quitIndependent) {
            allKeys.addAll(listValue(config, DdConfigV2.F_QUIT_GROUPS));
        }

        Set<String> missing = new LinkedHashSet<>();
        if (explicitRemoved) {
            // 批量退群明确给出的 cid：只删这些，绝不因为 live 为空而扩大成全量清理。
            for (String cid : referenceCids) {
                if (!TextUtils.isEmpty(cid) && allKeys.contains(cid)) {
                    missing.add(cid);
                }
            }
        } else {
            for (String cid : allKeys) {
                if (!referenceCids.contains(cid)) {
                    missing.add(cid);
                }
            }
        }
        if (missing.isEmpty()) {
            return 0;
        }

        java.io.File backup = DdConfigBackup.backupAccount(key);
        if (backup == null) {
            DdRuntime.log("清理", "群配置清理中止: DD配置备份失败 account=" + key);
            return 0;
        }

        if (explicitRemoved) {
            // 只有明确退出的群才从手工浇水列表里删（普通对账不碰这些列表）
            for (String cid : missing) {
                config.getCooperateWaterList().remove(cid);
                config.getCooperateWaterTotalLimitList().remove(cid);
                config.getSpecialWaterList().remove(cid);
                config.getRemindWaterGroups().remove(cid);
            }
        }
        for (int i = config.getGroups().size() - 1; i >= 0; i--) {
            DdConfig.Group group = config.getGroups().get(i);
            if (group == null || TextUtils.isEmpty(group.cid)
                    || missing.contains(group.cid)) {
                config.getGroups().remove(i);
            }
        }
        if (muteIndependent) {
            pruneListField(config, DdConfigV2.F_MUTE_GROUPS, missing);
        }
        if (quitIndependent) {
            pruneListField(config, DdConfigV2.F_QUIT_GROUPS, missing);
        }

        boolean saved = config.save(key);
        DdRuntime.log("清理", "群配置清理 account=" + key
                + (explicitRemoved ? " 类型=明确退出" : " 类型=普通对账") + " 清除=" + missing.size()
                + " 备份=" + backup.getAbsolutePath()
                + " saved=" + saved);
        return missing.size();
    }

    private static List<String> listValue(DdConfigV2 config, String code) {
        List<String> out = new ArrayList<>();
        ModelField<?> field = config == null ? null : config.get(code);
        Object value = field == null ? null : field.getValue();
        if (value instanceof List) {
            for (Object item : (List<?>) value) {
                if (item != null) {
                    out.add(String.valueOf(item));
                }
            }
        }
        return out;
    }

    private static void pruneListField(DdConfigV2 config, String code, Set<String> missing) {
        ModelField<?> field = config == null ? null : config.get(code);
        if (field == null) {
            return;
        }
        List<String> remaining = new ArrayList<>();
        for (String cid : listValue(config, code)) {
            if (!missing.contains(cid)) {
                remaining.add(cid);
            }
        }
        field.setConfigValue(TextUtils.join(",", remaining));
    }
}
