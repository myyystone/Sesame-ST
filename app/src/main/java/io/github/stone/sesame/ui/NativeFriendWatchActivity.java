package io.github.stone.sesame.ui;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.stone.sesame.R;
import io.github.stone.sesame.data.AccountSwitchConfig;
import io.github.stone.sesame.entity.FriendWatch;
import io.github.stone.sesame.ui.nativeui.BottomNav;
import io.github.stone.sesame.ui.nativeui.UiKit;
import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.NicknameStore;
import io.github.stone.sesame.util.StringUtil;
import io.github.stone.sesame.util.ToastUtil;
import io.github.stone.sesame.util.idMap.UserIdMap;

/**
 * 原生好友统计列表：按账号查看每个好友的日收/周收/月收/总收与互水信息。
 * 支持搜索、9 种排序、长按/更多菜单里的支付宝好友查看与真实删除。
 */
public class NativeFriendWatchActivity extends BaseActivity {

    private static final String ACTION_DELETE_FRIEND = "com.eg.android.AlipayGphone.sesame.deleteFriend";
    private static final String ACTION_DELETE_RESULT = "io.github.stone.sesame.deleteFriend";
    private static final String ALIPAY_PACKAGE = "com.eg.android.AlipayGphone";

    private static final String[] SORT_LABELS = {
            "日收", "周收", "总收", "总能量", "名称", "统计时间", "被水次数", "浇水次数", "成为好友"
    };

    private final List<AccountSwitchConfig.Account> accounts = new ArrayList<>();
    private final List<FriendWatch> allFriends = new ArrayList<>();
    private final List<FriendWatch> visibleFriends = new ArrayList<>();

    private String selectedUid = "";
    private String query = "";
    private int sortMode;
    private boolean ascending;
    private int loadToken;

    private TextView accountAvatarView;
    private TextView accountNameView;
    private TextView accountSubView;
    private TextView accountTagView;
    private TextView readOnlyBanner;
    private EditText searchView;
    private TextView clearSearchView;
    private TextView countView;
    private TextView sortModeView;
    private TextView sortDirView;
    private TextView emptyView;
    private ListView listView;
    private FriendAdapter adapter;

