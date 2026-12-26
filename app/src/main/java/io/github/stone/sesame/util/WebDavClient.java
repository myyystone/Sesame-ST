package io.github.stone.sesame.util;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.stone.sesame.data.SettingsStore;

/**
 * v21170 P4-3：WebDAV 云端备份客户端（坚果云等）。
 * 网络层用项目已有 OkHttp 依赖：HttpURLConnection 不支持 PROPFIND/MOVE/MKCOL 方法。
 *
 * 凭据独立存 Download/Sesame-ST/webdav_auth.json（server/account/password）。
 * v21172 起从 config 挪到公共 Download：卸载支付宝不会清该目录，重装/整包恢复都不再丢凭据；
 * 旧 config 位置文件首次读取时自动迁移。不进 settings.json，也不进任何备份包。
 * 非敏感项（目录/设备名/份数/开关/时间点）在 SettingsStore。
 *
 * 上传安全：先 PUT 为 .uploading，成功后 MOVE 成 .zip（只增不覆盖，Overwrite: F）；
 * 半截残件下次上传前清理；保留份数只删本设备前缀的包。
 * 每日自动上传：主任务过设定时间后首轮触发，当天成功去重，失败 30 分钟退避。
 */
public final class WebDavClient {

    private static final String TAG = "WebDavClient";
    public static final String AUTH_FILE = "webdav_auth.json";
    public static final String STATE_FILE = "webdav_state.json";
    private static final String DEFAULT_SERVER = "https://dav.jianguoyun.com/dav/";
    private static final int TIMEOUT = 25000;

    private WebDavClient() {
    }

    // ---------------- 凭据 ----------------

    private static File authFile() {
        return migrate(AUTH_FILE);
    }

    /** v21172：凭据/状态存公共 Download（卸载支付宝不清空）；旧 config 位置自动搬迁一次 */
    private static File storageDir() {
        File dir = new File(android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOWNLOADS), FileUtil.CONFIG_DIRECTORY_NAME);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    private static File migrate(String name) {
        File target = new File(storageDir(), name);
        if (!target.exists()) {
            File old = new File(FileUtil.CONFIG_DIRECTORY_FILE, name);
            if (old.exists()) {
                try {
                    byte[] b = FileUtil.readAllBytes(new FileInputStream(old));
                    try (FileOutputStream fos = new FileOutputStream(target)) {
                        fos.write(b);
                    }
                    old.delete();
                } catch (Throwable t) {
                    Log.printStackTrace(TAG, t);
                }
            }
        }
        return target;
    }

