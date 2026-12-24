package io.github.stone.sesame.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.stone.sesame.R;
import io.github.stone.sesame.dingtalk.DdConfig;
import io.github.stone.sesame.util.FileUtil;

/**
 * 日志详情，按网页版 log.html 复刻：
 * 轮次/平铺两种看法、按「账号开始运行」切轮次、搜索（支持 * ? 通配，轮次模式下变结果列表）、
 * 只读最近若干 MB 并可续加载、10 秒自动刷新、回到底部、清空。
 */
public class LogDetailActivity extends BaseActivity {

    /** 每次加载量：默认 5MB，点「加载更多」再加 5MB（与网页版一致） */
    private static final long CHUNK_BYTES = 5 * 1024 * 1024;
    /** 读轮次表（record 日志）最多读这么多 */
    private static final long RUN_READ_BYTES = 4 * 1024 * 1024;
    private static final int MAX_SEARCH_ROWS = 2000;

    private static final Pattern TIME_RE = Pattern.compile("^(\\d{2}):(\\d{2}):(\\d{2})\\.(\\d{3})");
    private static final Pattern RUN_RE = Pattern.compile(
            "(?m)^(\\d{2}):(\\d{2}):(\\d{2})\\.(\\d{3}).*账号开始运行:\\s*(\\S+)");
    private static final Pattern UID_TAIL_RE = Pattern.compile("^(.*?)[（(](\\d{4,})[）)]$");
    /** 旧版本运行时写入的 record/要情镜像；只从运行详情展示中隐藏，原文件不改。 */
    private static final Pattern OLD_RUNTIME_MIRROR_RE = Pattern.compile(
            "RUNTIME:\\s*(?:📝记录|要情)\\s*\\[");
    private static final int HL_COLOR = Color.parseColor("#FFD666");

    private String logKey = "";
    private String logName = "";
    private boolean ddLog;

    private ScrollView scrollView;
    private TextView tvFlat;
    private TextView tvMore;
    private TextView tvToBottom;
    private TextView tvViewMode;
    private TextView tvCollapse;
    private TextView tvMatchInfo;
    private TextView tvClearKw;
    private View matchNav;
    private EditText etKeyword;
    private LinearLayout roundsBox;
    private LinearLayout resultsBox;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private String raw = "";
    private long fileSize = 0L;
    private long loadedBytes = CHUNK_BYTES;
    private long autoLastSize = -1L;
    private long autoLastModified = -1L;

    private boolean roundMode = true;
    private boolean collapseAll = true;
    private boolean firstLoad = true;
    private final Set<Integer> expanded = new HashSet<>();

    private final List<Run> runs = new ArrayList<>();
    private final List<Group> groups = new ArrayList<>();
    private final Map<Integer, Integer> runToMerged = new LinkedHashMap<>();

    private final List<int[]> flatMatches = new ArrayList<>();
    private int matchIndex = -1;

    private int focusRound = Integer.MIN_VALUE;
    private String focusLine = null;
    private TextView focusBody = null;
    private int focusOffset = -1;

    private boolean suppressTextChange = false;

    private static class Run {
        int n;
        long ms;
        long end;
        String nick = "";
        String uid = "";
    }

    private static class Group {
        int n;
        long ms = -1;
        String nick = "";
        String uid = "";
        String time = "";
        int merges = 1;
        List<String> lines = new ArrayList<>();
        List<Integer> memberRuns = new ArrayList<>();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_log_detail);

        logKey = getIntent() == null ? "" : getIntent().getStringExtra("key");
        logName = getIntent() == null ? "" : getIntent().getStringExtra("name");
        ddLog = getIntent() != null && getIntent().getBooleanExtra("dd", false);
        if (logKey == null) {
            logKey = "";
        }
        if (TextUtils.isEmpty(logName)) {
            logName = logKey;
        }
        setBaseTitle(logName);

        scrollView = findViewById(R.id.st_log_scroll);
        tvFlat = findViewById(R.id.st_log_content);
        tvFlat.setTypeface(Typeface.MONOSPACE);
        tvMore = findViewById(R.id.st_log_more);
        tvToBottom = findViewById(R.id.st_log_tobottom);
        tvViewMode = findViewById(R.id.st_log_viewmode);
        tvCollapse = findViewById(R.id.st_log_collapse);
        tvMatchInfo = findViewById(R.id.st_log_matchinfo);
        tvClearKw = findViewById(R.id.st_log_clear_kw);
        matchNav = findViewById(R.id.st_log_matchnav);
        etKeyword = findViewById(R.id.st_log_keyword);
        roundsBox = findViewById(R.id.st_log_rounds);
        resultsBox = findViewById(R.id.st_log_results);

