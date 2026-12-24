package io.github.stone.sesame.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.idMap.AntMemberTaskListMap;
import io.github.stone.sesame.util.idMap.ForestHuntIdMap;
import io.github.stone.sesame.util.idMap.MemberCreditSesameTaskListMap;

public class AlipayAntMemberTaskList extends IdAndName {
    private static List<AlipayAntMemberTaskList> list;

    public AlipayAntMemberTaskList(String i, String n, String iconUrl) {
        id = i;
        name = n;
    icon = iconUrl;
    }

    public static List<AlipayAntMemberTaskList> getList() {
        if (list == null) {
            list = new ArrayList<>();
            for (Map.Entry<String, String> entry : AntMemberTaskListMap.getMap().entrySet()) {
                list.add(new AlipayAntMemberTaskList(entry.getKey(), entry.getKey(), entry.getValue()));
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

}