    private static JSONObject readJson(File f) {
        try {
            if (f.exists()) {
                String s = new String(FileUtil.readAllBytes(new FileInputStream(f)), java.nio.charset.StandardCharsets.UTF_8);
                return new JSONObject(s);
            }
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
        return new JSONObject();
    }

    private static void writeJson(File f, JSONObject o) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(o.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    public static String getServer() {
        return readJson(authFile()).optString("server", DEFAULT_SERVER);
    }

    public static String getAccount() {
        return readJson(authFile()).optString("account", "");
    }

    public static boolean isConfigured() {
        JSONObject o = readJson(authFile());
        return !o.optString("account").isEmpty() && !o.optString("password").isEmpty();
    }

    public static void saveAuth(String server, String account, String password) throws Exception {
        JSONObject o = readJson(authFile());
        if (server != null) {
            o.put("server", server.trim().isEmpty() ? DEFAULT_SERVER : server.trim());
        }
        if (account != null) {
            o.put("account", account.trim());
        }
        if (password != null) {
            // 复制粘贴常带首尾空格/换行，坚果云会判 401
            o.put("password", password.trim());
        }
        writeJson(authFile(), o);
    }

    public static String getPassword() {
        return readJson(authFile()).optString("password", "");
    }

    // ---------------- 基础请求 ----------------

    private static final class Resp {
        int code;
        byte[] body;
    }

    private static String authHeader() {
        String raw = getAccount() + ":" + getPassword();
        return "Basic " + android.util.Base64.encodeToString(
                raw.getBytes(java.nio.charset.StandardCharsets.UTF_8), android.util.Base64.NO_WRAP);
    }

    private static String encodeName(String name) {
        try {
            return URLEncoder.encode(name, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return name;
        }
    }

    private static okhttp3.OkHttpClient client() {
        return new okhttp3.OkHttpClient.Builder()
                .connectTimeout(TIMEOUT, java.util.concurrent.TimeUnit.MILLISECONDS)
                .readTimeout(TIMEOUT, java.util.concurrent.TimeUnit.MILLISECONDS)
                .writeTimeout(TIMEOUT, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build();
    }

    /** dirUrl 形如 https://dav.jianguoyun.com/dav/SesameST/ ，fileName 可空 */
    private static Resp request(String method, String dirUrl, String fileName, byte[] body,
                                String contentType, String destination) throws Exception {
        String urlStr = dirUrl + (fileName == null ? "" : encodeName(fileName));
        okhttp3.Request.Builder b = new okhttp3.Request.Builder()
                .url(urlStr)
                .header("Authorization", authHeader());
        if (destination != null) {
            b.header("Destination", destination);
            b.header("Overwrite", "F"); // 只增不覆盖
        }
        if ("PROPFIND".equals(method)) {
            b.header("Depth", "1");
            b.method(method, okhttp3.RequestBody.create(new byte[0],
                    okhttp3.MediaType.parse("application/xml; charset=utf-8")));
        } else if (body != null) {
            b.method(method, okhttp3.RequestBody.create(body,
                    okhttp3.MediaType.parse(contentType == null ? "application/octet-stream" : contentType)));
        } else {
            b.method(method, null);
        }
        try (okhttp3.Response resp = client().newCall(b.build()).execute()) {
            Resp r = new Resp();
            r.code = resp.code();
            okhttp3.ResponseBody rb = resp.body();
            if (rb != null) {
                r.body = rb.bytes();
            }
            return r;
        }
    }

    private static String dirUrl(String remoteDir) {
        String base = getServer();
        if (!base.endsWith("/")) {
            base += "/";
        }
        String dir = remoteDir == null ? "" : remoteDir.trim();
        dir = dir.replaceAll("^/+|/+$", "");
        if (dir.isEmpty()) {
            return base;
        }
        StringBuilder sb = new StringBuilder(base);
        for (String part : dir.split("/")) {
            if (!part.isEmpty()) {
                sb.append(encodeName(part)).append('/');
            }
        }
        return sb.toString();
    }

    private static Exception fail(int code, String doing) {
        String msg;
        if (code == 401) {
            msg = "账号或应用密码不对，请到坚果云「安全选项→第三方应用管理」核对";
        } else if (code == 403 || code == 507) {
            msg = "被服务器拒绝（" + code + "）：坚果云本月流量/额度可能用尽";
        } else if (code == 404) {
            msg = "云端目录不存在（404）";
        } else {
            msg = doing + "失败，服务器返回 " + code;
        }
        return new Exception(msg);
    }

    // ---------------- 目录与列表 ----------------

    /** 逐级创建目录（已存在视为成功） */
    private static void ensureDirs(String remoteDir) throws Exception {
        String dir = remoteDir == null ? "" : remoteDir.trim().replaceAll("^/+|/+$", "");
        if (dir.isEmpty()) {
            return;
        }
        StringBuilder cur = new StringBuilder();
        for (String part : dir.split("/")) {
            if (part.isEmpty()) {
                continue;
            }
            cur.append(part).append('/');
            Resp r = request("MKCOL", dirUrl(cur.toString()), null, null, null, null);
            // 201 创建成功；405 已存在；其它按错误处理
            if (r.code != 201 && r.code != 405 && r.code != 200 && r.code != 204) {
                throw fail(r.code, "创建云端目录");
            }
        }
    }

    /** 测试连接：验凭据 + 建目录，返回成功描述 */
    public static String testConnection(String remoteDir) throws Exception {
        Resp r = request("PROPFIND", dirUrl(""), null, null, null, null);
        if (r.code != 207 && r.code != 200) {
            throw fail(r.code, "连接服务器");
        }
        ensureDirs(remoteDir);
        return "服务器连接正常，目录 " + remoteDir + " 已就绪";
    }

    /** 列出目录内文件名（.zip 与 .uploading 等全部，未排序） */
    public static List<String> listNames(String remoteDir) throws Exception {
        Resp r = request("PROPFIND", dirUrl(remoteDir), null, null, null, null);
        if (r.code != 207 && r.code != 200) {
            throw fail(r.code, "列出云端备份");
        }
        String xml = r.body == null ? "" : new String(r.body, java.nio.charset.StandardCharsets.UTF_8);
        List<String> names = new ArrayList<>();
        Matcher m = Pattern.compile("(?i)<[^>]*href[^>]*>([^<]+)</[^>]*href>").matcher(xml);
        while (m.find()) {
            String href = m.group(1);
            try {
                href = URLDecoder.decode(href, "UTF-8");
            } catch (Throwable ignored) {
            }
            href = href.replaceAll("/+$", "");
            int idx = href.lastIndexOf('/');
            String name = idx >= 0 ? href.substring(idx + 1) : href;
            if (!name.isEmpty() && !name.equals(remoteDir)) {
                names.add(name);
            }
        }
        return names;
    }

    // ---------------- 上传 / 下载 / 删旧 ----------------

    private static String backupPrefix(String device) {
        return "SesameST_" + device + "_";
    }

    /**
     * 上传整包：先 .uploading 再改名 .zip → 清理残件 → 按保留份数删本设备旧包。
     *
     * @return 成功描述（含删旧数量）
     */
    public static String upload(String remoteDir, String device, File zip, int keepCount) throws Exception {
        if (zip == null || !zip.exists()) {
            throw new Exception("整包生成失败，未上传");
        }
        ensureDirs(remoteDir);
        String prefix = backupPrefix(device);

        // 清理本设备半截残件
        for (String n : listNames(remoteDir)) {
            if (n.startsWith(prefix) && n.endsWith(".uploading")) {
                request("DELETE", dirUrl(remoteDir), n, null, null, null);
            }
        }

        String baseName = zip.getName();
        String tmpName = baseName + ".uploading";
        byte[] bytes = FileUtil.readAllBytes(new FileInputStream(zip));
        Resp put = request("PUT", dirUrl(remoteDir), tmpName, bytes, "application/zip", null);
        if (put.code != 201 && put.code != 200 && put.code != 204) {
            throw fail(put.code, "上传");
        }
        // 改名 .zip（Overwrite: F；撞名加序号）
        String finalName = baseName;
        for (int i = 0; i < 5; i++) {
            String dest = dirUrl(remoteDir) + encodeName(finalName);
            Resp mv = request("MOVE", dirUrl(remoteDir), tmpName, null, null, dest);
            if (mv.code == 201 || mv.code == 200 || mv.code == 204) {
                break;
            }
            if (mv.code == 412) { // 目标已存在，换名
                finalName = baseName.replace(".zip", "_" + (i + 2) + ".zip");
                continue;
            }
            throw fail(mv.code, "上传改名");
        }

        // 保留份数：只删本设备前缀旧包（文件名含时间戳，字典序即时间序）
        List<String> mine = new ArrayList<>();
        for (String n : listNames(remoteDir)) {
            if (n.startsWith(prefix) && n.endsWith(".zip")) {
                mine.add(n);
            }
        }
        Collections.sort(mine);
        int deleted = 0;
        while (mine.size() > Math.max(1, keepCount)) {
            String oldest = mine.remove(0);
            Resp del = request("DELETE", dirUrl(remoteDir), oldest, null, null, null);
            if (del.code == 200 || del.code == 204 || del.code == 404) {
                deleted++;
            }
        }
        Log.record(TAG + ", 云端上传完成: " + finalName + "，删旧 " + deleted + " 份");
        return "已上传：" + finalName + (deleted > 0 ? "\n超出保留份数，已删本设备最旧 " + deleted + " 份（其他设备不动）" : "");
    }

    /** 下载云端包到本地 full_backup 目录；重名自动加时间戳后缀 */
    public static File download(String remoteDir, String name) throws Exception {
        Resp r = request("GET", dirUrl(remoteDir), name, null, null, null);
        if (r.code != 200 || r.body == null) {
            throw fail(r.code, "下载");
        }
        File out = new File(FullBackupUtil.getFullBackupDir(), name);
        if (out.exists()) {
            out = new File(FullBackupUtil.getFullBackupDir(),
                    name.replace(".zip", "_下载" + new SimpleDateFormat("HHmmss", Locale.US).format(new Date()) + ".zip"));
        }
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(r.body);
        }
        return out;
    }

    // ---------------- 每日自动上传 ----------------

    private static File stateFile() {
        return migrate(STATE_FILE);
    }

    /** 主任务挂点：开关/凭据/时间点/去重/退避全部满足才在后台线程上传；自身不抛异常、不阻塞主任务 */
    public static void autoUploadIfNeeded() {
        try {
            if (!SettingsStore.getWebdavAutoEnabled().getValue() || !isConfigured()) {
                return;
            }
            String time = SettingsStore.getWebdavAutoTime().getValue();
            int hhmm;
            try {
                hhmm = Integer.parseInt(time.replace(":", "").trim());
            } catch (Throwable t) {
                hhmm = 2330;
            }
            int now = Integer.parseInt(new SimpleDateFormat("HHmm", Locale.US).format(new Date()));
            if (now < hhmm) {
                return;
            }
            String today = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
            JSONObject st = readJson(stateFile());
            if (today.equals(st.optString("lastSuccessDate"))) {
                return;
            }
            if (System.currentTimeMillis() - st.optLong("lastTryTime") < 30 * 60 * 1000L) {
                return;
            }
            st.put("lastTryTime", System.currentTimeMillis());
            writeJson(stateFile(), st);
            new Thread(() -> {
                try {
                    File zip = FullBackupUtil.createFullBackup("");
                    String msg = upload(SettingsStore.getWebdavDir().getValue(),
                            SettingsStore.getWebdavDevice().getValue(), zip,
                            SettingsStore.getWebdavKeepCount().getValue());
                    JSONObject st2 = readJson(stateFile());
                    st2.put("lastSuccessDate", today);
                    writeJson(stateFile(), st2);
                    Log.record(TAG + ", 每日自动上传成功：" + msg);
                } catch (Throwable t) {
                    Log.printStackTrace(TAG + ", 每日自动上传失败（不影响任务）", t);
                }
            }, "webdav-auto").start();
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }
}