        bindBottomNav();

        SharedPreferences sp = getSharedPreferences("st_log_ui", Context.MODE_PRIVATE);
        String savedMode = sp.getString(modePrefKey(), null);
        // 旧版本支付宝与钉钉共用 log_mode_<key>；只为支付宝保留一次旧偏好兼容，钉钉不再被支付宝的平铺模式带走。
        if (savedMode == null && !ddLog) {
            savedMode = sp.getString("log_mode_" + logKey, "round");
        }
        roundMode = !"flat".equals(savedMode == null ? "round" : savedMode);

        tvViewMode.setOnClickListener(v -> {
            roundMode = !roundMode;
            getSharedPreferences("st_log_ui", Context.MODE_PRIVATE)
                    .edit().putString(modePrefKey(), roundMode ? "round" : "flat").apply();
            if (roundMode) {
                resetToLastRound();
            }
            render(true);
        });

        tvCollapse.setOnClickListener(v -> {
            collapseAll = !collapseAll;
            expanded.clear();
            render(false);
        });

        tvClearKw.setOnClickListener(v -> {
            suppressTextChange = true;
            etKeyword.setText("");
            suppressTextChange = false;
            focusRound = Integer.MIN_VALUE;
            focusLine = null;
            render(false);
        });

        TextView clear = findViewById(R.id.st_log_clear);
        clear.setOnClickListener(v -> confirmClear());

        findViewById(R.id.st_log_prev).setOnClickListener(v -> jumpMatch(-1));
        findViewById(R.id.st_log_next).setOnClickListener(v -> jumpMatch(1));

        tvMore.setOnClickListener(v -> {
            loadedBytes += CHUNK_BYTES;
            load(false);
        });

        tvToBottom.setOnClickListener(v -> {
            if (roundMode && keyword().isEmpty()) {
                resetToLastRound();
                render(true);
            } else {
                scrollToBottom();
            }
        });

