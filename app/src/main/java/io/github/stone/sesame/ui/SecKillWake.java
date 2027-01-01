package io.github.stone.sesame.ui;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONObject;

import java.io.File;
import java.util.Calendar;

import io.github.stone.sesame.util.FileUtil;
import io.github.stone.sesame.util.Log;

/**
 * 整点秒杀的「闹钟版」兜底（P19 · D56 配套，照 F 3.9.7 SecKillWake 移植成 Java 版）。
 *
 * <p>模块 App 用系统「定时唤醒」在整点前 60 秒叫醒自己，问一句支付宝在不在；不在就把它拉起来，
 * 让宿主进程内的秒杀任务有机会排上并准点开抢。整个过程无声：不响铃、不震动、不发通知、
 * 也不在状态栏出现闹钟图标（不用 setAlarmClock）。
 *
 * <p>提前量 60 秒：宿主冷启动 + 配置加载 + 跑一轮排上秒杀任务要十几到几十秒，
 * 留足余量（F 原版取 30 秒；ST 的宿主启动更重，取 60 秒）。
 *
 * <p>排哪些时间点：会员积分整点秒杀（配置里的「秒杀时间点」，开着才排）+ 森林活力值 12:00
 * （开着「活力值丨12点秒杀」才排）。
 */
public final class SecKillWake {

    public static final String ACTION = "io.github.stone.sesame.seckill.wake";
    public static final String TAG = "Sesame-SecKillWake";

    /** 提前量：整点前 60 秒（宿主冷启动 + 加载 + 排任务）。 */
    private static final long LEAD_MS = 60_000L;
    private static final int REQUEST_CODE = 1001;
    private static final String PREFS = "sesame_seckill_wake";
    private static final String KEY_TIMES = "times";

    private SecKillWake() {
    }

    /**
     * 按当前配置重排唤醒闹钟：会员秒杀开着取「秒杀时间点」；森林活力秒杀开着加 12:00。
     * 打开首页、开机广播时调用。
     */
    public static void rescheduleFromConfig(Context context) {
        if (context == null) {
            return;
        }
        try {
            schedule(context, readTimesFromConfig());
        } catch (Throwable t) {
            android.util.Log.w(TAG, "读取秒杀配置失败", t);
        }
    }

    /** 读取配置里的秒杀时间点（"HH:mm" 逗号分隔）；一项都没开返回空串。 */
    static String readTimesFromConfig() {
        StringBuilder sb = new StringBuilder();
        try {
            File dir = FileUtil.CONFIG_DIRECTORY_FILE;
            if (dir == null) {
                return "";
            }
            String uid = "";
            File uidFile = new File(dir, "current_uid.txt");
            if (uidFile.exists()) {
                String s = FileUtil.readFromFile(uidFile);
                if (s != null) {
                    uid = s.trim();
                }
            }
            if (uid.isEmpty()) {
                return "";
            }
            File cfgFile = FileUtil.getConfigV2File(uid);
            if (cfgFile == null || !cfgFile.exists()) {
                return "";
            }
            String text = FileUtil.readFromFile(cfgFile);
            if (text == null || text.trim().isEmpty()) {
                return "";
            }
            JSONObject root = new JSONObject(text);
            JSONObject mf = root.optJSONObject("modelFieldsMap");
            if (mf == null) {
                return "";
            }
            if (fieldOn(mf, "AntMember", "memberPointExchangeSecKill")) {
                String times = fieldString(mf, "AntMember", "memberPointExchangeSecKillTimes");
                if (times != null && !times.trim().isEmpty()) {
                    sb.append(times.trim());
                }
            }
            if (fieldOn(mf, "AntForestV2", "vitalitySecKill")) {
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append("12:00");
            }
        } catch (Throwable t) {
            android.util.Log.w(TAG, "解析秒杀时间点失败", t);
        }
        return sb.toString();
    }

    private static boolean fieldOn(JSONObject mf, String model, String field) {
        try {
            JSONObject m = mf.optJSONObject(model);
            if (m == null) {
                return false;
            }
            JSONObject f = m.optJSONObject(field);
            if (f == null) {
                return false;
            }
            Object v = f.opt("value");
            return Boolean.TRUE.equals(v) || "true".equalsIgnoreCase(String.valueOf(v));
        } catch (Throwable t) {
            return false;
        }
    }

    private static String fieldString(JSONObject mf, String model, String field) {
        try {
            JSONObject m = mf.optJSONObject(model);
            if (m == null) {
                return "";
            }
            JSONObject f = m.optJSONObject(field);
            if (f == null) {
                return "";
            }
            Object v = f.opt("value");
            return v == null ? "" : String.valueOf(v);
        } catch (Throwable t) {
            return "";
        }
    }

