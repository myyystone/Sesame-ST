package io.github.stone.sesame.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.stone.sesame.util.idMap.GoldenBeansMallItemMap;

/**
 * 金豆商城可兑权益候选（key/value 均为商品名 spuName）。
 * <p>候选池来自服务端商品列表，全局共享一份；配置页「商城可兑列表」从本实体取可选项。
 * 与 {@link AlipayGoldenBeansTaskList} 不同，这里没有任务图标，name 即商品名。
 */
public class AlipayGoldenBeansMallItem extends IdAndName {
    private static List<AlipayGoldenBeansMallItem> list;

    public AlipayGoldenBeansMallItem(String i, String n) {
        id = i;
        name = n;
    }

    public static List<AlipayGoldenBeansMallItem> getList() {
        if (list == null) {
            list = new ArrayList<>();
            for (Map.Entry<String, String> entry : GoldenBeansMallItemMap.getMap().entrySet()) {
                list.add(new AlipayGoldenBeansMallItem(entry.getKey(), entry.getKey()));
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

    /** 任务进程/跨界面同步候选后，清理静态缓存，下次取列表时重新按 Map 构建 */
    public static void clear() {
        list = null;
    }
}