        etKeyword.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                tvClearKw.setVisibility(s != null && s.length() > 0 ? View.VISIBLE : View.GONE);
                if (suppressTextChange) {
                    return;
                }
                handler.removeCallbacks(searchTask);
                handler.postDelayed(searchTask, 250);
            }
        });

        scrollView.getViewTreeObserver().addOnScrollChangedListener(this::updateToBottomButton);

        load(true);
    }

    private void bindBottomNav() {
        int[] ids = {R.id.st_nav_home, R.id.st_nav_log, R.id.st_nav_config,
                R.id.st_nav_dd, R.id.st_nav_settings};
        for (int i = 0; i < ids.length; i++) {
            final int page = i;
            View v = findViewById(ids[i]);
            if (v == null) {
                continue;
            }
            v.setOnClickListener(x -> {
                if (page == 1) {
                    finish();
                    return;
                }
                android.content.Intent intent =
                        new android.content.Intent(this, NativeShellActivity.class);
                intent.putExtra("page", page);
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            });
        }
        int selected = androidx.core.content.ContextCompat.getColor(this, R.color.st_nav_selected);
        android.widget.ImageView icon = findViewById(R.id.st_nav_log_icon);
        if (icon != null) {
            icon.setColorFilter(selected, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        TextView label = findViewById(R.id.st_nav_log_text);
        if (label != null) {
            label.setTextColor(selected);
        }
    }

    private final Runnable searchTask = new Runnable() {
        @Override
        public void run() {
            focusRound = Integer.MIN_VALUE;
            focusLine = null;
            render(false);
        }
    };

    private final Runnable autoTick = new Runnable() {
        @Override
        public void run() {
            if (!isFinishing()) {
                autoRefresh();
                handler.postDelayed(this, 10000);
            }
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(autoTick);
        handler.postDelayed(autoTick, 10000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(autoTick);
        handler.removeCallbacks(searchTask);
    }

    @Override
    public String getBaseTitle() {
        return TextUtils.isEmpty(logName) ? "日志" : logName;
    }

    // ==================== 文件读取 ====================

    private String modePrefKey() {
        return "log_mode_" + (ddLog ? "dd_" : "alipay_") + logKey;
    }

    private File currentFile() {
        return fileOfKey(logKey);
    }

    private File fileOfKey(String key) {
        try {
            File dir = ddLog ? DdConfig.getLogDirectory()
                    : FileUtil.getRecordLogFile().getParentFile();
            if (dir == null) {
                return null;
            }
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            File todayFile = new File(dir, key + "." + today + ".log");
            if (todayFile.exists()) {
                return todayFile;
            }
            File best = null;
            File[] files = dir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f == null || !f.isFile() || !f.getName().startsWith(key + ".")) {
                        continue;
                    }
                    if (best == null || f.lastModified() > best.lastModified()) {
                        best = f;
                    }
                }
            }
            return best;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 读文件末尾 maxBytes，丢掉被截断的第一行 */
    private String readTail(File file, long maxBytes) {
        if (file == null || !file.exists()) {
            return "";
        }
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long length = raf.length();
            long start = Math.max(0, length - maxBytes);
            raf.seek(start);
            byte[] buffer = new byte[(int) (length - start)];
            raf.readFully(buffer);
            String text = new String(buffer, StandardCharsets.UTF_8);
            if (start > 0) {
                int idx = text.indexOf('\n');
                text = idx >= 0 ? text.substring(idx + 1) : "";
            }
            return text;
        } catch (Throwable t) {
            return "";
        }
    }

    /** 读取日志展示内容；运行详情过滤旧版本写入的业务镜像行，原文件保持不动。 */
    private String readDisplayTail(File file, long maxBytes) {
        String text = readTail(file, maxBytes);
        if (!ddLog || !"runtime".equals(logKey) || text == null || text.isEmpty()) {
            return text;
        }
        String[] lines = text.split("\n", -1);
        StringBuilder out = new StringBuilder(text.length());
        for (String line : lines) {
            if (OLD_RUNTIME_MIRROR_RE.matcher(line).find()) {
                continue;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(line);
        }
        return out.toString();
    }

    private void load(boolean toBottom) {
        int keepY = scrollView.getScrollY();
        File file = currentFile();
        fileSize = (file != null && file.exists()) ? file.length() : 0L;
        raw = readDisplayTail(file, loadedBytes);
        autoLastSize = fileSize;
        autoLastModified = (file != null && file.exists()) ? file.lastModified() : -1L;
        loadRuns();
        buildGroups();
        if (firstLoad) {
            // 第一次打开：轮次模式只展开最后一轮（网页版同规则）
            resetToLastRound();
            firstLoad = false;
        }
        render(toBottom);
        if (!toBottom) {
            scrollView.post(() -> scrollView.scrollTo(0, keepY));
        }
    }

    // ==================== 轮次解析 ====================

    private void loadRuns() {
        runs.clear();
        String text;
        if ("record".equals(logKey)) {
            text = raw;
        } else {
            text = readTail(fileOfKey("record"), RUN_READ_BYTES);
        }
        Matcher m = RUN_RE.matcher(text == null ? "" : text);
        while (m.find()) {
            Run r = new Run();
            r.ms = ((Integer.parseInt(m.group(1)) * 3600
                    + Integer.parseInt(m.group(2)) * 60
                    + Integer.parseInt(m.group(3))) * 1000L) + Integer.parseInt(m.group(4));
            String nick = m.group(5);
            int dot = nick.indexOf('·');
            if (dot > 0) {
                nick = nick.substring(0, dot);
            }
            int tail = nick.lastIndexOf('（');
            if (tail > 0 && nick.endsWith("）")) {
                String note = nick.substring(tail);
                if (note.contains("用户手动切换") || note.contains("轮次等待中")) {
                    nick = nick.substring(0, tail);
                }
            }
            String uid = "";
            Matcher uidMatcher = UID_TAIL_RE.matcher(nick.trim());
            if (uidMatcher.matches()) {
                uid = uidMatcher.group(2);
                nick = uidMatcher.group(1).trim();
            } else {
                nick = nick.trim();
            }
            r.uid = uid;
            r.nick = nick;
            r.n = runs.size() + 1;
            runs.add(r);
        }
        for (int i = 0; i < runs.size(); i++) {
            runs.get(i).end = i + 1 < runs.size() ? runs.get(i + 1).ms : Long.MAX_VALUE;
        }
    }

    private Long lineMs(String line) {
        Matcher m = TIME_RE.matcher(line == null ? "" : line);
        if (!m.find()) {
            return null;
        }
        return ((Integer.parseInt(m.group(1)) * 3600
                + Integer.parseInt(m.group(2)) * 60
                + Integer.parseInt(m.group(3))) * 1000L) + Integer.parseInt(m.group(4));
    }

    private String fmtMs(long ms) {
        if (ms < 0) {
            return "";
        }
        long s = ms / 1000;
        return String.format(Locale.US, "%02d:%02d:%02d",
                s / 3600, (s % 3600) / 60, s % 60);
    }

    private void buildGroups() {
        groups.clear();
        runToMerged.clear();

        String[] lines = (raw == null ? "" : raw).split("\n", -1);
        Group lead = new Group();
        lead.n = 0;
        lead.nick = "账号未标识";

        Map<Integer, List<String>> map = new LinkedHashMap<>();
        Long curMs = null;
        for (String line : lines) {
            Long ms = lineMs(line);
            if (ms != null) {
                curMs = ms;
            }
            long t = ms != null ? ms : (curMs == null ? -1L : curMs);
            if (t < 0) {
                lead.lines.add(line);
                continue;
            }
            if (runs.isEmpty() || t < runs.get(0).ms) {
                lead.lines.add(line);
                continue;
            }
            Run hit = null;
            for (Run r : runs) {
                if (t >= r.ms && t < r.end) {
                    hit = r;
                    break;
                }
            }
            if (hit == null) {
                lead.lines.add(line);
                continue;
            }
            List<String> list = map.get(hit.n);
            if (list == null) {
                list = new ArrayList<>();
                map.put(hit.n, list);
            }
            list.add(line);
        }

        List<Group> out = new ArrayList<>();
        if (!lead.lines.isEmpty() && !runs.isEmpty()) {
            out.add(lead);
        }
        for (Run r : runs) {
            List<String> list = map.get(r.n);
            if (list == null || list.isEmpty()) {
                continue;
            }
            Group g = new Group();
            g.n = r.n;
            g.nick = r.nick;
            g.uid = r.uid;
            g.ms = r.ms;
            g.lines = list;
            out.add(g);
        }
        if (runs.isEmpty() && lines.length > 0) {
            Group g = new Group();
            g.n = 0;
            for (String line : lines) {
                if (!line.isEmpty()) {
                    g.lines.add(line);
                }
            }
            if (!g.lines.isEmpty()) {
                out.add(g);
            }
        }
        for (Group g : out) {
            g.time = fmtMs(g.ms);
            g.memberRuns.add(g.n);
        }

        // 相邻且同一账号的轮次合并，中间插一行「重新启动」
        List<Group> merged = new ArrayList<>();
        for (Group g : out) {
            Group last = merged.isEmpty() ? null : merged.get(merged.size() - 1);
            if (last != null && g.n != 0 && last.n != 0
                    && sameAccount(last, g)) {
                last.lines.add("—— " + g.time + " 重新启动 ——");
                last.lines.addAll(g.lines);
                last.merges++;
                last.memberRuns.add(g.n);
                if (last.uid.isEmpty()) {
                    last.uid = g.uid;
                }
            } else {
                Group copy = new Group();
                copy.n = g.n;
                copy.nick = g.nick;
                copy.uid = g.uid;
                copy.ms = g.ms;
                copy.time = g.time;
                copy.lines = new ArrayList<>(g.lines);
                copy.memberRuns = new ArrayList<>(g.memberRuns);
                merged.add(copy);
            }
        }

        int seq = 0;
        for (Group g : merged) {
            if (g.n != 0) {
                g.n = ++seq;
            }
        }
        for (Group g : merged) {
            for (int runNo : g.memberRuns) {
                runToMerged.put(runNo, g.n);
            }
        }
        groups.addAll(merged);
    }

    /** 账号 UID 都已知时按 UID 合并；老格式没有 UID 时退回昵称。 */
    private static boolean sameAccount(Group a, Group b) {
        if (a == null || b == null) {
            return false;
        }
        if (!a.uid.isEmpty() && !b.uid.isEmpty()) {
            return a.uid.equals(b.uid);
        }
        return !a.nick.isEmpty() && a.nick.equals(b.nick);
    }

    private int roundForMs(long ms) {
        if (ms < 0 || runs.isEmpty()) {
            return 0;
        }
        for (Run r : runs) {
            if (ms >= r.ms && ms < r.end) {
                Integer m = runToMerged.get(r.n);
                return m == null ? r.n : m;
            }
        }
        return 0;
    }

    // ==================== 渲染 ====================

    private String keyword() {
        return etKeyword.getText() == null ? "" : etKeyword.getText().toString().trim();
    }

    private void render(boolean toBottom) {
        String kw = keyword();
        boolean searching = !kw.isEmpty();

        tvViewMode.setText(roundMode ? "平铺" : "轮次");
        tvCollapse.setVisibility(roundMode && !searching ? View.VISIBLE : View.INVISIBLE);
        tvCollapse.setText(collapseAll ? "展开" : "收拢");

        focusBody = null;
        focusOffset = -1;

        if (roundMode && searching) {
            tvFlat.setVisibility(View.GONE);
            roundsBox.setVisibility(View.GONE);
            resultsBox.setVisibility(View.VISIBLE);
            matchNav.setVisibility(View.GONE);
            renderSearch(kw);
        } else if (roundMode) {
            tvFlat.setVisibility(View.GONE);
            resultsBox.setVisibility(View.GONE);
            roundsBox.setVisibility(View.VISIBLE);
            matchNav.setVisibility(View.GONE);
            renderRounds();
        } else {
            roundsBox.setVisibility(View.GONE);
            resultsBox.setVisibility(View.GONE);
            tvFlat.setVisibility(View.VISIBLE);
            renderFlat(kw);
        }

        updateMoreBar();
        if (toBottom) {
            scrollToBottom();
        } else {
            scrollView.post(() -> {
                if (focusBody != null) {
                    scrollToFocusLine();
                }
                updateToBottomButton();
            });
        }
    }

    private void renderFlat(String kw) {
        flatMatches.clear();
        matchIndex = -1;
        if (raw.isEmpty()) {
            tvFlat.setText("暂无日志");
            matchNav.setVisibility(View.GONE);
            return;
        }
        if (kw.isEmpty()) {
            tvFlat.setText(raw);
            matchNav.setVisibility(View.GONE);
            return;
        }

        String plain = normalizePattern(kw);

        // 平铺模式：普通/通配统一按行匹配，命中的整行高亮，1/N 按行导航
        SpannableString span = new SpannableString(raw);
        int lineStart = 0;
        int len = raw.length();
        while (lineStart <= len) {
            int nl = raw.indexOf('\n', lineStart);
            int lineEnd = nl < 0 ? len : nl;
            if (lineEnd > lineStart) {
                String line = raw.substring(lineStart, lineEnd);
                if (wildMatch(plain, line)) {
                    flatMatches.add(new int[]{lineStart, lineEnd});
                    span.setSpan(new BackgroundColorSpan(HL_COLOR), lineStart, lineEnd,
                            SpannableString.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            if (nl < 0) {
                break;
            }
            lineStart = nl + 1;
        }
        tvFlat.setText(span);
        matchNav.setVisibility(View.VISIBLE);
        if (flatMatches.isEmpty()) {
            tvMatchInfo.setText("没有匹配");
            return;
        }
        matchIndex = 0;
        tvMatchInfo.setText("1/" + flatMatches.size());
        scrollView.post(this::scrollToMatch);
    }

    private void renderRounds() {
        roundsBox.removeAllViews();
        if (groups.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无日志");
            empty.setTextSize(13);
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(Color.parseColor("#969799"));
            empty.setPadding(0, dp(40), 0, 0);
            roundsBox.addView(empty);
            return;
        }
        for (Group g : groups) {
            roundsBox.addView(roundCard(g));
        }
    }

    private View roundCard(final Group g) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.st_bg_card);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(8);
        card.setLayoutParams(cardParams);
        card.setTag(g.n);

        final boolean open = !collapseAll || expanded.contains(g.n);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundResource(R.drawable.st_bg_round_head);
        head.setPadding(dp(12), dp(10), dp(12), dp(10));
        head.setOnClickListener(v -> {
            // 与网页一致：展开/收起后补偿滚动，画面不跳
            int screenY = roundsBox.getTop() + card.getTop() - scrollView.getScrollY();
            if (collapseAll) {
                if (!expanded.remove(g.n)) {
                    expanded.add(g.n);
                }
            } else {
                collapseAll = true;
                expanded.clear();
                expanded.add(g.n);
            }
            render(false);
            scrollView.post(() -> {
                View target = findRoundCard(g.n);
                if (target != null) {
                    int y = roundsBox.getTop() + target.getTop() - screenY;
                    scrollView.scrollTo(0, Math.max(0, y));
                }
            });
        });

        TextView title = new TextView(this);
        title.setText("第 " + g.n + " 轮");
        title.setTextSize(13.5f);
        title.setTextColor(Color.parseColor("#216EEE"));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title);

        if (!g.nick.isEmpty()) {
            TextView nick = new TextView(this);
            nick.setText(g.nick);
            nick.setTextSize(12.5f);
            nick.setTextColor(Color.parseColor("#1F7A3D"));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            np.leftMargin = dp(8);
            head.addView(nick, np);
        }

        if (!g.time.isEmpty()) {
            TextView time = new TextView(this);
            time.setText(g.time);
            time.setTextSize(12f);
            time.setTextColor(Color.parseColor("#9B9C9C"));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.leftMargin = dp(8);
            head.addView(time, tp);
        }

        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        TextView count = new TextView(this);
        count.setText(g.lines.size() + " 条");
        count.setTextSize(12f);
        count.setTextColor(Color.parseColor("#9B9C9C"));
        head.addView(count);

        TextView arrow = new TextView(this);
        arrow.setText(open ? "▾" : "▸");
        arrow.setTextSize(12f);
        arrow.setTextColor(Color.parseColor("#9B9C9C"));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.leftMargin = dp(8);
        head.addView(arrow, ap);

        card.addView(head);

        if (open) {
            TextView body = new TextView(this);
            body.setTextSize(12.5f);
            body.setTypeface(Typeface.MONOSPACE);
            body.setTextColor(Color.parseColor("#323233"));
            body.setTextIsSelectable(true);
            body.setPadding(dp(12), dp(2), dp(12), dp(10));

            SpannableStringBuilder sb = new SpannableStringBuilder();
            if (g.merges > 1) {
                sb.append("—— 本轮合并 ").append(String.valueOf(g.merges)).append(" 次运行 ——\n");
            }
            boolean focusHit = false;
            for (int i = 0; i < g.lines.size(); i++) {
                String line = g.lines.get(i);
                if (i > 0 || sb.length() > 0) {
                    sb.append('\n');
                }
                if (!focusHit && focusLine != null && g.n == focusRound && focusLine.equals(line)) {
                    focusOffset = sb.length();
                    int start = sb.length();
                    sb.append(line);
                    sb.setSpan(new BackgroundColorSpan(HL_COLOR), start, sb.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    focusHit = true;
                    focusBody = body;
                    continue;
                }
                sb.append(line);
            }
            body.setText(sb);
            card.addView(body);
        }

        return card;
    }

    private void renderSearch(String kw) {
        resultsBox.removeAllViews();
        String plain = normalizePattern(kw);
        boolean wildcard = plain.indexOf('*') >= 0 || plain.indexOf('?') >= 0;
        String[] lines = (raw == null ? "" : raw).split("\n", -1);
        Long curMs = null;
        int shown = 0;
        boolean truncated = false;

        java.util.Map<Integer, String> nickOf = new LinkedHashMap<>();
        for (Group g : groups) {
            nickOf.put(g.n, g.nick);
        }

        String lastNick = null;
        for (String line : lines) {
            Long ms = lineMs(line);
            if (ms != null) {
                curMs = ms;
            }
            boolean match = wildcard
                    ? wildMatch(plain, line)
                    : line.contains(plain);
            if (!match) {
                continue;
            }
            if (shown >= MAX_SEARCH_ROWS) {
                truncated = true;
                break;
            }
            long t = ms != null ? ms : (curMs == null ? -1L : curMs);
            final int round = roundForMs(t);
            final String target = line;

            String nick = nickOf.get(round);
            if (round == 0 && TextUtils.isEmpty(nick)) {
                nick = "账号未标识";
            }
            boolean showNick = nick != null && !nick.isEmpty() && !nick.equals(lastNick);
            if (nick != null && !nick.isEmpty()) {
                lastNick = nick;
            }

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackgroundResource(R.drawable.st_bg_card);
            row.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.bottomMargin = dp(6);
            row.setLayoutParams(rowParams);
            row.setOnClickListener(v -> jumpToResult(round, target));

            LinearLayout meta = new LinearLayout(this);
            meta.setOrientation(LinearLayout.HORIZONTAL);
            meta.setGravity(Gravity.CENTER_VERTICAL);

            TextView roundTag = new TextView(this);
            roundTag.setText("第" + round + "轮");
            roundTag.setTextSize(12f);
            roundTag.setTextColor(Color.parseColor("#216EEE"));
            roundTag.setTypeface(Typeface.DEFAULT_BOLD);
            meta.addView(roundTag);

            TextView timeTag = new TextView(this);
            timeTag.setText(fmtMs(t));
            timeTag.setTextSize(11.5f);
            timeTag.setTextColor(Color.parseColor("#9B9C9C"));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.leftMargin = dp(6);
            meta.addView(timeTag, tp);

            meta.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

            if (showNick) {
                TextView nickTag = new TextView(this);
                nickTag.setText(nick);
                nickTag.setTextSize(11.5f);
                nickTag.setTextColor(Color.parseColor("#1F7A3D"));
                meta.addView(nickTag);
            }
            row.addView(meta);

            TextView text = new TextView(this);
            text.setTextSize(12.5f);
            text.setTextColor(Color.parseColor("#323233"));
            text.setText(highlightLine(line, plain, wildcard));
            LinearLayout.LayoutParams tparams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tparams.topMargin = dp(2);
            row.addView(text, tparams);

            resultsBox.addView(row);
            shown++;
        }

        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("无匹配");
            empty.setTextSize(13);
            empty.setGravity(Gravity.CENTER);
            empty.setTextColor(Color.parseColor("#969799"));
            empty.setPadding(0, dp(40), 0, 0);
            resultsBox.addView(empty);
        } else if (truncated) {
            TextView tip = new TextView(this);
            tip.setText("结果过多，仅显示前 " + shown + " 条");
            tip.setTextSize(12);
            tip.setGravity(Gravity.CENTER);
            tip.setTextColor(Color.parseColor("#969799"));
            tip.setPadding(0, dp(10), 0, dp(10));
            resultsBox.addView(tip);
        }
    }

    private CharSequence highlightLine(String line, String plain, boolean wildcard) {
        if (plain.isEmpty() || line == null || line.isEmpty()) {
            return line;
        }
        List<int[]> ranges = new ArrayList<>();
        if (!wildcard) {
            int from = 0;
            while (true) {
                int p = line.indexOf(plain, from);
                if (p < 0) {
                    break;
                }
                ranges.add(new int[]{p, p + plain.length()});
                from = p + plain.length();
            }
        } else {
            // 通配模式只高亮字面关键词片段（* ? 隔开的部分），中间任意内容不染色
            for (String frag : plain.split("[*?]+")) {
                if (frag.isEmpty()) {
                    continue;
                }
                int from = 0;
                while (true) {
                    int p = line.indexOf(frag, from);
                    if (p < 0) {
                        break;
                    }
                    ranges.add(new int[]{p, p + frag.length()});
                    from = p + frag.length();
                }
            }
        }
        if (ranges.isEmpty()) {
            return line;
        }
        java.util.Collections.sort(ranges, (a, b) -> a[0] != b[0] ? a[0] - b[0] : a[1] - b[1]);
        SpannableStringBuilder sb = new SpannableStringBuilder(line);
        int curStart = -1;
        int curEnd = -1;
        for (int[] r : ranges) {
            if (curStart < 0) {
                curStart = r[0];
                curEnd = r[1];
            } else if (r[0] <= curEnd) {
                if (r[1] > curEnd) {
                    curEnd = r[1];
                }
            } else {
                sb.setSpan(new BackgroundColorSpan(HL_COLOR), curStart, curEnd,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                curStart = r[0];
                curEnd = r[1];
            }
        }
        if (curStart >= 0) {
            sb.setSpan(new BackgroundColorSpan(HL_COLOR), curStart, curEnd,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    // ==================== 搜索规则 ====================

    /** 全角？＊ 转半角，空格当任意通配 */
    private String normalizePattern(String kw) {
        return kw.replace('？', '?').replace('＊', '*')
                .replaceAll("[ \\u3000]+", "*");
    }

    private boolean wildMatch(String pattern, String text) {
        if (pattern.isEmpty()) {
            return false;
        }
        if (pattern.indexOf('*') < 0 && pattern.indexOf('?') < 0) {
            return text != null && text.contains(pattern);
        }
        StringBuilder re = new StringBuilder();
        for (char ch : pattern.toCharArray()) {
            if (ch == '*') {
                re.append(".*");
            } else if (ch == '?') {
                re.append('.');
            } else {
                re.append(Pattern.quote(String.valueOf(ch)));
            }
        }
        try {
            return Pattern.compile(re.toString()).matcher(text == null ? "" : text).find();
        } catch (Throwable t) {
            return text != null && text.contains(pattern);
        }
    }

    private void jumpToResult(int round, String line) {
        suppressTextChange = true;
        etKeyword.setText("");
        suppressTextChange = false;
        tvClearKw.setVisibility(View.GONE);
        focusRound = round;
        focusLine = line;
        collapseAll = true;
        expanded.clear();
        expanded.add(round);
        render(false);
    }

    private void jumpMatch(int delta) {
        if (flatMatches.isEmpty()) {
            return;
        }
        matchIndex = (matchIndex + delta + flatMatches.size()) % flatMatches.size();
        tvMatchInfo.setText((matchIndex + 1) + "/" + flatMatches.size());
        scrollToMatch();
    }

    private void scrollToMatch() {
        if (matchIndex < 0 || matchIndex >= flatMatches.size()) {
            return;
        }
        try {
            android.text.Layout layout = tvFlat.getLayout();
            if (layout == null) {
                return;
            }
            int offset = flatMatches.get(matchIndex)[0];
            int line = layout.getLineForOffset(offset);
            int y = tvFlat.getTop() + layout.getLineTop(line);
            scrollView.smoothScrollTo(0, Math.max(0, y - dp(80)));
        } catch (Throwable ignored) {
        }
    }

    private void scrollToFocusLine() {
        try {
            if (focusBody == null || focusOffset < 0) {
                return;
            }
            android.text.Layout layout = focusBody.getLayout();
            if (layout == null) {
                return;
            }
            int line = layout.getLineForOffset(focusOffset);
            int[] bodyLoc = new int[2];
            focusBody.getLocationInWindow(bodyLoc);
            int[] scrollLoc = new int[2];
            scrollView.getLocationInWindow(scrollLoc);
            int y = bodyLoc[1] - scrollLoc[1] + scrollView.getScrollY() + layout.getLineTop(line);
            scrollView.smoothScrollTo(0, Math.max(0, y - dp(120)));
        } catch (Throwable ignored) {
        }
    }

    // ==================== 其它 ====================

    private View findRoundCard(int round) {
        for (int i = 0; i < roundsBox.getChildCount(); i++) {
            View child = roundsBox.getChildAt(i);
            if (child != null && child.getTag() instanceof Integer
                    && ((Integer) child.getTag()) == round) {
                return child;
            }
        }
        return null;
    }

    private void resetToLastRound() {
        collapseAll = true;
        expanded.clear();
        int last = lastRoundNumber();
        if (last > 0) {
            expanded.add(last);
        }
        // 与网页一致：没有轮次标记时保持折叠（第 0 轮也收着）
    }

    private int lastRoundNumber() {
        for (int i = groups.size() - 1; i >= 0; i--) {
            if (groups.get(i).n > 0) {
                return groups.get(i).n;
            }
        }
        return 0;
    }

    /** 直接滚到 ScrollView 子内容底部，不依赖焦点查找。 */
    private void scrollToBottom() {
        scrollView.post(() -> {
            View child = scrollView.getChildAt(0);
            scrollView.scrollTo(0, child == null ? 0 : child.getHeight());
            updateToBottomButton();
        });
    }

    private void updateMoreBar() {
        if (fileSize > loadedBytes) {
            long mb = Math.max(1, Math.round(loadedBytes / 1024.0 / 1024.0));
            tvMore.setText("仅显示最近 " + mb + "MB，更早日志未加载（点击加载更多）");
            tvMore.setVisibility(View.VISIBLE);
        } else {
            tvMore.setVisibility(View.GONE);
        }
    }

    private void updateToBottomButton() {
        try {
            View child = scrollView.getChildAt(0);
            if (child == null) {
                tvToBottom.setVisibility(View.GONE);
                return;
            }
            boolean atBottom = scrollView.getScrollY() + scrollView.getHeight()
                    >= child.getMeasuredHeight() - dp(80);
            tvToBottom.setVisibility(atBottom ? View.GONE : View.VISIBLE);
        } catch (Throwable t) {
            tvToBottom.setVisibility(View.GONE);
        }
    }

    private void autoRefresh() {
        if (isFinishing() || !keyword().isEmpty()) {
            return;
        }
        File file = currentFile();
        long size = (file != null && file.exists()) ? file.length() : 0L;
        long modified = (file != null && file.exists()) ? file.lastModified() : -1L;
        if (size == autoLastSize && modified == autoLastModified) {
            return;
        }
        View child = scrollView.getChildAt(0);
        boolean atBottom = child != null && scrollView.getScrollY() + scrollView.getHeight()
                >= child.getMeasuredHeight() - dp(60);
        int keepY = scrollView.getScrollY();
        int oldLastRound = lastRoundNumber();
        boolean oldLastWasOpen = oldLastRound > 0 && (!collapseAll || expanded.contains(oldLastRound));
        fileSize = size;
        autoLastSize = size;
        autoLastModified = modified;
        raw = readDisplayTail(file, loadedBytes);
        loadRuns();
        buildGroups();
        if (atBottom) {
            if (roundMode && collapseAll && (oldLastRound <= 0 || oldLastWasOpen)) {
                int newest = lastRoundNumber();
                if (newest > 0) {
                    expanded.add(newest);
                }
            }
            render(true);
        } else {
            render(false);
            scrollView.post(() -> scrollView.scrollTo(0, keepY));
        }
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle("清空日志")
                .setMessage("确定清空「" + logName + "」今日日志？此操作不可恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清空", (dialog, which) -> {
                    File file = currentFile();
                    if (file != null && file.exists()) {
                        // 清空即截断为 0 字节，保留文件本身
                        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
                            raf.setLength(0);
                        } catch (Throwable ignored) {
                        }
                    }
                    loadedBytes = CHUNK_BYTES;
                    load(true);
                })
                .show();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