    /** 按时间点排下一个唤醒；times 为空/无效则只取消旧闹钟。 */
    public static void schedule(Context context, String times) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        try {
            AlarmManager manager = (AlarmManager) app.getSystemService(Context.ALARM_SERVICE);
            if (manager == null) {
                return;
            }
            PendingIntent pending = pendingIntent(app);
            manager.cancel(pending);
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_TIMES, times == null ? "" : times).apply();
            long target = nextTarget(times);
            if (target <= 0) {
                return;
            }
            long at = target - LEAD_MS;
            if (at <= System.currentTimeMillis()) {
                Log.i("秒杀唤醒排期：时间点=" + times + " 目标=" + fmtTime(target) + " 计划=" + fmtTime(at) + " #跳过(已过点)");
                return;
            }
            boolean exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms();
            String mode;
            if (exact) {
                try {
                    // 国产系统（如中兴/努比亚）会把普通精确闹钟对齐挪走（实测 11:59 被排到 11:52:42）；
                    // 用“闹钟式”排期最优先，系统不挪时间（状态栏会出现闹钟小图标，不会响铃/震动）
                    PendingIntent show = null;
                    android.content.Intent launch = app.getPackageManager()
                            .getLaunchIntentForPackage(app.getPackageName());
                    if (launch != null) {
                        int f = PendingIntent.FLAG_UPDATE_CURRENT;
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            f |= PendingIntent.FLAG_IMMUTABLE;
                        }
                        show = PendingIntent.getActivity(app, 1002, launch, f);
                    }
                    manager.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), pending);
                    mode = "闹钟式";
                } catch (Throwable t) {
                    try {
                        manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
                        mode = "精确";
                    } catch (Throwable ignored) {
                        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
                        mode = "无精确权限";
                    }
                }
            } else {
                // 没有精确闹钟权限：退到系统允许的空闲唤醒（可能晚几分钟，属兜底）
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
                mode = "无精确权限";
            }
            Log.i("秒杀唤醒排期：时间点=" + times + " 目标=" + fmtTime(target) + " 计划=" + fmtTime(at) + " #" + mode);
            android.util.Log.i(TAG, "秒杀唤醒已排期：" + times + "（提前 " + (LEAD_MS / 1000) + " 秒）");
        } catch (Throwable t) {
            Log.i("秒杀唤醒排期失败: " + t);
            android.util.Log.w(TAG, "秒杀唤醒排期失败", t);
        }
    }

    private static String fmtTime(long ms) {
        return new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.US)
                .format(new java.util.Date(ms));
    }

    /** 是否需要用户去开「闹钟和提醒（精确闹钟）」权限。 */
    public static boolean needsExactAlarmPermission(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return false;
        }
        try {
            AlarmManager manager = (AlarmManager) context.getApplicationContext()
                    .getSystemService(Context.ALARM_SERVICE);
            return manager != null && !manager.canScheduleExactAlarms();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 跳系统「闹钟和提醒」授权页（失败则退到本应用详情页）。 */
    public static void requestExactAlarmPermission(Context context) {
        if (context == null) {
            return;
        }
        try {
            android.content.Intent intent = new android.content.Intent(
                    android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    android.net.Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return;
        } catch (Throwable ignored) {
        }
        try {
            android.content.Intent intent = new android.content.Intent(
                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable ignored) {
        }
    }

    /** 唤醒一次后按保存的时间点排下一次（次日同一时刻）。 */
    public static void rescheduleSaved(Context context) {
        if (context == null) {
            return;
        }
        try {
            String times = context.getApplicationContext()
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TIMES, "");
            schedule(context, times);
        } catch (Throwable t) {
            android.util.Log.w(TAG, "秒杀唤醒重排失败", t);
        }
    }

    /** 下一个整点时间点（毫秒）；解析不了返回 -1。 */
    static long nextTarget(String times) {
        if (times == null || times.trim().isEmpty()) {
            return -1L;
        }
        long best = -1L;
        for (String part : times.split("[,，;；]")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            String[] bits = t.split(":");
            if (bits.length < 2) {
                continue;
            }
            int h;
            int m;
            int s = 0;
            try {
                h = Integer.parseInt(bits[0].trim());
                m = Integer.parseInt(bits[1].trim());
                if (bits.length >= 3) {
                    s = Integer.parseInt(bits[2].trim());
                }
            } catch (Throwable ignored) {
                continue;
            }
            if (h < 0 || h > 23 || m < 0 || m > 59 || s < 0 || s > 59) {
                continue;
            }
            Calendar c = Calendar.getInstance();
            c.set(Calendar.HOUR_OF_DAY, h);
            c.set(Calendar.MINUTE, m);
            c.set(Calendar.SECOND, s);
            c.set(Calendar.MILLISECOND, 0);
            long target = c.getTimeInMillis();
            if (target <= System.currentTimeMillis()) {
                c.add(Calendar.DAY_OF_YEAR, 1);
                target = c.getTimeInMillis();
            }
            if (best < 0 || target < best) {
                best = target;
            }
        }
        return best;
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, SecKillWakeReceiver.class);
        intent.setAction(ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags);
    }
}
