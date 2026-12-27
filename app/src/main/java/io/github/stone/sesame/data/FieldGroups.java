package io.github.stone.sesame.data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 字段分组（自 ST 20572 移植）：给模块内字段设置 groupId/groupName，供设置页分组显示。
 * 数据表自 ST 20572 的 FieldGroups.smali 迁入（AntForestV2 11 组、AntFarm 1 组）。
 */
public final class FieldGroups {

    private static final Map<String, List<Group>> GROUPS = new LinkedHashMap<>();
    private static final Map<String, List<String>> CHOICE_AS_SWITCH = new LinkedHashMap<>();

    static {
        // AntForestV2 子分组（自 ST FieldGroups 迁入）
        // AntForestV2
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("card_use", "卡券使用", java.util.Arrays.asList("continuousUseDoubleClick","continuousUseStealthCard","continuousUseShieldHour","smartUseRobExpandCard","robExpandCardPlanMode","robExpandCardMaxRouteDays","robExpandCardLimits")));
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("return_water", "返水", java.util.Arrays.asList("returnWater10","returnWater18","returnWater33")));
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("water_friend", "浇水", java.util.Arrays.asList("waterFriendType","waterFriendList","waterFriendEnergySendChat","waterFriendEnergyFirst","doubleWaterFriendEnergy")));
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("whack_mole", "6秒拼手速", java.util.Arrays.asList("whackModeName","whackModeGames","whackModeCount","earliestwhackMoleTime")));
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("energy_rain", "能量雨", java.util.Arrays.asList("energyRain","giveEnergyRainList","useEnergyRainLimit")));
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("protect_area", "保护地巡航", java.util.Arrays.asList("userPatrol","combineAnimalPiece","consumeAnimalPropType","monopolyDispatchPriority","monopolyContinuousDispatch","monopolyMaxEnergyDispatch","monopolyPatrol","monopolyAnimalEnergy","monopolyTasks","newMonopolyExchangeTree","preNewMonopolyExchangeTree","switchNewMonopolyMap","AutoMonopolyTaskList","MonopolyTaskList")));
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("vitality", "活力值", java.util.Arrays.asList("vitalityExchangeBenefit","vitality_ExchangeBenefitList","AutoAntForestVitalityTaskList","AntForestVitalityTaskList")));
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("team_water", "合种浇水", java.util.Arrays.asList("partnerteamWater","partnerteamWaterNum","partnerteamWaterMax","loveteamWater","loveteamWaterNum")));
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("forest_hunt", "森林寻宝", java.util.Arrays.asList("ForestHunt","AutoAntForestHuntTaskList","AntForestHuntTaskList","ForestHuntDraw")));
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("dress", "装扮保护", java.util.Arrays.asList("dress","dressDetailList","dressDetailListClear")));
        GROUPS.computeIfAbsent("AntForestV2", k -> new ArrayList<>()).add(
            new Group("misc_task", "其它任务", java.util.Arrays.asList("receiveForestTaskAward","collectGiftBox","medicalHealth","greenLife","greenRent","readForest","youthPrivilege")));
        // AntFarm
        GROUPS.computeIfAbsent("AntFarm", k -> new ArrayList<>()).add(
            new Group("chicken", "小鸡互动", java.util.Arrays.asList("recallAnimalType","feedAnimal","feedFriendAnimal","feedFriendAnimalList","hireAnimalType","hireAnimalList","sendBackAnimalType","sendBackAnimalWay","sendFriendList","notifyFriendType","notifyFriendList")));

        // v21181：浇水 | 动作 不再用「开关+选项」二合一（关=0/开=1 会丢掉已选克数），
        // 改为普通 5 档弹窗（不浇水/10克/18克/33克/66克），选什么存什么。
        // CHOICE_AS_SWITCH 机制保留，暂无字段使用。
    }

    private FieldGroups() {
    }

    public static void apply(ModelConfig modelConfig) {
        if (modelConfig == null) {
            return;
        }
        ModelFields fields = modelConfig.getFields();
        if (fields == null || fields.isEmpty()) {
            return;
        }
        List<Group> groups = GROUPS.get(modelConfig.getCode());
        if (groups != null) {
            for (Group group : groups) {
                for (String code : group.fields) {
                    ModelField<?> field = fields.get(code);
                    if (field != null) {
                        field.setGroupId(group.id);
                        field.setGroupName(group.name);
                    }
                }
            }
        }
        List<String> switches = CHOICE_AS_SWITCH.get(modelConfig.getCode());
        if (switches != null) {
            for (String code : switches) {
                ModelField<?> field = fields.get(code);
                if (field != null) {
                    field.setChoiceAsSwitch(true);
                }
            }
        }
    }

    public static final class Group {
        public final String id;
        public final String name;
        public final List<String> fields;

        public Group(String id, String name, List<String> fields) {
            this.id = id;
            this.name = name;
            this.fields = fields == null ? Collections.emptyList() : fields;
        }
    }
}
