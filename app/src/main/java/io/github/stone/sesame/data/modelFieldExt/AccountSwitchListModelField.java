package io.github.stone.sesame.data.modelFieldExt;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.fasterxml.jackson.annotation.JsonIgnore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.stone.sesame.R;
import io.github.stone.sesame.data.AccountSwitchConfig;
import io.github.stone.sesame.data.ModelField;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.JsonUtil;
import io.github.stone.sesame.util.Log;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 账号配置列表控件：
 * 列表内容来自 config/config_common.json，保存时按用户上下移动后的顺序写回。
 */
public class AccountSwitchListModelField extends ModelField<List<String>> {

    public AccountSwitchListModelField(String code, String name, List<String> value) {
        super(code, name, value);
    }

    @Override
    @JsonIgnore
    public String getType() {
        return "ACCOUNT_LIST";
    }

    @Override
    public List<String> getValue() {
        return AccountSwitchConfig.getAccountSwitchAccountUids();
    }

    @Override
    @JsonIgnore
    public String getConfigValue() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (AccountSwitchConfig.Account account : AccountSwitchConfig.getAccountSwitchAccounts()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("uid", account.getUid());
            item.put("switchEnabled", account.isSwitchEnabled());
            list.add(item);
        }
        return JsonUtil.toJsonString(list);
    }

    @Override
    @JsonIgnore
    public void setConfigValue(String configValue) {
        if (configValue == null) {
            return;
        }
        try {
            List<AccountSwitchConfig.Account> current =
                    AccountSwitchConfig.readFresh().getAccountSwitchAccounts();
            Map<String, AccountSwitchConfig.Account> byUid = new LinkedHashMap<>();
            for (AccountSwitchConfig.Account account : current) {
                byUid.put(account.getUid(), account);
            }
            List<AccountSwitchConfig.Account> ordered = new ArrayList<>();
            JSONArray array = new JSONArray(configValue);
            for (int i = 0; i < array.length(); i++) {
                Object item = array.opt(i);
                String uid = null;
                Boolean switchEnabled = null;
                // 新UI会带勾选状态提交对象；旧UI/旧配置只有 uid 字符串
                if (item instanceof JSONObject) {
                    JSONObject object = (JSONObject) item;
                    uid = object.optString("uid", null);
                    if (object.has("switchEnabled")) {
                        switchEnabled = object.optBoolean("switchEnabled", true);
                    }
                } else if (item != null) {
                    uid = String.valueOf(item);
                }
                if (StringUtil.isEmpty(uid) || containsUid(ordered, uid)) {
                    continue;
                }
                AccountSwitchConfig.Account account = byUid.get(uid);
                if (account == null) {
                    account = new AccountSwitchConfig.Account(uid, null, null);
                }
                if (switchEnabled != null) {
                    account.setSwitchEnabled(switchEnabled);
                }
                ordered.add(account);
            }
            // 兜底：解析结果缺失的账号保持原顺序追加，避免误删配置
            for (AccountSwitchConfig.Account account : current) {
                if (!containsUid(ordered, account.getUid())) {
                    ordered.add(account);
                }
            }
            AccountSwitchConfig.setAccountSwitchAccounts(ordered);
        } catch (Throwable t) {
            Log.printStackTrace("AccountSwitchListModelField#保存账号列表失败", t);
        }
    }

    @Override
    @JsonIgnore
    public Object getExpandValue() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (AccountSwitchConfig.Account account : AccountSwitchConfig.getAccountSwitchAccounts()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", account.getUid());
            item.put("showName", showName(account));
            item.put("name", displayName(account));
            item.put("switchEnabled", account.isSwitchEnabled());
            result.add(item);
        }
        return result;
    }

    @Override
    public View getView(Context context) {
        return getView(context, null);
    }

    /** 带保存回调的入口：设置页用来在对话框保存后立即刷新该行显示。 */
    public View getView(Context context, final Runnable onSaved) {
        Button btn = new Button(context);
        btn.setText(getName());
        btn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        btn.setTextColor(ContextCompat.getColor(context, R.color.button));
        btn.setBackground(ContextCompat.getDrawable(context, R.drawable.button));
        btn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        btn.setMinHeight(150);
        btn.setMaxHeight(180);
        btn.setPaddingRelative(40, 0, 40, 0);
        btn.setAllCaps(false);
        btn.setOnClickListener(v -> showAccountDialog(v.getContext(), onSaved));
        return btn;
    }

    private void showAccountDialog(Context context) {
        showAccountDialog(context, null);
    }

    private void showAccountDialog(Context context, final Runnable onSaved) {
        List<AccountSwitchConfig.Account> accounts = new ArrayList<>();
        for (AccountSwitchConfig.Account account : AccountSwitchConfig.getAccountSwitchAccounts()) {
            accounts.add(account.copy());
        }
        List<AccountSwitchConfig.Account> removed = new ArrayList<>();
        for (AccountSwitchConfig.Account account : AccountSwitchConfig.getAccountSwitchRemovedAccounts()) {
            removed.add(account.copy());
        }
        reorder(accounts);
        String existingHold = AccountSwitchConfig.getAccountSwitchFinalAccountUid();
        final String[] holdUid = new String[]{existingHold};
        if (!isHoldValid(accounts, holdUid[0])) {
            holdUid[0] = firstCheckedUid(accounts);
        }
        final boolean[] removedOpen = new boolean[]{false};

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(40, 20, 40, 20);
        ScrollView scrollView = new ScrollView(context);
        scrollView.addView(container);

        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> fillRows(context, container, accounts, removed, holdUid, removedOpen, () -> refresh[0].run());

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(getName())
                .setView(scrollView)
                .setPositiveButton(R.string.ok, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!isHoldValid(accounts, holdUid[0])) {
                android.widget.Toast.makeText(context, "请选择常态保持账号", android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            AccountSwitchConfig.setAccountSwitchAccounts(accounts);
            AccountSwitchConfig.setAccountSwitchRemovedAccounts(removed);
            AccountSwitchConfig.setAccountSwitchFinalAccountUid(holdUid[0]);
            dialog.dismiss();
            if (onSaved != null) {
                onSaved.run();
            }
        }));
        refresh[0].run();
        dialog.show();
    }

    private void fillRows(Context context,
                          LinearLayout container,
                          List<AccountSwitchConfig.Account> accounts,
                          List<AccountSwitchConfig.Account> removed,
                          String[] holdUid,
                          boolean[] removedOpen,
                          Runnable refresh) {
        container.removeAllViews();
        TextView hint = new TextView(context);
        hint.setText("勾选=参与切号（勾选顺序即切换顺序）；圆圈=常态（只能一个，常态不可取消勾选）；↑ ↓ 排序；长按=切号或移除");
        hint.setTextSize(12);
        hint.setPadding(0, 0, 0, 12);
        container.addView(hint);

        JSONObject state = new JSONObject();
        try {
            java.io.File file = new java.io.File(FileUtil.CONFIG_DIRECTORY_FILE, "switch_state.json");
            if (file.exists()) {
                String text = FileUtil.readFromFile(file);
                if (!StringUtil.isEmpty(text)) {
                    state = new JSONObject(text);
                }
            }
        } catch (Throwable ignored) {
        }
        JSONObject savedSkip = state.optJSONObject("skip");
        final JSONObject skipState = savedSkip == null ? new JSONObject() : savedSkip;
        final long stateNow = System.currentTimeMillis();

        if (accounts.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText("暂无账号，启动模块后会自动读取支付宝登录账号");
            empty.setPadding(0, 20, 0, 20);
            container.addView(empty);
        }

        for (int i = 0; i < accounts.size(); i++) {
            AccountSwitchConfig.Account account = accounts.get(i);
            Object skipValue = skipState.opt(account.getUid());
            JSONObject skipDetail = skipValue instanceof JSONObject ? (JSONObject) skipValue : null;
            long skipUntil = skipDetail == null ? skipState.optLong(account.getUid(), 0)
                    : skipDetail.optLong("until", 0);
            boolean suspended = skipUntil > stateNow;
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, 10, 0, 10);
            row.setAlpha(suspended ? 0.5f : 1f);

            CheckBox checkBox = new CheckBox(context);
            checkBox.setChecked(account.isSwitchEnabled());
            checkBox.setPadding(0, 0, 0, 0);
            checkBox.setMinWidth(0);
            checkBox.setMinimumWidth(0);
            checkBox.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!isChecked && account.getUid() != null && account.getUid().equals(holdUid[0])) {
                    buttonView.setChecked(true);
                    android.widget.Toast.makeText(context, "请先把常态保持账号改为其他账号",
                            android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                account.setSwitchEnabled(isChecked);
                reorder(accounts);
                refresh.run();
            });
            row.addView(checkBox);

            TextView info = new TextView(context);
            info.setPadding(dp(context, 4), 0, dp(context, 4), 0);
            info.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            info.setTextSize(14);
            info.setSingleLine(true);
            info.setEllipsize(android.text.TextUtils.TruncateAt.END);
            String nickText = account.getNickName();
            String loginId = account.getLoginId();
            if (!StringUtil.isEmpty(loginId) && !loginId.equals(nickText)) {
                String separator = suspended ? " ⚠️ " : "  ";
                String full = nickText + separator + loginId;
                android.text.SpannableString span = new android.text.SpannableString(full);
                int start = nickText.length() + separator.length();
                span.setSpan(new android.text.style.RelativeSizeSpan(0.8f), start, full.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                span.setSpan(new android.text.style.ForegroundColorSpan(0x99000000), start, full.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                info.setText(span);
            } else {
                info.setText(nickText + (suspended ? " ⚠️" : ""));
            }
            row.addView(info);

            RadioButton hold = new RadioButton(context);
            hold.setChecked(account.getUid() != null && account.getUid().equals(holdUid[0]));
            hold.setEnabled(account.isSwitchEnabled());
            hold.setPadding(0, 0, 0, 0);
            hold.setOnClickListener(v -> {
                if (!account.isSwitchEnabled()) {
                    android.widget.Toast.makeText(context, "请先勾选该账号", android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                holdUid[0] = account.getUid();
                refresh.run();
            });
            row.addView(hold);

            final int index = i;
            Button up = createSmallButton(context, "↑");
            up.setEnabled(index > 0);
            up.setOnClickListener(v -> {
                if (index <= 0) {
                    return;
                }
                AccountSwitchConfig.Account previous = accounts.get(index - 1);
                accounts.set(index - 1, accounts.get(index));
                accounts.set(index, previous);
                refresh.run();
            });
            row.addView(up);

            Button down = createSmallButton(context, "↓");
            down.setEnabled(index < accounts.size() - 1);
            down.setOnClickListener(v -> {
                if (index >= accounts.size() - 1) {
                    return;
                }
                AccountSwitchConfig.Account next = accounts.get(index + 1);
                accounts.set(index + 1, accounts.get(index));
                accounts.set(index, next);
                refresh.run();
            });
            row.addView(down);

            row.setOnLongClickListener(v -> {
                boolean isHold = account.getUid() != null && account.getUid().equals(holdUid[0]);
                List<String> menu = new ArrayList<>();
                menu.add("立即切到此账号");
                if (!isHold) {
                    menu.add("从列表移除");
                }
                AlertDialog.Builder builder = new AlertDialog.Builder(context)
                        .setTitle(account.getNickName())
                        .setItems(menu.toArray(new String[0]), (d, which) -> {
                            if (which == 0) {
                                try {
                                    JSONObject command = new JSONObject();
                                    command.put("action", "to");
                                    command.put("uid", account.getUid());
                                    command.put("time", System.currentTimeMillis());
                                    java.io.File file = new java.io.File(
                                            FileUtil.CONFIG_DIRECTORY_FILE, "switch_command.json");
                                    boolean sent = FileUtil.write2File(command.toString(), file);
                                    android.widget.Toast.makeText(context,
                                            sent ? "已发送切到 " + account.getNickName() + " 的指令" : "指令发送失败",
                                            android.widget.Toast.LENGTH_SHORT).show();
                                } catch (Throwable t) {
                                    android.widget.Toast.makeText(context, "指令发送失败：" + t.getMessage(),
                                            android.widget.Toast.LENGTH_SHORT).show();
                                }
                                return;
                            }
                            new AlertDialog.Builder(context)
                                    .setTitle("移除账号？")
                                    .setMessage(account.getNickName() + "\n"
                                            + (account.getLoginId() == null ? "" : account.getLoginId())
                                            + "\n\n移除后仍会保留在“已移除账号”，可随时恢复。")
                                    .setPositiveButton("移除", (removeDialog, w) -> {
                                        AccountSwitchConfig.Account moved = account.copy();
                                        moved.setSwitchEnabled(false);
                                        moved.setMissing(false);
                                        accounts.remove(account);
                                        removed.add(moved);
                                        refresh.run();
                                    })
                                    .setNegativeButton(R.string.cancel, null)
                                    .show();
                        })
                        .setNegativeButton(R.string.cancel, null);
                if (suspended) {
                    String reason = skipDetail != null && "relogin".equals(skipDetail.optString("reason", ""))
                            ? "凭证失效" : "连续切号失败";
                    builder.setTitle(account.getNickName() + "\n" + reason + "，"
                            + android.text.format.DateFormat.format("HH:mm", skipUntil) + " 后自动重试");
                }
                builder.show();
                return true;
            });

            container.addView(row);
        }

        // 已移除账号区
        if (!removed.isEmpty()) {
            TextView header = new TextView(context);
            header.setText("已移除账号（" + removed.size() + "）" + (removedOpen[0] ? "  收起 ▲" : "  展开 ▼"));
            header.setTextSize(14);
            header.setPadding(0, dp(context, 18), 0, dp(context, 8));
            header.setOnClickListener(v -> {
                removedOpen[0] = !removedOpen[0];
                refresh.run();
            });
            container.addView(header);

            if (removedOpen[0]) {
                for (AccountSwitchConfig.Account account : new ArrayList<>(removed)) {
                    LinearLayout row = new LinearLayout(context);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(0, dp(context, 6), 0, dp(context, 6));

                    LinearLayout info = new LinearLayout(context);
                    info.setOrientation(LinearLayout.VERTICAL);
                    info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    TextView nick = new TextView(context);
                    nick.setText(account.getNickName());
                    nick.setTextSize(14);
                    nick.setAlpha(0.7f);
                    info.addView(nick);
                    TextView status = new TextView(context);
                    status.setText((account.getLoginId() == null ? "" : account.getLoginId() + "  ")
                            + (account.isMissing() ? "已不在支付宝账号列表" : "仍在支付宝账号列表"));
                    status.setTextSize(11);
                    status.setAlpha(0.55f);
                    info.addView(status);
                    row.addView(info);

                    TextView restore = new TextView(context);
                    restore.setText("恢复");
                    restore.setTextSize(13);
                    restore.setPadding(dp(context, 8), 0, dp(context, 8), 0);
                    restore.setAlpha(account.isMissing() ? 0.35f : 1f);
                    restore.setOnClickListener(v -> {
                        if (account.isMissing()) {
                            android.widget.Toast.makeText(context, "该账号已不在支付宝账号列表，请先在支付宝重新加入",
                                    android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        AccountSwitchConfig.Account back = account.copy();
                        back.setMissing(false);
                        back.setSwitchEnabled(true);
                        removed.remove(account);
                        accounts.add(back);
                        refresh.run();
                    });
                    row.addView(restore);

                    TextView delete = new TextView(context);
                    delete.setText("彻底删除");
                    delete.setTextSize(13);
                    delete.setPadding(dp(context, 8), 0, 0, 0);
                    delete.setAlpha(account.isMissing() ? 1f : 0.35f);
                    delete.setOnClickListener(v -> {
                        if (!account.isMissing()) {
                            android.widget.Toast.makeText(context, "仍在线，只能恢复，不能彻底删除",
                                    android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        new AlertDialog.Builder(context)
                                .setTitle("彻底删除？")
                                .setMessage(account.getNickName() + "\n删除后无法恢复。")
                                .setPositiveButton("删除", (d, w) -> {
                                    removed.remove(account);
                                    refresh.run();
                                })
                                .setNegativeButton(R.string.cancel, null)
                                .show();
                    });
                    row.addView(delete);

                    container.addView(row);
                }
            }
        }
    }

    private static void reorder(List<AccountSwitchConfig.Account> accounts) {
        List<AccountSwitchConfig.Account> checked = new ArrayList<>();
        List<AccountSwitchConfig.Account> unchecked = new ArrayList<>();
        for (AccountSwitchConfig.Account account : accounts) {
            if (account.isSwitchEnabled()) {
                checked.add(account);
            } else {
                unchecked.add(account);
            }
        }
        accounts.clear();
        accounts.addAll(checked);
        accounts.addAll(unchecked);
    }

    private static boolean isHoldValid(List<AccountSwitchConfig.Account> accounts, String holdUid) {
        if (StringUtil.isEmpty(holdUid)) {
            return false;
        }
        for (AccountSwitchConfig.Account account : accounts) {
            if (holdUid.equals(account.getUid())) {
                return account.isSwitchEnabled();
            }
        }
        return false;
    }

    private static String firstCheckedUid(List<AccountSwitchConfig.Account> accounts) {
        for (AccountSwitchConfig.Account account : accounts) {
            if (account.isSwitchEnabled() && !StringUtil.isEmpty(account.getUid())) {
                return account.getUid();
            }
        }
        return null;
    }

    /**
     * 行内小按钮（上移/下移箭头）：宽度按内容测量，避免默认 Button 的 88dp 最小宽度撑太宽。
     */
    private static Button createSmallButton(Context context, String text) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setGravity(Gravity.CENTER);
        button.setPadding(0, 0, 0, 0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        // 按钮宽度 = 字符宽度 + 左右各半个字符宽度 = 字符宽度的 2 倍
        int textWidth = Math.round(button.getPaint().measureText(text));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                Math.max(dp(context, 40), textWidth * 2), dp(context, 40));
        params.setMarginStart(dp(context, 8));
        button.setLayoutParams(params);
        return button;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static boolean containsUid(List<AccountSwitchConfig.Account> accounts, String uid) {
        for (AccountSwitchConfig.Account account : accounts) {
            if (account.getUid() != null && account.getUid().equals(uid)) {
                return true;
            }
        }
        return false;
    }

    /** 账号昵称：取好友表里的显示名，查不到时退回账号显示。 */
    private static String showName(AccountSwitchConfig.Account account) {
        String name = UserIdMap.getShowName(account == null ? null : account.getUid());
        return StringUtil.isEmpty(name) ? displayName(account) : name;
    }

    private static String displayName(AccountSwitchConfig.Account account) {
        if (account == null) {
            return "未知";
        }
        // 界面统一用登录名(loginId)显示账号，不再使用支付宝返回的显示名
        if (!StringUtil.isEmpty(account.getLoginId())) {
            return account.getLoginId();
        }
        if (!StringUtil.isEmpty(account.getName())) {
            return account.getName();
        }
        return StringUtil.isEmpty(account.getUid()) ? "未知" : account.getUid();
    }
}
