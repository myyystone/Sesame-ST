package io.github.stone.sesame.data.modelFieldExt;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.ArrayList;
import java.util.List;

import io.github.stone.sesame.data.AccountSwitchConfig;

/**
 * 免切换时段字段（自 ST 20572 移植）：如 0922-1100，逗号分隔。
 *
 * 显示/预填/收尾回写都必须读公共账本（config_common.json），
 * 不能读父类构造时那份永远为空的 value，否则界面显示“未设置”，
 * 且关闭对话框时的收尾回写会用空值把刚保存的时段覆盖掉。
 */
public class AccountSwitchPauseTimesModelField extends ListModelField.ListJoinCommaToStringModelField {

    public AccountSwitchPauseTimesModelField(String code, String name, List<String> value) {
        super(code, name, value);
    }

    @Override
    public List<String> getValue() {
        return AccountSwitchConfig.getAccountSwitchPauseTimes();
    }

    @Override
    @JsonIgnore
    public String getConfigValue() {
        // 显示/预填直接读磁盘最新内容：后台每秒刷新内存缓存偶发读失败会被冲成空，
        // 导致设置页短暂显示“未设置”。读磁盘可彻底避开这个窗口，失败再回退内存。
        List<String> list = null;
        try {
            list = AccountSwitchConfig.readFresh().getAccountSwitchPauseTimes();
        } catch (Throwable ignored) {
        }
        if (list == null) {
            try {
                list = AccountSwitchConfig.getAccountSwitchPauseTimes();
            } catch (Throwable ignored) {
                list = null;
            }
        }
        return list == null ? "" : String.join(",", list);
    }

    @Override
    public void setConfigValue(String value) {
        List<String> list = new ArrayList<>();
        if (value != null) {
            // 兼容中文逗号/分号/空白分隔，手机输入法默认是中文逗号
            for (String s : value.split("[，,;；\\s]+")) {
                if (s != null && !s.trim().isEmpty()) {
                    list.add(s.trim());
                }
            }
        }
        // 同步内存字段，保持与父类 setValue 路径一致
        this.value = list;
        AccountSwitchConfig.setAccountSwitchPauseTimes(list);
    }

    @Override
    public void setValue(List<String> newValue) {
        super.setValue(newValue);
        setConfigValue(newValue == null ? null : String.join(",", newValue));
    }
}
