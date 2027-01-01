package io.github.stone.sesame.model.task.goldenBeans;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import io.github.stone.sesame.data.ConfigV2;
import io.github.stone.sesame.data.ModelFields;
import io.github.stone.sesame.data.ModelGroup;
import io.github.stone.sesame.data.modelFieldExt.BooleanModelField;
import io.github.stone.sesame.data.modelFieldExt.IntegerModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectAndCountModelField;
import io.github.stone.sesame.data.modelFieldExt.SelectModelField;
import io.github.stone.sesame.data.task.ModelTask;
import io.github.stone.sesame.entity.AlipayGoldenBeansMallItem;
import io.github.stone.sesame.entity.AlipayGoldenBeansTaskList;
import io.github.stone.sesame.model.task.antMember.SesameAlchemy;
import io.github.stone.sesame.model.task.antOrchard.GoldenBean;
import io.github.stone.sesame.model.task.antOrchard.GoldenBeanRpcCall;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.MessageUtil;
import io.github.stone.sesame.util.Status;
import io.github.stone.sesame.util.TaskIconUtil;
import io.github.stone.sesame.util.idMap.GoldenBeansTaskListMap;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 金豆独立模块：只负责金豆与炼金金豆的入口、字段、调度和黑名单归属。
 * 业务核心仍复用与 GR 2.1.6 一致的 GoldenBean / GoldenBeanRpcCall 和 SesameAlchemy 金豆段，
 * 不搬回 Love/P16 的旧独立金豆框架。
 */
public class GoldenBeansModule extends ModelTask {
    private static final String TAG = GoldenBeansModule.class.getSimpleName();
    private static final String INIT_FLAG = "BlackList::initGoldenBeans";

    private BooleanModelField goldenBeans;
    private BooleanModelField goldenBeansTask;
    private BooleanModelField AutoGoldenBeansTaskList;
    private SelectModelField GoldenBeansTaskList;
    private BooleanModelField GoldenBeansGameCenter;
    private BooleanModelField goldenBeansMallExchange;
    private SelectAndCountModelField GoldenBeansMallItemList;
    private BooleanModelField goldenBeanExchangeManure;
    private IntegerModelField goldenBeanDailyManureLimit;
    private IntegerModelField goldenBeanReserveManure;

    private BooleanModelField sesameAlchemyGoldenBean;
    private BooleanModelField sesameAlchemyGoldBeanGame;
    private BooleanModelField sesameAlchemyBeanExchange;
    private IntegerModelField sesameAlchemyBeanLimit;
    private IntegerModelField sesameAlchemyReserveZml;

    @Override
    public String getName() {
        return "金豆";
    }

    @Override
    public ModelGroup getGroup() {
        return ModelGroup.GOLDENBEANS;
    }

