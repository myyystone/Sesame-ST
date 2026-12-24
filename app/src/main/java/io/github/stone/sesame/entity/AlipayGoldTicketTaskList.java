package io.github.stone.sesame.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.stone.sesame.util.idMap.GoldTicketTaskListMap;

/**
 * 黄金票任务候选（key/value 均为任务标题 title）。
 * <p>候选来自黄金票首页/福利中心任务列表，落盘根目录 {@code GoldTicketTask.json}（全局共享一份），
 * 配置页「黄金票任务 | 黑名单列表」从本实体取可选项。移植自 Love 1.6.4（C0022）。
 */
public class AlipayGoldTicketTaskList extends IdAndName {
    private static List<AlipayGoldTicketTaskList> list;

    public AlipayGoldTicketTaskList(String i, String n) {
        id = i;
        name = n;
    }

    public static List<AlipayGoldTicketTaskList> getList() {
        if (list == null) {
            list = new ArrayList<>();
            for (Map.Entry<String, String> entry : GoldTicketTaskListMap.getMap().entrySet()) {
                list.add(new AlipayGoldTicketTaskList(entry.getKey(), entry.getValue()));
            }
        }
        return list;
    }

    public static void remove(String id) {
        getList();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) {
                list.remove(i);
                break;
            }
        }
    }

    /** 候选列表变化后调用，让配置页下次读取时重建选项 */
    public static void clear() {
        list = null;
    }
}