    private final Handler deleteHandler = new Handler(Looper.getMainLooper());
    private BroadcastReceiver deleteReceiver;
    private boolean receiverRegistered;
    private boolean deleteInFlight;
    private String pendingDeleteId;
    private Runnable deleteTimeout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        loadAccounts();
        renderAccountHeader();
        loadFriendsForSelected();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        unregisterDeleteReceiver();
        if (deleteTimeout != null) {
            deleteHandler.removeCallbacks(deleteTimeout);
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiKit.BG_PAGE);
        root.addView(getLayoutInflater().inflate(R.layout.base_title, root, false),
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 12), UiKit.dp(this, 4));

        LinearLayout accountCard = UiKit.card(this);
        accountCard.setOrientation(LinearLayout.HORIZONTAL);
        accountCard.setGravity(Gravity.CENTER_VERTICAL);
        accountCard.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
        accountCard.setOnClickListener(v -> showAccountChooser());

        accountAvatarView = new TextView(this);
        accountAvatarView.setTextSize(20);
        accountAvatarView.setTextColor(0xFFFFFFFF);
        accountAvatarView.setGravity(Gravity.CENTER);
        GradientDrawable avatarBg = new GradientDrawable();
        avatarBg.setShape(GradientDrawable.OVAL);
        avatarBg.setColor(UiKit.BLUE);
        accountAvatarView.setBackground(avatarBg);

        LinearLayout.LayoutParams avatarParams = new LinearLayout.LayoutParams(
                UiKit.dp(this, 42), UiKit.dp(this, 42));
        accountCard.addView(accountAvatarView, avatarParams);

        LinearLayout nameBlock = new LinearLayout(this);
        nameBlock.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nameBlockParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameBlockParams.leftMargin = UiKit.dp(this, 10);
        accountCard.addView(nameBlock, nameBlockParams);

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        accountNameView = textView("", 15, UiKit.TEXT_PRIMARY, true);
        accountNameView.setSingleLine(true);
        accountNameView.setEllipsize(TextUtils.TruncateAt.END);
        nameRow.addView(accountNameView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        accountTagView = pill("当前登录", 0xFF1A9E5C, 0xFFEEF9F2);
        LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagParams.leftMargin = UiKit.dp(this, 6);
        nameRow.addView(accountTagView, tagParams);
        nameBlock.addView(nameRow);

        accountSubView = textView("", 11, UiKit.TEXT_SECONDARY, false);
        accountSubView.setSingleLine(true);
        accountSubView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subParams.topMargin = UiKit.dp(this, 2);
        nameBlock.addView(accountSubView, subParams);

        TextView switchHint = textView("切换 ›", 12, UiKit.BLUE, false);
        switchHint.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 6), 0, UiKit.dp(this, 6));
        accountCard.addView(switchHint);
        top.addView(accountCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        readOnlyBanner = new TextView(this);
        readOnlyBanner.setText("只读：当前查看的是其他账号的好友统计，不能执行真实删除");
        readOnlyBanner.setTextSize(12);
        readOnlyBanner.setTextColor(0xFF9A5B00);
        readOnlyBanner.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 8),
                UiKit.dp(this, 10), UiKit.dp(this, 8));
        GradientDrawable bannerBg = new GradientDrawable();
        bannerBg.setColor(0xFFFFF7E6);
        bannerBg.setStroke(UiKit.dp(this, 1), 0xFFFFE0A3);
        bannerBg.setCornerRadius(UiKit.dp(this, 8));
        readOnlyBanner.setBackground(bannerBg);
        LinearLayout.LayoutParams bannerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerParams.topMargin = UiKit.dp(this, 8);
        readOnlyBanner.setVisibility(View.GONE);
        top.addView(readOnlyBanner, bannerParams);

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams searchRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchRowParams.topMargin = UiKit.dp(this, 10);

        searchView = new EditText(this);
        searchView.setHint("搜索好友昵称 / 用户ID / 统计内容");
        searchView.setHintTextColor(0xFFB7B9BE);
        searchView.setTextSize(14);
        searchView.setTextColor(UiKit.TEXT_PRIMARY);
        searchView.setSingleLine(true);
        searchView.setBackgroundResource(R.drawable.st_bg_search);
        searchView.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 9),
                UiKit.dp(this, 12), UiKit.dp(this, 9));
        searchView.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                query = s == null ? "" : s.toString().trim();
                if (clearSearchView != null) {
                    clearSearchView.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                }
                applyFilterAndSort();
            }
        });
        searchRow.addView(searchView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        clearSearchView = textView("清空", 12, UiKit.BLUE, false);
        clearSearchView.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 6), 0, UiKit.dp(this, 6));
        clearSearchView.setVisibility(View.GONE);
        clearSearchView.setOnClickListener(v -> {
            searchView.setText("");
        });
        searchRow.addView(clearSearchView);
        top.addView(searchRow, searchRowParams);

        LinearLayout sortRow = new LinearLayout(this);
        sortRow.setOrientation(LinearLayout.HORIZONTAL);
        sortRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams sortRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sortRowParams.topMargin = UiKit.dp(this, 6);

        countView = textView("", 12, UiKit.TEXT_SECONDARY, false);
        sortRow.addView(countView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sortRow.addView(textView("排序", 12, UiKit.TEXT_SECONDARY, false));
        sortModeView = textView(SORT_LABELS[0], 12, UiKit.BLUE, true);
        sortModeView.setBackgroundResource(R.drawable.st_bg_search);
        sortModeView.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 4),
                UiKit.dp(this, 8), UiKit.dp(this, 4));
        sortModeView.setOnClickListener(v -> showSortChooser());
        LinearLayout.LayoutParams sortParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sortParams.leftMargin = UiKit.dp(this, 4);
        sortRow.addView(sortModeView, sortParams);

        sortDirView = textView("↓", 14, UiKit.BLUE, true);
        sortDirView.setBackgroundResource(R.drawable.st_bg_search);
        sortDirView.setPadding(UiKit.dp(this, 9), UiKit.dp(this, 3),
                UiKit.dp(this, 9), UiKit.dp(this, 3));
        sortDirView.setOnClickListener(v -> {
            ascending = !ascending;
            updateSortLabel();
            applyFilterAndSort();
        });
        LinearLayout.LayoutParams dirParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dirParams.leftMargin = UiKit.dp(this, 6);
        sortRow.addView(sortDirView, dirParams);
        top.addView(sortRow, sortRowParams);

        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout listWrap = new FrameLayout(this);
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setClipToPadding(false);
        listView.setPadding(0, 0, 0, UiKit.dp(this, 8));
        adapter = new FriendAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            Object item = adapter.getItem(position);
            if (item instanceof FriendWatch) {
                showFriendActions((FriendWatch) item);
            }
            return true;
        });
        listWrap.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyView = new TextView(this);
        emptyView.setText("暂无好友统计");
        emptyView.setTextSize(13);
        emptyView.setTextColor(UiKit.TEXT_SECONDARY);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(0, UiKit.dp(this, 48), 0, UiKit.dp(this, 48));
        listWrap.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
        listView.setEmptyView(emptyView);

        root.addView(listWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        BottomNav.attach(this, root, 4);
        addGlobalWatermark();
        setBaseTitle("好友统计");
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
    }

    private void addGlobalWatermark() {
        try {
            ViewGroup rootView = findViewById(android.R.id.content);
            if (rootView != null) {
                rootView.addView(new WatermarkView(this), new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        } catch (Throwable ignored) {
        }
    }

    private void loadAccounts() {
        Map<String, AccountSwitchConfig.Account> known = new LinkedHashMap<>();
        try {
            for (AccountSwitchConfig.Account account : AccountSwitchConfig.getAccountSwitchAccounts()) {
                if (account != null && !StringUtil.isEmpty(account.getUid())) {
                    known.put(account.getUid(), account);
                }
            }
        } catch (Throwable ignored) {
        }
        accounts.clear();
        // 与配置页一致：不排序、不移动当前账号，按配置目录原始顺序展示。
        try {
            File[] dirs = FileUtil.CONFIG_DIRECTORY_FILE.listFiles();
            if (dirs != null) {
                for (File dir : dirs) {
                    if (dir == null || !dir.isDirectory()) {
                        continue;
                    }
                    String uid = dir.getName();
                    if (!uid.matches("\\d{10,20}")) {
                        continue;
                    }
                    AccountSwitchConfig.Account account = known.get(uid);
                    if (account == null) {
                        String name = NicknameStore.get(uid);
                        account = new AccountSwitchConfig.Account(uid, uid,
                                StringUtil.isEmpty(name) ? uid : name);
                    }
                    accounts.add(account);
                }
            }
        } catch (Throwable ignored) {
        }
        // 目录暂不可用时退回账号配置顺序，避免页面突然没有账号。
        if (accounts.isEmpty()) {
            accounts.addAll(known.values());
        }
        // 当前登录账号不在配置目录时仍保留入口，但不改变正常目录顺序。
        String current = resolveCurrentUid();
        if (!current.isEmpty() && findAccount(current) == null) {
            AccountSwitchConfig.Account account = known.get(current);
            if (account == null) {
                String name = NicknameStore.get(current);
                account = new AccountSwitchConfig.Account(current, current,
                        StringUtil.isEmpty(name) ? current : name);
            }
            accounts.add(account);
        }
        if (!current.isEmpty() && findAccount(current) != null) {
            selectedUid = current;
        } else if (selectedUid.isEmpty() || findAccount(selectedUid) == null) {
            selectedUid = accounts.isEmpty() ? "" : accounts.get(0).getUid();
        }
    }

    private AccountSwitchConfig.Account findAccount(String uid) {
        if (uid == null) {
            return null;
        }
        for (AccountSwitchConfig.Account account : accounts) {
            if (uid.equals(account.getUid())) {
                return account;
            }
        }
        return null;
    }

    private void renderAccountHeader() {
        AccountSwitchConfig.Account account = findAccount(selectedUid);
        if (account == null) {
            accountAvatarView.setText("友");
            accountNameView.setText("好友统计");
            accountSubView.setText("暂无账号数据");
            accountTagView.setVisibility(View.GONE);
        } else {
            String name = account.getNickName();
            accountAvatarView.setText(firstChar(name));
            accountNameView.setText(name);
            String login = account.getLoginId();
            accountSubView.setText((StringUtil.isEmpty(login) ? "" : login + " · ")
                    + "userID:" + account.getUid());
            accountTagView.setVisibility(isCurrentAccount() ? View.VISIBLE : View.GONE);
        }
        boolean current = isCurrentAccount();
        readOnlyBanner.setVisibility(current ? View.GONE : View.VISIBLE);
        updateSortLabel();
    }

    private void showAccountChooser() {
        if (accounts.isEmpty()) {
            ToastUtil.show(this, "暂无账号数据");
            return;
        }
        if (accounts.size() == 1) {
            ToastUtil.show(this, "只有一个账号");
            return;
        }
        String[] labels = new String[accounts.size()];
        for (int i = 0; i < accounts.size(); i++) {
            AccountSwitchConfig.Account account = accounts.get(i);
            String login = account.getLoginId();
            labels[i] = account.getNickName() + (StringUtil.isEmpty(login) ? "" : "\n" + login);
        }
        new AlertDialog.Builder(this)
                .setTitle("选择账号")
                .setItems(labels, (dialog, which) -> {
                    if (which < 0 || which >= accounts.size()) {
                        return;
                    }
                    String uid = accounts.get(which).getUid();
                    if (uid.equals(selectedUid)) {
                        return;
                    }
                    if (deleteInFlight) {
                        ToastUtil.show(this, "正在删除好友，请稍候");
                        return;
                    }
                    selectedUid = uid;
                    renderAccountHeader();
                    loadFriendsForSelected();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void loadFriendsForSelected() {
        if (selectedUid.isEmpty()) {
            allFriends.clear();
            applyFilterAndSort();
            return;
        }
        final String uid = selectedUid;
        final int token = ++loadToken;
        emptyView.setText("加载中…");
        new Thread(() -> {
            final List<FriendWatch> list;
            try {
                list = FriendWatch.getList(uid);
            } catch (Throwable t) {
                io.github.stone.sesame.util.Log.printStackTrace(t);
                runOnUiThread(() -> {
                    if (token != loadToken || isFinishing() || isDestroyed()) {
                        return;
                    }
                    allFriends.clear();
                    emptyView.setText("加载失败");
                    applyFilterAndSort();
                });
                return;
            }
            runOnUiThread(() -> {
                if (token != loadToken || isFinishing() || isDestroyed()) {
                    return;
                }
                allFriends.clear();
                allFriends.addAll(list);
                emptyView.setText(allFriends.isEmpty() ? "暂无好友统计" : "没有匹配的好友");
                applyFilterAndSort();
            });
        }, "FriendWatchLoad").start();
    }

    private void applyFilterAndSort() {
        if (adapter == null) {
            return;
        }
        visibleFriends.clear();
        String q = query == null ? "" : query.toLowerCase(Locale.ROOT);
        for (FriendWatch friend : allFriends) {
            if (matches(friend, q)) {
                visibleFriends.add(friend);
            }
        }
        Collections.sort(visibleFriends, comparator());
        adapter.notifyDataSetChanged();
        updateCount();
    }

    private boolean matches(FriendWatch fw, String q) {
        if (q.isEmpty()) {
            return true;
        }
        String text = (fw.titleText == null ? "" : fw.titleText) + " "
                + (fw.name == null ? "" : fw.name) + " "
                + (fw.id == null ? "" : fw.id) + " "
                + (fw.bodyText == null ? "" : fw.bodyText);
        return text.toLowerCase(Locale.ROOT).contains(q);
    }

    private Comparator<FriendWatch> comparator() {
        Comparator<FriendWatch> cmp;
        switch (sortMode) {
            case 1:
                cmp = Comparator.comparingInt(FriendWatch::getWeekGet);
                break;
            case 2:
                cmp = Comparator.comparingInt(FriendWatch::getAllGet);
                break;
            case 3:
                cmp = Comparator.comparingInt(FriendWatch::getTotalEnergy);
                break;
            case 4:
                cmp = Comparator.comparing(fw -> fw.name == null ? "" : fw.name,
                        String.CASE_INSENSITIVE_ORDER);
                break;
            case 5:
                cmp = Comparator.comparingLong(FriendWatch::getStartTimeMillis);
                break;
            case 6:
                cmp = Comparator.comparingInt(FriendWatch::getWateredCount);
                break;
            case 7:
                cmp = Comparator.comparingInt(FriendWatch::getWateringCount);
                break;
            case 8:
                cmp = Comparator.comparingLong(FriendWatch::getFriendTime);
                break;
            case 0:
            default:
                cmp = Comparator.comparingInt(FriendWatch::getDayGet);
                break;
        }
        if (ascending) {
            return cmp;
        }
        return (a, b) -> cmp.compare(b, a);
    }

    private void showSortChooser() {
        new AlertDialog.Builder(this)
                .setTitle("排序方式")
                .setSingleChoiceItems(SORT_LABELS, sortMode, (dialog, which) -> {
                    sortMode = which;
                    updateSortLabel();
                    applyFilterAndSort();
                    dialog.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void updateSortLabel() {
        if (sortModeView != null) {
            sortModeView.setText(SORT_LABELS[sortMode]);
        }
        if (sortDirView != null) {
            sortDirView.setText(ascending ? "↑" : "↓");
        }
    }

    private void updateCount() {
        if (countView == null) {
            return;
        }
        if (query == null || query.isEmpty()) {
            countView.setText("共 " + allFriends.size() + " 位好友");
        } else {
            countView.setText("共 " + allFriends.size() + " 位 · 显示 " + visibleFriends.size() + " 位");
        }
        if (visibleFriends.isEmpty() && allFriends.isEmpty() && emptyView != null) {
            emptyView.setText("暂无好友统计");
        }
    }

    private void showFriendActions(FriendWatch fw) {
        if (fw == null) {
            return;
        }
        List<String> options = new ArrayList<>();
        options.add("查看森林");
        options.add("查看庄园");
        options.add("查看资料");
        boolean current = isCurrentAccount();
        if (current) {
            options.add("删除好友");
        }
        String title = displayName(fw);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        openAlipayUrl("alipays://platformapi/startapp?saId=10000007&qrcode=https%3A%2F%2F60000002.h5app.alipay.com%2Fwww%2Fhome.html%3FuserId%3D", fw.id);
                    } else if (which == 1) {
                        openAlipayUrl("alipays://platformapi/startapp?saId=10000007&qrcode=https%3A%2F%2F66666674.h5app.alipay.com%2Fwww%2Findex.htm%3Fuid%3D", fw.id);
                    } else if (which == 2) {
                        openAlipayUrl("alipays://platformapi/startapp?appId=20000166&actionType=profile&userId=", fw.id);
                    } else if (which == 3) {
                        confirmDeleteFriend(fw);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void openAlipayUrl(String prefix, String userId) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(prefix + userId)));
        } catch (Throwable t) {
            ToastUtil.show(this, "打开失败，请确认已安装支付宝");
        }
    }

    private void confirmDeleteFriend(FriendWatch fw) {
        if (!isCurrentAccount()) {
            ToastUtil.show(this, "当前查看的是其他账号，请先切换到该账号");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("删除好友 " + displayName(fw))
                .setMessage("将调用支付宝通讯录接口真正删除该好友，删除后不可恢复。\n\nuserID: " + fw.id)
                .setPositiveButton("删除", (dialog, which) -> requestDeleteFriend(fw))
                .setNegativeButton("取消", null)
                .show();
    }

    private void requestDeleteFriend(FriendWatch fw) {
        if (deleteInFlight) {
            ToastUtil.show(this, "正在删除好友，请稍候");
            return;
        }
        if (!isCurrentAccount()) {
            ToastUtil.show(this, "当前查看的是其他账号，请先切换到该账号");
            return;
        }
        String account = fw.account;
        if (StringUtil.isEmpty(account)) {
            io.github.stone.sesame.entity.UserEntity ue = UserIdMap.get(fw.id);
            account = ue == null ? "" : ue.getAccount();
        }
        registerDeleteReceiver();
        pendingDeleteId = fw.id;
        deleteInFlight = true;
        deleteTimeout = () -> finishDelete(false, pendingDeleteId, "删除超时，请确认网络后重试");
        deleteHandler.postDelayed(deleteTimeout, 20000L);

        try {
            Intent intent = new Intent(ACTION_DELETE_FRIEND);
            intent.setPackage(ALIPAY_PACKAGE);
            intent.putExtra("userId", fw.id);
            intent.putExtra("name", displayName(fw));
            intent.putExtra("account", account == null ? "" : account);
            sendBroadcast(intent);
            ToastUtil.show(this, "正在删除好友…");
        } catch (Throwable t) {
            finishDelete(false, fw.id, "删除请求发送失败");
        }
    }

    private void registerDeleteReceiver() {
        unregisterDeleteReceiver();
        deleteReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) {
                    return;
                }
                boolean success = intent.getBooleanExtra("success", false);
                String userId = intent.getStringExtra("userId");
                if (StringUtil.isEmpty(userId)) {
                    userId = pendingDeleteId;
                }
                String message = intent.getStringExtra("message");
                finishDelete(success, userId, message);
            }
        };
        IntentFilter filter = new IntentFilter(ACTION_DELETE_RESULT);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(deleteReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(deleteReceiver, filter);
            }
            receiverRegistered = true;
        } catch (Throwable t) {
            deleteReceiver = null;
            receiverRegistered = false;
            ToastUtil.show(this, "删除接收器注册失败");
        }
    }

    private void unregisterDeleteReceiver() {
        if (deleteReceiver != null && receiverRegistered) {
            try {
                unregisterReceiver(deleteReceiver);
            } catch (Throwable ignored) {
            }
        }
        deleteReceiver = null;
        receiverRegistered = false;
    }

    private void finishDelete(boolean success, String userId, String message) {
        if (!deleteInFlight) {
            return;
        }
        deleteInFlight = false;
        if (deleteTimeout != null) {
            deleteHandler.removeCallbacks(deleteTimeout);
            deleteTimeout = null;
        }
        unregisterDeleteReceiver();
        if (success) {
            String id = StringUtil.isEmpty(userId) ? pendingDeleteId : userId;
            FriendWatch.remove(selectedUid, id);
            removeFriendFromLists(id);
            applyFilterAndSort();
            ToastUtil.show(this, "已删除好友");
        } else {
            ToastUtil.show(this, StringUtil.isEmpty(message) ? "删除失败" : message);
        }
        pendingDeleteId = null;
    }

    private void removeFriendFromLists(String id) {
        if (id == null) {
            return;
        }
        allFriends.removeIf(fw -> fw != null && id.equals(fw.id));
        visibleFriends.removeIf(fw -> fw != null && id.equals(fw.id));
    }

    private boolean isCurrentAccount() {
        String current = resolveCurrentUid();
        return !current.isEmpty() && current.equals(selectedUid);
    }

    private static String resolveCurrentUid() {
        String uid = UserIdMap.getRealCurrentUid();
        return uid == null ? "" : uid.trim();
    }

    private static String displayName(FriendWatch fw) {
        if (fw == null) {
            return "";
        }
        if (!StringUtil.isEmpty(fw.titleText)) {
            return fw.titleText;
        }
        if (!StringUtil.isEmpty(fw.name)) {
            return fw.name;
        }
        return fw.id == null ? "" : fw.id;
    }

    private static String firstChar(String text) {
        if (text == null) {
            return "友";
        }
        String s = text.trim();
        if (s.isEmpty()) {
            return "友";
        }
        return s.substring(0, 1);
    }

    private TextView textView(String text, float size, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text == null ? "" : text);
        tv.setTextSize(size);
        tv.setTextColor(color);
        if (bold) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return tv;
    }

    private TextView pill(String text, int textColor, int bgColor) {
        TextView tv = textView(text, 10.5f, textColor, false);
        tv.setPadding(UiKit.dp(this, 7), UiKit.dp(this, 2),
                UiKit.dp(this, 7), UiKit.dp(this, 2));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(UiKit.dp(this, 999));
        tv.setBackground(bg);
        return tv;
    }

    private String formatDate(long millis) {
        if (millis <= 0) {
            return "";
        }
        try {
            return new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date(millis));
        } catch (Throwable t) {
            return "";
        }
    }

    private String formatInt(int value) {
        if (value < 0) {
            return "—";
        }
        return String.format(Locale.getDefault(), "%,d", value);
    }

    private void addStatsRow(LinearLayout card, String[] labels, String[] values) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, UiKit.dp(this, 5), 0, 0);
        for (int i = 0; i < labels.length; i++) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView label = textView(labels[i], 12.5f, UiKit.TEXT_SECONDARY, false);
            label.setSingleLine(true);
            TextView value = textView(values[i], 13, UiKit.TEXT_PRIMARY, true);
            value.setSingleLine(true);
            col.addView(label, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vp.topMargin = UiKit.dp(this, 1);
            col.addView(value, vp);
            row.addView(col, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private class FriendAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return visibleFriends.size();
        }

        @Override
        public Object getItem(int position) {
            return visibleFriends.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            FriendWatch fw = visibleFriends.get(position);
            FrameLayout root = new FrameLayout(NativeFriendWatchActivity.this);
            root.setPadding(UiKit.dp(NativeFriendWatchActivity.this, 12),
                    UiKit.dp(NativeFriendWatchActivity.this, 5),
                    UiKit.dp(NativeFriendWatchActivity.this, 12),
                    UiKit.dp(NativeFriendWatchActivity.this, 5));

            LinearLayout card = UiKit.card(NativeFriendWatchActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(UiKit.dp(NativeFriendWatchActivity.this, 12),
                    UiKit.dp(NativeFriendWatchActivity.this, 10),
                    UiKit.dp(NativeFriendWatchActivity.this, 12),
                    UiKit.dp(NativeFriendWatchActivity.this, 10));
            root.addView(card, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout head = new LinearLayout(NativeFriendWatchActivity.this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout avatar = new FrameLayout(NativeFriendWatchActivity.this);
            GradientDrawable avatarBg = new GradientDrawable();
            avatarBg.setShape(GradientDrawable.OVAL);
            avatarBg.setColor(0xFFE8EDF5);
            avatar.setBackground(avatarBg);
            avatar.setClipToOutline(true);
            LinearLayout.LayoutParams avatarParams = new LinearLayout.LayoutParams(
                    UiKit.dp(NativeFriendWatchActivity.this, 42),
                    UiKit.dp(NativeFriendWatchActivity.this, 42));
            head.addView(avatar, avatarParams);

            TextView avatarText = textView(firstChar(displayName(fw)), 18,
                    0xFF7D8796, true);
            avatarText.setGravity(Gravity.CENTER);
            avatar.addView(avatarText, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            if (!StringUtil.isEmpty(fw.headImageUrl)) {
                ImageView avatarImage = new ImageView(NativeFriendWatchActivity.this);
                avatarImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
                avatar.addView(avatarImage, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                ListAdapter.loadAvatar(avatarImage, fw.headImageUrl);
            }

            LinearLayout nameBlock = new LinearLayout(NativeFriendWatchActivity.this);
            nameBlock.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nameParams.leftMargin = UiKit.dp(NativeFriendWatchActivity.this, 10);
            head.addView(nameBlock, nameParams);

            LinearLayout titleRow = new LinearLayout(NativeFriendWatchActivity.this);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = textView(displayName(fw), 14.5f, UiKit.TEXT_PRIMARY, true);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            titleRow.addView(title, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (fw.delete) {
                TextView badge = pill("已单删", 0xFFD93025, 0xFFFFEEEE);
                LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bp.leftMargin = UiKit.dp(NativeFriendWatchActivity.this, 6);
                titleRow.addView(badge, bp);
            }
            nameBlock.addView(titleRow);

            TextView idView = textView("userID:" + (fw.id == null ? "" : fw.id),
                    11, UiKit.TEXT_SECONDARY, false);
            idView.setSingleLine(true);
            idView.setEllipsize(TextUtils.TruncateAt.END);
            nameBlock.addView(idView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView more = textView("⋯", 22, UiKit.TEXT_SECONDARY, true);
            more.setGravity(Gravity.CENTER);
            more.setPadding(UiKit.dp(NativeFriendWatchActivity.this, 8), 0, 0, 0);
            more.setFocusable(false);
            more.setOnClickListener(v -> showFriendActions(fw));
            head.addView(more, new LinearLayout.LayoutParams(
                    UiKit.dp(NativeFriendWatchActivity.this, 36),
                    UiKit.dp(NativeFriendWatchActivity.this, 36)));
            card.addView(head, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            addStatsRow(card,
                    new String[]{"日收", "周收", "月收", "总收"},
                    new String[]{formatInt(fw.getDayGet()), formatInt(fw.getWeekGet()),
                            formatInt(fw.getMonthGet()), formatInt(fw.getAllGet())});
            addStatsRow(card,
                    new String[]{"总能量", "被水", "浇水"},
                    new String[]{formatInt(fw.getTotalEnergy()), formatInt(fw.getWateredCount()),
                            formatInt(fw.getWateringCount())});

            String start = fw.getStartTime();
            String friendDate = formatDate(fw.getFriendTime());
            String registerDate = formatDate(fw.getRegisterTime());
            StringBuilder dates = new StringBuilder();
            if (!StringUtil.isEmpty(start) && !"无".equals(start)) {
                dates.append("统计起始 ").append(start);
            }
            if (!friendDate.isEmpty()) {
                if (dates.length() > 0) {
                    dates.append(" · ");
                }
                dates.append("成为好友 ").append(friendDate);
            }
            if (!registerDate.isEmpty()) {
                if (dates.length() > 0) {
                    dates.append(" · ");
                }
                dates.append("更改时间 ").append(registerDate);
            }
            if (dates.length() > 0) {
                TextView dateView = textView(dates.toString(), 10.5f, UiKit.TEXT_SECONDARY, false);
                dateView.setSingleLine(true);
                dateView.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams dateParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dateParams.topMargin = UiKit.dp(NativeFriendWatchActivity.this, 5);
                card.addView(dateView, dateParams);
            }
            return root;
        }
    }
}
