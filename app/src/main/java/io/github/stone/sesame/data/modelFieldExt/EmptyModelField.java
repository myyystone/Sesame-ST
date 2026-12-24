package io.github.stone.sesame.data.modelFieldExt;

import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

import androidx.core.content.ContextCompat;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.github.stone.sesame.R;
import io.github.stone.sesame.data.ModelField;
import io.github.stone.sesame.util.ToastUtil;

public class EmptyModelField extends ModelField<Object> {

    private final Runnable clickRunner;
    /** 2026-12-11：带 Context 的执行器（手动任务按钮需要 Context 发广播） */
    private final java.util.function.Consumer<Context> clickRunnerWithContext;
    /** 2026-12-11：true 时不弹确认框，点一下直接执行（手动任务用） */
    private final boolean noConfirm;

    public EmptyModelField(String code, String name) {
        super(code, name, null);
        this.clickRunner = null;
        this.clickRunnerWithContext = null;
        this.noConfirm = false;
    }

    public EmptyModelField(String code, String name, Runnable clickRunner) {
        super(code, name, null);
        this.clickRunner = clickRunner;
        this.clickRunnerWithContext = null;
        this.noConfirm = false;
    }

    /** 2026-12-11：不弹确认框的普通执行器（导入/生成通讯录等安全操作） */
    public EmptyModelField(String code, String name, Runnable clickRunner, boolean noConfirm) {
        super(code, name, null);
        this.clickRunner = clickRunner;
        this.clickRunnerWithContext = null;
        this.noConfirm = noConfirm;
    }

    public EmptyModelField(String code, String name, java.util.function.Consumer<Context> clickRunnerWithContext) {
        this(code, name, clickRunnerWithContext, false);
    }

    public EmptyModelField(String code, String name,
                           java.util.function.Consumer<Context> clickRunnerWithContext, boolean noConfirm) {
        super(code, name, null);
        this.clickRunner = null;
        this.clickRunnerWithContext = clickRunnerWithContext;
        this.noConfirm = noConfirm;
    }

    @Override
    public String getType() {
        return "EMPTY";
    }

    @Override
    public void setObjectValue(Object value) {
    }

    @JsonIgnore
    public View getView(Context context) {
        Button btn = new Button(context);
        btn.setText(getName());
        btn.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        btn.setTextColor(ContextCompat.getColor(context, R.color.button));
        btn.setBackground(ContextCompat.getDrawable(context, R.drawable.button));
        btn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        btn.setMinHeight(150);
        btn.setMaxHeight(180);
        btn.setPaddingRelative(40, 0, 40, 0);
        btn.setAllCaps(false);
        if (noConfirm && clickRunnerWithContext != null) {
            btn.setOnClickListener(v -> clickRunnerWithContext.accept(context));
        } else if (clickRunnerWithContext != null) {
            btn.setOnClickListener(v -> new AlertDialog.Builder(context)
                    .setTitle("警告")
                    .setMessage("确认执行该操作？")
                    .setPositiveButton(R.string.ok, (dialog, id) -> clickRunnerWithContext.accept(context))
                    .setNegativeButton(R.string.cancel, (dialog, id) -> dialog.dismiss())
                    .create()
                    .show());
        } else if (clickRunner != null) {
            if (noConfirm) {
                btn.setOnClickListener(v -> clickRunner.run());
            } else {
                btn.setOnClickListener(v -> new AlertDialog.Builder(context)
                        .setTitle("警告")
                        .setMessage("确认执行该操作？")
                        .setPositiveButton(R.string.ok, (dialog, id) -> clickRunner.run())
                        .setNegativeButton(R.string.cancel, (dialog, id) -> dialog.dismiss())
                        .create()
                        .show());
            }
        } else {
            btn.setOnClickListener(v -> ToastUtil.show(context, "无配置项"));
        }
        return btn;
    }

}
