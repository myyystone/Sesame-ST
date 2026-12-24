package io.github.stone.sesame.ui;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import io.github.stone.sesame.ui.nativeui.AboutContent;
import io.github.stone.sesame.util.Log;

/**
 * 使用说明独立页（v21163）：借鉴 GR 2.1.4 的 UserGuideActivity。
 * 读 assets/manual.md（当前先照 GR 的），转成 HTML 用 WebView 显示：
 * 一级 / 二级可折叠，支持关键词搜索高亮与展开/收起按钮。
 */
public class NativeManualActivity extends AppCompatActivity {

    private static final int C_BLUE = 0xFF216EEE;
    private static final int C_TEXT = 0xFF1A1A1A;
    private static final int C_SUB = 0xFF8A919C;

    private WebView webView;
    private View loadingView;
    private boolean pageReady = false;
    private String pendingQuery;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        loadGuide();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF4F4F4);

        // 顶栏：‹ 使用说明
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(0xFFFFFFFF);
        top.setPadding(dp(8), dp(8), dp(12), dp(8));

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(26f);
        back.setTextColor(C_BLUE);
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(8), 0, dp(8), dp(2));
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        top.addView(titles, tlp);

        TextView title = new TextView(this);
        title.setText("使用说明");
        title.setTextSize(18f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(C_TEXT);
        titles.addView(title);

        TextView sub = new TextView(this);
        sub.setText("当前先照 GR 2.1.4 版（2026-12-24），后续再优化");
        sub.setTextSize(11f);
        sub.setTextColor(C_SUB);
        titles.addView(sub);

        root.addView(top);

        // 搜索框
        LinearLayout searchWrap = new LinearLayout(this);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setBackground(roundBg(0xFFFFFFFF, 22, 0xFFE3E6EA, 1));
        LinearLayout.LayoutParams swlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        swlp.setMargins(dp(10), dp(8), dp(10), dp(2));
        root.addView(searchWrap, swlp);
        searchWrap.setPadding(dp(14), 0, dp(5), 0);

        EditText etSearch = new EditText(this);
        etSearch.setHint("输入关键词后点搜索");
        etSearch.setHintTextColor(0xFF9AA0A6);
        etSearch.setTextSize(14f);
        etSearch.setTextColor(0xFF333333);
        etSearch.setBackground(null);
        etSearch.setSingleLine(true);
        etSearch.setInputType(InputType.TYPE_CLASS_TEXT);
        etSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        etSearch.setPadding(0, 0, dp(4), 0);
        searchWrap.addView(etSearch, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        TextView btnSearch = new TextView(this);
        btnSearch.setText("搜索");
        btnSearch.setTextSize(13f);
        btnSearch.setTextColor(0xFFFFFFFF);
        btnSearch.setGravity(Gravity.CENTER);
        btnSearch.setBackground(roundBg(C_BLUE, 16, 0, 0));
        btnSearch.setPadding(dp(12), 0, dp(12), 0);
        searchWrap.addView(btnSearch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));

        TextView btnClear = new TextView(this);
        btnClear.setText("清空");
        btnClear.setTextSize(13f);
        btnClear.setTextColor(C_BLUE);
        btnClear.setGravity(Gravity.CENTER);
        btnClear.setBackground(roundBg(0xFFE8F0FE, 16, 0, 0));
        btnClear.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        clp.leftMargin = dp(6);
        searchWrap.addView(btnClear, clp);

        // 展开 / 收起按钮行
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        al.setMargins(dp(8), dp(4), dp(8), dp(4));
        root.addView(actions, al);

        TextView expandAll = actionButton("展开全部");
        TextView expandL1 = actionButton("展开一级");
        TextView expandL2 = actionButton("展开二级");
        TextView collapseL2 = actionButton("收起二级");
        TextView collapseAll = actionButton("全部收起");
        actions.addView(expandAll);
        actions.addView(expandL1);
        actions.addView(expandL2);
        actions.addView(collapseL2);
        actions.addView(collapseAll);

        // WebView + 加载遮罩
        FrameLayout frame = new FrameLayout(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(frame, flp);

        webView = new WebView(this);
        frame.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        loadingView = new LinearLayout(this);
        ((LinearLayout) loadingView).setOrientation(LinearLayout.VERTICAL);
        ((LinearLayout) loadingView).setGravity(Gravity.CENTER);
        loadingView.setBackgroundColor(0xFFF4F4F4);
        TextView loadingText = new TextView(this);
        loadingText.setText("正在加载说明…");
        loadingText.setTextSize(14f);
        loadingText.setTextColor(C_SUB);
        ((LinearLayout) loadingView).addView(loadingText);
        frame.addView(loadingView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDefaultTextEncodingName("utf-8");
        webView.setBackgroundColor(0xFFF4F4F4);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                hideLoading();
                pageReady = true;
                if (pendingQuery != null) {
                    String query = pendingQuery;
                    pendingQuery = null;
                    applyQuery(query);
                }
            }
        });

        btnSearch.setOnClickListener(v -> applyQuery(etSearch.getText().toString()));
        btnClear.setOnClickListener(v -> {
            etSearch.setText("");
            applyQuery("");
        });
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                applyQuery(etSearch.getText().toString());
                return true;
            }
            return false;
        });
        expandAll.setOnClickListener(v -> evaluate("expandAll()"));
        expandL1.setOnClickListener(v -> evaluate("expandLevel(1)"));
        expandL2.setOnClickListener(v -> evaluate("expandLevel(2)"));
        collapseL2.setOnClickListener(v -> evaluate("collapseLevel(2)"));
        collapseAll.setOnClickListener(v -> evaluate("collapseAll()"));

        return root;
    }

    private TextView actionButton(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(11f);
        tv.setTextColor(C_BLUE);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundBg(0xFFE8F0FE, 16, 0, 0));
        tv.setPadding(dp(2), 0, dp(2), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void loadGuide() {
        String text = AboutContent.loadManual(this);
        if (TextUtils.isEmpty(text) || TextUtils.isEmpty(text.trim())) {
            showMessage("未找到使用说明");
            return;
        }
        try {
            JSONArray data = parseMarkdown(text);
            pageReady = false;
            webView.loadDataWithBaseURL(null, buildHtml(data), "text/html", "UTF-8", null);
        } catch (Exception e) {
            Log.printStackTrace("NativeManualActivity", e);
            showMessage("使用说明解析失败：" + e.getMessage());
        }
    }

    private void applyQuery(String query) {
        if (webView == null) {
            return;
        }
        if (!pageReady) {
            pendingQuery = query == null ? "" : query;
            return;
        }
        webView.evaluateJavascript("render(" + JSONObject.quote(query == null ? "" : query) + ")", null);
    }

    private void evaluate(String script) {
        if (webView != null && pageReady) {
            webView.evaluateJavascript(script, null);
        }
    }

    private void hideLoading() {
        if (loadingView != null) {
            loadingView.setVisibility(View.GONE);
        }
    }

    private void showMessage(String message) {
        String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<style>body{margin:0;padding:24px;background:#F4F4F4;color:#666;"
                + "font-family:sans-serif;font-size:15px;line-height:1.7;white-space:pre-wrap;}</style>"
                + "</head><body>" + escapeHtml(message) + "</body></html>";
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
    }

    /**
     * 解析为 [{title, subs:[{title, blocks:[{title, lines:[]}]}]}] 结构（同 GR）：
     * 一级“一、”、二级“（一）”为可折叠节点；三级“1.”与四级“（1）”归入同一块。
     */
    private JSONArray parseMarkdown(String text) throws JSONException {
        JSONArray sections = new JSONArray();
        JSONObject section = null;
        JSONObject sub = null;
        JSONObject block = null;
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (isLevel1(line)) {
                section = new JSONObject();
                section.put("title", stripMarkdown(line));
                section.put("subs", new JSONArray());
                sections.put(section);
                sub = null;
                block = null;
            } else if (isLevel2(line)) {
                section = ensureSection(sections, section);
                sub = new JSONObject();
                sub.put("title", stripMarkdown(line));
                sub.put("blocks", new JSONArray());
                section.getJSONArray("subs").put(sub);
                block = null;
            } else if (isLevel3(line)) {
                section = ensureSection(sections, section);
                sub = ensureSub(section, sub);
                block = new JSONObject();
                block.put("title", stripMarkdown(line));
                block.put("lines", new JSONArray());
                sub.getJSONArray("blocks").put(block);
            } else {
                section = ensureSection(sections, section);
                sub = ensureSub(section, sub);
                block = ensureBlock(sub, block);
                block.getJSONArray("lines").put(stripMarkdown(line));
            }
        }
        return sections;
    }

    private JSONObject ensureSection(JSONArray sections, JSONObject section) throws JSONException {
        if (section != null) {
            return section;
        }
        JSONObject created = new JSONObject();
        created.put("title", "");
        created.put("subs", new JSONArray());
        sections.put(created);
        return created;
    }

    private JSONObject ensureSub(JSONObject section, JSONObject sub) throws JSONException {
        if (sub != null) {
            return sub;
        }
        JSONObject created = new JSONObject();
        created.put("title", "");
        created.put("blocks", new JSONArray());
        section.getJSONArray("subs").put(created);
        return created;
    }

    private JSONObject ensureBlock(JSONObject sub, JSONObject block) throws JSONException {
        if (block != null) {
            return block;
        }
        JSONObject created = new JSONObject();
        created.put("title", "");
        created.put("lines", new JSONArray());
        sub.getJSONArray("blocks").put(created);
        return created;
    }

    private static boolean isLevel1(String line) {
        if (line.startsWith("# ")) {
            return true;
        }
        int i = 0;
        while (i < line.length() && "一二三四五六七八九十百零〇".indexOf(line.charAt(i)) >= 0) {
            i++;
        }
        return i > 0 && i < line.length() && line.charAt(i) == '、';
    }

    private static boolean isLevel2(String line) {
        if (line.startsWith("## ")) {
            return true;
        }
        if (line.length() < 3) {
            return false;
        }
        char open = line.charAt(0);
        if (open != '（' && open != '(') {
            return false;
        }
        return "一二三四五六七八九十百零〇".indexOf(line.charAt(1)) >= 0;
    }

    private static boolean isLevel3(String line) {
        if (line.startsWith("### ")) {
            return true;
        }
        int i = 0;
        while (i < line.length() && Character.isDigit(line.charAt(i))) {
            i++;
        }
        return i > 0 && i < line.length() && line.charAt(i) == '.';
    }

    private static String stripMarkdown(String line) {
        if (line.startsWith("### ")) {
            return line.substring(4).trim();
        }
        if (line.startsWith("## ")) {
            return line.substring(3).trim();
        }
        if (line.startsWith("# ")) {
            return line.substring(2).trim();
        }
        return line;
    }

    private String buildHtml(JSONArray data) {
        String json = data.toString().replace("</", "<\\/");
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<style>"
                + "body{margin:0;padding:10px;background:#F4F4F4;color:#333;"
                + "font-family:-apple-system,'PingFang SC','Microsoft YaHei',sans-serif;font-size:15px;}"
                + ".card{background:#fff;border-radius:8px;margin:0 0 10px;overflow:hidden;"
                + "box-shadow:0 1px 3px rgba(0,0,0,.08);}"
                + ".sec-h{display:flex;align-items:center;padding:12px 14px;font-size:16px;"
                + "font-weight:bold;color:#216EEE;cursor:pointer;}"
                + ".sec-b{display:none;}"
                + ".card.open>.sec-b{display:block;}"
                + ".sub{border-top:1px solid #f0f0f0;}"
                + ".sub-h{display:flex;align-items:center;padding:10px 14px 10px 24px;"
                + "font-weight:bold;color:#333;background:#fafafa;cursor:pointer;}"
                + ".sub-b{display:none;padding:2px 16px 10px 38px;line-height:1.75;color:#555;}"
                + ".sub.open>.sub-b{display:block;}"
                + ".arrow{display:inline-flex;align-items:center;justify-content:center;"
                + "width:16px;height:16px;flex:0 0 16px;margin-right:4px;}"
                + ".arrow::before{content:'';display:block;width:5px;height:5px;"
                + "border-right:2px solid #A8ADB4;border-bottom:2px solid #A8ADB4;"
                + "transform:rotate(-45deg);transition:transform .2s ease,border-color .2s ease;}"
                + ".card.open>.sec-h .arrow::before,.sub.open>.sub-h .arrow::before{"
                + "transform:rotate(45deg);border-color:#216EEE;}"
                + "p{margin:6px 0;}"
                + "mark{background:#ffeb3b;color:#d32f2f;border-radius:2px;padding:0 1px;}"
                + ".empty{text-align:center;color:#999;padding:40px 0;}"
                + ".filter .sec-h,.filter .sub-h{cursor:default;}"
                + "</style></head><body><div id=\"content\"></div>"
                + "<script>var DATA=" + json + ";"
                + "function esc(s){return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');}"
                + "function has(s,q){return s&&String(s).toLowerCase().indexOf(q)>=0;}"
                + "function hl(s,q){var e=esc(s);if(!q)return e;var lower=e.toLowerCase();"
                + "var out='',i=0;while(true){var p=lower.indexOf(q,i);if(p<0){out+=e.substring(i);break;}"
                + "out+=e.substring(i,p)+'<mark>'+e.substring(p,p+q.length)+'</mark>';i=p+q.length;}return out;}"
                + "function lineHtml(line,q){var t=line,b=false;if(t.indexOf('- ')===0){b=true;t=t.substring(2);}"
                + "return '<p>'+(b?'• ':'')+hl(t,q)+'</p>';}"
                + "function blockHtml(block){var body='';"
                + "if(block.title)body+='<p>'+esc(block.title)+'</p>';"
                + "block.lines.forEach(function(l){body+=lineHtml(l,'');});return body;}"
                + "function subBlock(sub){var body='';sub.blocks.forEach(function(b){body+=blockHtml(b);});"
                + "if(!sub.title)return body;"
                + "return '<div class=\"sub\"><div class=\"sub-h\" onclick=\"toggleSub(this)\">"
                + "<span class=\"arrow\"></span><span>'+esc(sub.title)+'</span></div>"
                + "<div class=\"sub-b\">'+body+'</div></div>';}"
                + "function card(sec){var subs='';sec.subs.forEach(function(s){subs+=subBlock(s);});"
                + "return '<div class=\"card\"><div class=\"sec-h\" onclick=\"toggleSec(this)\">"
                + "<span class=\"arrow\"></span><span>'+esc(sec.title)+'</span></div>"
                + "<div class=\"sec-b\">'+subs+'</div></div>';}"
                + "function filterBlock(block,q,force){var tm=force||has(block.title,q),body='';"
                + "if(tm){if(block.title)body+='<p>'+hl(block.title,q)+'</p>';"
                + "block.lines.forEach(function(l){body+=lineHtml(l,q);});return body;}"
                + "block.lines.forEach(function(l){if(has(l,q))body+=lineHtml(l,q);});"
                + "if(body==='')return '';"
                + "return (block.title?'<p>'+hl(block.title,q)+'</p>':'')+body;}"
                + "function filterSub(sub,q,force){var tm=force||has(sub.title,q),body='';"
                + "sub.blocks.forEach(function(b){body+=filterBlock(b,q,tm);});"
                + "if(!tm&&body==='')return '';"
                + "if(!sub.title)return body;"
                + "return '<div class=\"sub open\"><div class=\"sub-h\"><span>'+hl(sub.title,q)+'</span></div>"
                + "<div class=\"sub-b\">'+body+'</div></div>';}"
                + "function filterCard(sec,q){var tm=has(sec.title,q),subs='';"
                + "sec.subs.forEach(function(s){subs+=filterSub(s,q,tm);});"
                + "if(!tm&&subs==='')return '';"
                + "return '<div class=\"card open filter\"><div class=\"sec-h\"><span>'+hl(sec.title,q)+'</span></div>"
                + "<div class=\"sec-b\">'+subs+'</div></div>';}"
                + "function render(query){var q=(query||'').trim(),ql=q.toLowerCase(),html='';"
                + "if(!ql){DATA.forEach(function(sec){html+=card(sec);});}"
                + "else{DATA.forEach(function(sec){html+=filterCard(sec,ql);});"
                + "if(!html)html='<div class=\"empty\">未找到“'+esc(q)+'”相关内容</div>';}"
                + "document.getElementById('content').innerHTML=html;}"
                + "function toggleSec(el){el.parentNode.classList.toggle('open');}"
                + "function toggleSub(el){el.parentNode.classList.toggle('open');}"
                + "function each(list,fn){for(var i=0;i<list.length;i++)fn(list[i]);}"
                + "function expandAll(){"
                + "each(document.querySelectorAll('#content .card'),function(c){c.classList.add('open');});"
                + "each(document.querySelectorAll('#content .sub'),function(s){s.classList.add('open');});}"
                + "function collapseAll(){"
                + "each(document.querySelectorAll('#content .card'),function(c){c.classList.remove('open');});"
                + "each(document.querySelectorAll('#content .sub'),function(s){s.classList.remove('open');});}"
                + "function expandLevel(n){"
                + "if(n>=1){each(document.querySelectorAll('#content .card'),function(c){c.classList.add('open');});}"
                + "if(n>=2){each(document.querySelectorAll('#content .sub'),function(s){s.classList.add('open');});}}"
                + "function collapseLevel(n){"
                + "if(n>=2){each(document.querySelectorAll('#content .sub'),function(s){s.classList.remove('open');});}}"
                + "render('');</script></body></html>";
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private GradientDrawable roundBg(int fill, int radiusDp, int stroke, int strokeDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) {
            bg.setStroke(dp(strokeDp), stroke);
        }
        return bg;
    }
}