    @Override
    public ModelFields getFields() {
        ModelFields modelFields = new ModelFields();
        modelFields.addField(goldenBeans = new BooleanModelField("goldenBeans", "金豆夺宝 | 开启", false));
        modelFields.addField(goldenBeansTask = new BooleanModelField("goldenBeansTask", "金豆完成任务领奖 | 开启", false));
        modelFields.addField(AutoGoldenBeansTaskList = new BooleanModelField("AutoGoldenBeansTaskList", "金豆任务 | 推荐黑白名单", true));
        modelFields.addField(GoldenBeansTaskList = new SelectModelField("GoldenBeansTaskList", "金豆任务 | 黑名单列表", new LinkedHashSet<>(), AlipayGoldenBeansTaskList::getList));
        modelFields.addField(GoldenBeansGameCenter = new BooleanModelField("GoldenBeansGameCenter", "农场金豆乐园 | 游戏宝箱", true));
        modelFields.addField(goldenBeansMallExchange = new BooleanModelField("goldenBeansMallExchange", "金豆夺宝 | 商城兑换权益", false));
        modelFields.addField(GoldenBeansMallItemList = new SelectAndCountModelField("GoldenBeansMallItemList", "金豆夺宝 | 商城可兑列表", new LinkedHashMap<>(), AlipayGoldenBeansMallItem::getList, "请填写每日兑换次数(0为不限)"));
        modelFields.addField(goldenBeanExchangeManure = new BooleanModelField("goldenBeanExchangeManure", "金豆夺宝 | 肥料换金豆", false));
        modelFields.addField(goldenBeanDailyManureLimit = new IntegerModelField("goldenBeanDailyManureLimit", "金豆夺宝 | 当日兑换肥料上限(0不限制)", 0, 0, null));
        modelFields.addField(goldenBeanReserveManure = new IntegerModelField("goldenBeanReserveManure", "金豆夺宝 | 剩余肥料下限(0不限制)", 0, 0, null));

        modelFields.addField(sesameAlchemyGoldenBean = new BooleanModelField("sesameAlchemyGoldenBean", "炼金金豆 | 任务签到领奖", false));
        modelFields.addField(sesameAlchemyGoldBeanGame = new BooleanModelField("sesameAlchemyGoldBeanGame", "芝麻信用 | 金豆夺宝小游戏", false));
        modelFields.addField(sesameAlchemyBeanExchange = new BooleanModelField("sesameAlchemyBeanExchange", "炼金金豆 | 芝麻粒换金豆", false));
        modelFields.addField(sesameAlchemyBeanLimit = new IntegerModelField("sesameAlchemyBeanLimit", "炼金金豆 | 当日兑换芝麻粒上限(0不限制)", 0, 0, null));
        modelFields.addField(sesameAlchemyReserveZml = new IntegerModelField("sesameAlchemyReserveZml", "炼金金豆 | 剩余芝麻粒下限(0不限制)", 0, 0, null));

        // 保留原农场的父子关系：金豆夺宝关闭时，子项在界面上收起。
        goldenBeansTask.setParentCode("goldenBeans");
        AutoGoldenBeansTaskList.setParentCode("goldenBeans");
        GoldenBeansTaskList.setParentCode("goldenBeans");
        GoldenBeansGameCenter.setParentCode("goldenBeans");
        goldenBeansMallExchange.setParentCode("goldenBeans");
        GoldenBeansMallItemList.setParentCode("goldenBeans");
        goldenBeanExchangeManure.setParentCode("goldenBeans");
        goldenBeanDailyManureLimit.setParentCode("goldenBeans");
        goldenBeanReserveManure.setParentCode("goldenBeans");
        return modelFields;
    }

    @Override
    public Boolean check() {
        return Boolean.TRUE.equals(goldenBeans.getValue())
                || Boolean.TRUE.equals(goldenBeansTask.getValue())
                || Boolean.TRUE.equals(sesameAlchemyGoldenBean.getValue())
                || Boolean.TRUE.equals(sesameAlchemyGoldBeanGame.getValue())
                || Boolean.TRUE.equals(sesameAlchemyBeanExchange.getValue());
    }

