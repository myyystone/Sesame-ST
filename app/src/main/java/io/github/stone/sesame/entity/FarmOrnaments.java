package io.github.stone.sesame.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.util.idMap.FarmOrnamentsIdMap;

public class FarmOrnaments extends IdAndName{

    public FarmOrnaments(String i, String n) {
        id = i;
        name = n;
    }

    public static List<FarmOrnaments> getList() {
        List<FarmOrnaments> list = new ArrayList<>();
        // 全局配置页显示所有账号的交集（空则前 3 套）；单账号页显示该账号自己的
        Map<String, String> map = io.github.stone.sesame.util.idMap.AccountOrnamentsOverride.isActive()
                ? io.github.stone.sesame.util.idMap.AccountOrnamentsOverride.getMap()
                : FarmOrnamentsIdMap.getMap();
        for (Map.Entry<String, String> entry : map.entrySet()) {
            list.add(new FarmOrnaments(entry.getKey(), entry.getValue()));
        }
        return list;
    }
}
