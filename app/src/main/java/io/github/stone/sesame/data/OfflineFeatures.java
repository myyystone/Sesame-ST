package io.github.stone.sesame.data;

/**
 * 已下线活动的总开关：活动下架期间隐藏入口并默认不执行，
 * 等待活动重新开启后把对应常量改为 true 即可恢复显示与执行。
 */
public final class OfflineFeatures {

    /** 芭芭农场「助农刮刮卡」 */
    public static final boolean AGRI_SCRATCH_ENABLED = false;

    /** 蚂蚁庄园「爱心鸡结号」 */
    public static final boolean CHICKEN_COMPETITION_ENABLED = false;

    /** 保护「古树」（ST 无独立古树模型，占位不接线） */
    public static final boolean ANCIENT_TREE_ENABLED = false;

    private OfflineFeatures() {
    }
}