    @Override
    public void run() {
        try {
            if (!Status.hasFlagToday(INIT_FLAG)) {
                initGoldenBeansTaskListMap(Boolean.TRUE.equals(goldenBeansTask.getValue()),
                        Boolean.TRUE.equals(AutoGoldenBeansTaskList.getValue()));
                Status.flagToday(INIT_FLAG);
            }

            // 农场金豆夺宝：保留“总开关关、任务开关开时只领奖”的旧语义。
            if (Boolean.TRUE.equals(goldenBeans.getValue())) {
                new GoldenBean().run(
                        Boolean.TRUE.equals(goldenBeansTask.getValue()),
                        GoldenBeansTaskList.getValue(),
                        Boolean.TRUE.equals(GoldenBeansGameCenter.getValue()),
                        Boolean.TRUE.equals(goldenBeanExchangeManure.getValue()),
                        intValue(goldenBeanReserveManure),
                        intValue(goldenBeanDailyManureLimit),
                        Boolean.TRUE.equals(goldenBeansMallExchange.getValue()),
                        GoldenBeansMallItemList.getValue());
            } else if (Boolean.TRUE.equals(goldenBeansTask.getValue())) {
                GoldenBean.runClaimOnly();
            }

            // 炼金金豆：接口仍是 MASTER/ZHIMA 两套，只统一入口、开关、黑名单和日志。
            boolean doTask = Boolean.TRUE.equals(sesameAlchemyGoldenBean.getValue());
            boolean doGame = Boolean.TRUE.equals(sesameAlchemyGoldBeanGame.getValue());
            boolean doExchange = Boolean.TRUE.equals(sesameAlchemyBeanExchange.getValue());
            SesameAlchemy.setZhimaGameEnabled(doGame);
            if (doTask || doGame || doExchange) {
                SesameAlchemy.runGoldenBean(doTask, GoldenBeansTaskList.getValue(), doExchange,
                        intValue(sesameAlchemyBeanLimit), intValue(sesameAlchemyReserveZml));
            }
        } catch (Throwable t) {
            Log.error(TAG, "run err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private static int intValue(IntegerModelField field) {
        Integer value = field == null ? null : field.getValue();
        return value == null ? 0 : value;
    }

    /**
     * 同步金豆任务列表和推荐黑名单。只在本模块首次运行时执行一次，
     * 旧农场模块的同名功能已移除，避免重复执行。
     */
    private void initGoldenBeansTaskListMap(boolean goldenBeansTask, boolean autoBlackList) {
        try {
            GoldenBeansTaskListMap.load();
            Set<String> blackList = new HashSet<>();
            blackList.add("逛一逛快手");
            blackList.add("到店支付1笔");
            blackList.add("四季物语合成20次");
            blackList.add("余额宝攒钱满1000元");
            blackList.add("线上支付1笔");
            blackList.add("逛一逛淘宝拍照");
            blackList.add("每日福利：肥料兑换支金豆");
            blackList.add("逛一逛淘宝闪购");
            blackList.add("支付宝旧衣回收1次");
            for (String task : blackList) {
                GoldenBeansTaskListMap.add(task, "");
            }

            if (goldenBeansTask) {
                String indexStr = GoldenBeanRpcCall.index();
                JSONObject index = new JSONObject(indexStr);
                if (!MessageUtil.checkResultCode(TAG, index)) {
                    return;
                }
                addTasksToMap(index.optJSONArray("taskList"));
                addTasksToMap(index.optJSONArray("farmTaskList"));
                GoldenBeansTaskListMap.save();
                Log.goldenBeans("同步任务🉑金豆任务列表");

                if (autoBlackList) {
                    ConfigV2 config = ConfigV2.INSTANCE;
                    ModelFields fields = config.getModelFieldsMap().get("GoldenBeansModule");
                    SelectModelField taskList = fields == null ? null : (SelectModelField) fields.get("GoldenBeansTaskList");
                    if (taskList == null) {
                        return;
                    }
                    Set<String> currentValues = taskList.getValue();
                    if (currentValues != null) {
                        for (String task : blackList) {
                            if (!currentValues.contains(task)) {
                                taskList.add(task, 0);
                            }
                        }
                    }
                    if (ConfigV2.save(UserIdMap.getCurrentUid(), false)) {
                        Log.goldenBeans("黑白名单🈲金豆任务自动设置: " + taskList.getValue());
                    } else {
                        Log.goldenBeans("金豆任务黑白名单设置失败");
                        Log.error("金豆任务黑白名单设置失败");
                    }
                }
            }
        } catch (Throwable t) {
            Log.error(TAG, "initGoldenBeansTaskListMap err:");
            Log.printStackTrace(TAG, t);
        }
    }

    private static void addTasksToMap(JSONArray taskList) {
        if (taskList == null) {
            return;
        }
        for (int i = 0; i < taskList.length(); i++) {
            JSONObject taskInfo = taskList.optJSONObject(i);
            JSONObject display = taskInfo == null ? null : taskInfo.optJSONObject("taskDisplayConfig");
            if (display == null) {
                continue;
            }
            String title = display.optString("title");
            if (!title.isEmpty()) {
                GoldenBeansTaskListMap.add(title, TaskIconUtil.extractIcon(display));
            }
        }
    }
}
