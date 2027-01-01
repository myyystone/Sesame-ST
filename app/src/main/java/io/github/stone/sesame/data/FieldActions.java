package io.github.stone.sesame.data;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 字段分类（数据来源 assets/field_actions.json，v20817）：
 *  - SETTINGS：设置项，不进执行候选，也不参与"未勾选即关闭"
 *  - ACTION_CHOICES：动作型 Choice 字段 → 不执行时临时置为的选项编号
 */
public final class FieldActions {

    private static final Set<String> SETTINGS = new HashSet<>(Arrays.asList(
            "AntDodo|AutoAntDodoTaskList", "AntDodo|useUniversalCardBookCollectedhasCollected", "AntDodo|useMaxExchangeFriendCard",
            "AntFarm|AutoAntFarmDoFarmTaskList", "AntFarm|AutoAntFarmChickenChefTaskList", "AntFarm|AutoAntFarmDrawMachineTaskList",
            "AntFarm|enableSleep", "AntForestV2|balanceNetworkDelay", "AntForestV2|findEnergy", "AntForestV2|continuousUseDoubleClick",
            "AntForestV2|continuousUseStealthCard", "AntForestV2|smartUseRobExpandCard", "AntForestV2|waterFriendEnergySendChat",
            "AntForestV2|waterFriendEnergyFirst", "AntForestV2|doubleWaterFriendEnergy", "AntForestV2|monopolyContinuousDispatch",
            "AntForestV2|monopolyMaxEnergyDispatch", "AntForestV2|preNewMonopolyExchangeTree", "AntForestV2|AutoMonopolyTaskList",
            "AntForestV2|AutoAntForestVitalityTaskList", "AntForestV2|AutoAntForestHuntTaskList", "AntMember|AutoAntMemberTaskList",
            "AntMember|AutoMemberCreditSesameTaskList", "AntOcean|AutoAntOceanAntiepTaskList", "AntOcean|AutoAntOceanFishBlackList",
              "AntOrchard|AutoAntOrchardTaskList", "AntOrchard|AutoAntOrchardDrawTaskList", "GoldenBeansModule|AutoGoldenBeansTaskList",
            "AntOrchard|useBatchSpread", "AntOrchard|spreadMode", "AntOrchard|orchardChangeSeed",
            "AntOrchard|orchardRabbitGain", "AntOrchard|orchardTeamIntimacy", "AntOrchard|orchardVisitAward",
            "AntOrchard|orchardLinkCuisine", "AntOrchard|orchardLimitedTimeChallenge", "AntOrchard|orchardSubplotsTask",
            "AntOrchard|orchardExtraAd", "AntOrchard|orchardFertilizerPackAd", "AntOrchard|orchardManureTask",
            "AntSports|AutoAntSportsTaskList",
            "AntStall|AutoAntStallTaskList", "AntStall|doTaskOnce", "FriendModel|shieldEnable",
            "FriendModel|weekEnable", "FriendModel|avgEnable", "FriendModel|totalEnable",
            "FriendModel|addPreview", "FriendModel|addSourcePk", "FriendModel|addSourcePvp",
            "FriendModel|addSourceFish",
            "OtherTask|animalGuessBet", "OtherTask|animalGuessBetLimit", "OtherTask|animalGuessPick"
    ));

    private static final Map<String, Integer> ACTION_CHOICES = new HashMap<>();

    static {
        ACTION_CHOICES.put("AntForestV2|waterFriendType", 0);
        ACTION_CHOICES.put("AntForestV2|helpFriendCollectType", 0);
        ACTION_CHOICES.put("AntForestV2|consumeAnimalPropType", 0);
        ACTION_CHOICES.put("AntDodo|collectToFriendType", 0);
        ACTION_CHOICES.put("AntFarm|hireAnimalType", 0);
        ACTION_CHOICES.put("AntFarm|sendBackAnimalType", 0);
        ACTION_CHOICES.put("AntFarm|notifyFriendType", 0);
        ACTION_CHOICES.put("AntFarm|recallAnimalType", 3);
        ACTION_CHOICES.put("AntStall|openShopType", 0);
        ACTION_CHOICES.put("AntStall|pasteTicketType", 0);
        ACTION_CHOICES.put("AntStall|throwManureType", 0);
        ACTION_CHOICES.put("AntStall|inviteOpenShopType", 0);
        ACTION_CHOICES.put("AntOcean|cleanOceanType", 0);
        ACTION_CHOICES.put("ProtectEcology|protectMarathonType", 0);
        ACTION_CHOICES.put("ProtectEcology|protectNewAncientTreeType", 0);
    }

    private FieldActions() {
    }

    public static boolean isSetting(String modelCode, String fieldCode) {
        if (modelCode == null || fieldCode == null) {
            return false;
        }
        return SETTINGS.contains(modelCode + "|" + fieldCode);
    }

    public static boolean isActionChoice(String modelCode, String fieldCode) {
        if (modelCode == null || fieldCode == null) {
            return false;
        }
        return ACTION_CHOICES.containsKey(modelCode + "|" + fieldCode);
    }

    /** 不执行时对应的选项编号；-1 表示不是动作型 Choice。 */
    public static int disabledValue(String modelCode, String fieldCode) {
        if (modelCode == null || fieldCode == null) {
            return -1;
        }
        Integer v = ACTION_CHOICES.get(modelCode + "|" + fieldCode);
        return v == null ? -1 : v;
    }
}
