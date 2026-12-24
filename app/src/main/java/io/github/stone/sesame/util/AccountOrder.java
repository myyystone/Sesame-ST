package io.github.stone.sesame.util;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 账号展示顺序的共用来源：配置页排序（config/config_page_account_order.json 的 order 数组）。
 * 配置页账号列表、账号概况表格、首页数据统计账号切换统一用这里，保证三处顺序一致。
 * 规则：按 order 中仍存在的账号顺序；已删除账号忽略；没排过序的账号按 uid 升序追加到末尾（确定性兜底）。
 * 钉钉侧另有 dd_account_order.json，不走这里。
 */
public final class AccountOrder {
    public static final String FILE_NAME = "config_page_account_order.json";

    private AccountOrder() {
    }

    /** 仍存在的账号目录 uid，按 uid 升序（确定性兜底） */
    public static List<String> existingUids() {
        List<String> list = new ArrayList<>();
        try {
            File[] dirs = FileUtil.CONFIG_DIRECTORY_FILE.listFiles();
            if (dirs != null) {
                for (File dir : dirs) {
                    if (dir == null || !dir.isDirectory()) {
                        continue;
                    }
                    String uid = dir.getName();
                    if (uid.matches("\\d{10,20}")) {
                        list.add(uid);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        Collections.sort(list);
        return list;
    }

    /** 配置页排序优先的账号 uid 顺序；未排序过/新账号按 uid 升序追加末尾 */
    public static List<String> orderedUids() {
        List<String> existing = existingUids();
        List<String> ordered = new ArrayList<>();
        try {
            File f = new File(FileUtil.CONFIG_DIRECTORY_FILE, FILE_NAME);
            if (f.exists()) {
                String text = FileUtil.readFromFile(f);
                if (text != null && !text.trim().isEmpty()) {
                    JSONArray arr = new JSONObject(text).optJSONArray("order");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            String uid = arr.optString(i, "");
                            if (existing.contains(uid) && !ordered.contains(uid)) {
                                ordered.add(uid);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        for (String uid : existing) {
            if (!ordered.contains(uid)) {
                ordered.add(uid);
            }
        }
        return ordered;
    }
}
