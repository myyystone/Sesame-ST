package io.github.stone.sesame.data;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.io.Serializable;
import java.lang.reflect.Type;
import java.util.Objects;

import io.github.stone.sesame.R;
import io.github.stone.sesame.util.JsonUtil;
import io.github.stone.sesame.util.ToastUtil;
import io.github.stone.sesame.util.TypeUtil;
import lombok.Data;

@Data
public class ModelField<T> implements Serializable {

    @JsonIgnore
    private final Type valueType;

    @JsonIgnore
    private String code;

    @JsonIgnore
    private String name;

    @JsonIgnore
    private String description;

    @JsonIgnore
    private String parentCode;

    @JsonIgnore
    protected T defaultValue;

    protected volatile T value;

    @JsonIgnore
    private String groupId;

    @JsonIgnore
    private String groupName;

    @JsonIgnore
    private boolean choiceAsSwitch;

    /** 仅作升级迁移读取旧值用：界面不显示、搜索不命中（v21143） */
    @JsonIgnore
    private boolean hidden;

    @JsonIgnore
    public String getGroupId() {
        return groupId;
    }

    public void setGroupId(String groupId) {
        this.groupId = groupId;
    }

    @JsonIgnore
    public String getGroupName() {
        return groupName;
    }

    public void setGroupName(String groupName) {
        this.groupName = groupName;
    }

    @JsonIgnore
    public boolean isChoiceAsSwitch() {
        return choiceAsSwitch;
    }

    public void setChoiceAsSwitch(boolean choiceAsSwitch) {
        this.choiceAsSwitch = choiceAsSwitch;
    }

    public ModelField() {
        valueType = TypeUtil.getTypeArgument(this.getClass().getGenericSuperclass(), 0);
    }

    public ModelField(T value) {
        this(null, null, value);
    }

    public ModelField(String code, String name, T value) {
        this();
        this.code = code;
        this.name = name;
        this.defaultValue = value;
        this.description = null;
        setObjectValue(value);
    }

    public ModelField(String code, String name, T value, String description) {
        this();
        this.code = code;
        this.name = name;
        this.defaultValue = value;
        this.description = description;
        setObjectValue(value);
    }

    public void setObjectValue(Object objectValue) {
        if (objectValue == null) {
            reset();
            return;
        }
        value = JsonUtil.parseObject(objectValue, valueType);
    }

    @JsonIgnore
    public String getType() {
        return "DEFAULT";
    }

    @JsonIgnore
    public Object getExpandKey() {
        return null;
    }

    @JsonIgnore
    public Object getExpandValue() {
        return null;
    }

    public Object toConfigValue(T value) {
        return value;
    }

    public Object fromConfigValue(String value) {
        return value;
    }

    @JsonIgnore
    public String getConfigValue() {
        return JsonUtil.toJsonString(toConfigValue(value));
    }

    /**
     * 代码默认值对应的配置文本（不改动当前 value）。
     * 供全局配置自动补键使用，子类若重写了 getConfigValue 需同步重写本方法。
     */
    @JsonIgnore
    public String getDefaultConfigValue() {
        if (defaultValue == null) {
            return null;
        }
        return JsonUtil.toJsonString(toConfigValue(defaultValue));
    }

    @JsonIgnore
    public void setConfigValue(String configValue) {
        if (configValue == null) {
            reset();
            return;
        }
        Object objectValue = fromConfigValue(configValue);
        if (Objects.equals(objectValue, configValue)) {
            value = JsonUtil.parseObject(configValue, valueType);
        } else {
            value = JsonUtil.parseObject(objectValue, valueType);
        }
    }

    public void reset() {
        if (defaultValue == null) {
            value = null;
            return;
        }
        // JSON往返生成新实例：防止任务代码就地修改value集合时把defaultValue一并污染
        value = JsonUtil.parseObject(JsonUtil.toJsonString(defaultValue), valueType);
    }

    /** 当前值是否等于代码默认值（集合/Map 用稳定 JSON 文本比较，避免顺序差异）。 */
    public boolean isDefault() {
        if (defaultValue == null) {
            return value == null;
        }
        if (value == null) {
            return false;
        }
        return String.valueOf(value).equals(String.valueOf(defaultValue))
                || JsonUtil.toJsonString(value).equals(JsonUtil.toJsonString(defaultValue));
    }

    @JsonIgnore
    public View getView(Context context) {
        TextView btn = new TextView(context);
        btn.setText(getName());
        btn.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        btn.setTextColor(ContextCompat.getColor(context, R.color.button));
        btn.setBackground(ContextCompat.getDrawable(context, R.drawable.button));
        btn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        btn.setMinHeight(150);
        btn.setMaxHeight(180);
        btn.setPaddingRelative(40, 0, 40, 0);
        btn.setAllCaps(false);
        btn.setOnClickListener(v -> ToastUtil.show(context, "无配置项"));
        return btn;
    }

}
