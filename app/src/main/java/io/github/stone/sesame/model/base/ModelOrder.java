package io.github.stone.sesame.model.base;

import java.util.ArrayList;
import java.util.List;

import io.github.stone.sesame.data.Model;
import io.github.stone.sesame.model.extensions.ExtensionsHandle;
import io.github.stone.sesame.model.task.antDodo.AntDodo;
import io.github.stone.sesame.model.task.antFarm.AntFarm;
import io.github.stone.sesame.model.task.antForest.AntForestV2;

import io.github.stone.sesame.model.task.friend.FriendModel;

import io.github.stone.sesame.model.task.antMember.AntMember;
import io.github.stone.sesame.model.task.goldenBeans.GoldenBeansModule;
import io.github.stone.sesame.model.task.antOcean.AntOcean;
import io.github.stone.sesame.model.task.antOrchard.AntOrchard;
import io.github.stone.sesame.model.task.antSports.AntSports;
import io.github.stone.sesame.model.task.antStall.AntStall;
import io.github.stone.sesame.model.task.greenFinance.GreenFinance;
import io.github.stone.sesame.model.task.otherTask.OtherTask;
import io.github.stone.sesame.model.task.protectEcology.ProtectEcology;
import lombok.Getter;

public class ModelOrder {

    @Getter
    private static final List<Class<? extends Model>> clazzList = new ArrayList<>();

    static {
        clazzList.add(AntForestV2.class);
        clazzList.add(FriendModel.class);
        clazzList.add(AntFarm.class);
        clazzList.add(AntStall.class);
        clazzList.add(AntOrchard.class);
        clazzList.add(ProtectEcology.class);
        clazzList.add(AntDodo.class);
        clazzList.add(AntOcean.class);
        clazzList.add(AntSports.class);
        clazzList.add(AntMember.class);
        // 放在农场、会员之后：保留“先农场用肥料、先会员炼金，再用剩余资源换金豆”的资源顺序。
        clazzList.add(GoldenBeansModule.class);
        clazzList.add(GreenFinance.class);
        clazzList.add(OtherTask.class);

        ExtensionsHandle.handleAlphaRequest("ModelOrder", "addExtensionsClass", clazzList);
    }
}
