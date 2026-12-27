package io.github.stone.sesame.util;

import android.content.Context;

import com.fasterxml.jackson.databind.JsonMappingException;

import java.io.File;
import java.util.Calendar;

import io.github.stone.sesame.R;
import lombok.Data;

@Data
public class Statistics {
    
    private static final String TAG = Statistics.class.getSimpleName();
    
    public static final Statistics INSTANCE = new Statistics();

    /** 当前统计归属账号；空串表示全局兜底文件。 */
    private static String currentUid = "";

    private TimeStatistics year = new TimeStatistics();
    private TimeStatistics month = new TimeStatistics();
    private TimeStatistics day = new TimeStatistics();
    
    /** 确保统计归属与当前登录账号一致（切号后自动切换统计文件）。 */
    private static void ensureCurrentUid() {
        try {
            String uid = io.github.stone.sesame.util.idMap.UserIdMap.getCurrentUid();
            if (uid != null && !uid.trim().isEmpty() && !uid.trim().equals(currentUid)) {
                load(uid.trim());
            }
        } catch (Throwable ignored) {
        }
    }

    /** P11-B · 多线路收能量会并发调用，读-改-写必须加锁，否则统计会丢计数 */
    public static synchronized void addData(DataType dt, int i) {
        ensureCurrentUid();
        Statistics stat = INSTANCE;
        switch (dt) {
            case COLLECTED:
                // 收 已改为支付宝 todayEnergySummary 口径，由 updateEnergy() 按差额统一维护（旧法不再累加）
                break;
            case HELPED:
                stat.day.helped += i;
                stat.month.helped += i;
                stat.year.helped += i;
                break;
            case WATERED:
                stat.day.watered += i;
                stat.month.watered += i;
                stat.year.watered += i;
                break;
            case WATEREDCOUNT:
                stat.day.wateredcount += i;
                stat.month.wateredcount += i;
                stat.year.wateredcount += i;
                break;
            case WATERINGCOUNT:
                stat.day.wateringcount += i;
                stat.month.wateringcount += i;
                stat.year.wateringcount += i;
                break;
        }
    }
    
    /**
     * 首页统计「收 / 被」唯一写入入口（支付宝 todayEnergySummary 口径，任务进程调用）。
     * day.collected / day.robbed = 当天接口最新快照；month / year = 累计（增量 = 新快照 − 当天旧快照）。
     * 切换当天旧法已记入 day.collected 的部分会被差额自动替换成新值，历史直接衔接；跨天由 updateDay 清零 day。
     */
    public static synchronized void updateEnergy(int obtained, int robbed) {
        try {
            ensureCurrentUid();
            if (currentUid == null || currentUid.trim().isEmpty()) {
                return;
            }
            updateDay(Calendar.getInstance());
            int newO = Math.max(0, obtained);
            int newR = Math.max(0, robbed);
            int dO = newO - INSTANCE.day.collected;
            int dR = newR - INSTANCE.day.robbed;
            INSTANCE.month.collected = Math.max(0, INSTANCE.month.collected + dO);
            INSTANCE.month.robbed = Math.max(0, INSTANCE.month.robbed + dR);
            INSTANCE.year.collected = Math.max(0, INSTANCE.year.collected + dO);
            INSTANCE.year.robbed = Math.max(0, INSTANCE.year.robbed + dR);
            INSTANCE.day.collected = newO;
            INSTANCE.day.robbed = newR;
            // 立即静默落盘（页面只读文件）；不走 save() 避免每次写系统日志
            FileUtil.write2File(JsonUtil.toFormatJsonString(INSTANCE), FileUtil.getStatisticsFile(currentUid));
        } catch (Throwable t) {
            Log.printStackTrace(TAG, t);
        }
    }

    public static int getData(TimeType tt, DataType dt) {
        Statistics stat = INSTANCE;
        int data = 0;
        TimeStatistics ts = null;
        switch (tt) {
            case YEAR:
                ts = stat.year;
                break;
            case MONTH:
                ts = stat.month;
                break;
            case DAY:
                ts = stat.day;
                break;
        }
        if (ts != null) {
            switch (dt) {
                case TIME:
                    data = ts.time;
                    break;
                case COLLECTED:
                    data = ts.collected;
                    break;
                case HELPED:
                    data = ts.helped;
                    break;
                case WATERED:
                    data = ts.watered;
                    break;
                case WATEREDCOUNT:
                    data = ts.wateredcount;
                    break;
                case WATERINGCOUNT:
                    data = ts.wateringcount;
                    break;
            }
        }
        return data;
    }
    

    /** 供设置/首页桥接使用：按字符串取统计数据。 */
    public static int getDataBy(String timeType, String dataType) {
        try {
            return getData(TimeType.valueOf(timeType), DataType.valueOf(dataType));
        } catch (Throwable t) {
            return 0;
        }
    }
    public static String getText() {
        
        StringBuilder table = new StringBuilder();
        // 添加表头
        table.append("今年  收: ").append(getData(TimeType.YEAR, DataType.COLLECTED)).append(" 帮: ").append(getData(TimeType.YEAR, DataType.HELPED)).append(" 浇: ").append(getData(TimeType.YEAR, DataType.WATERED));
        table.append("\n今月  收: ").append(getData(TimeType.MONTH, DataType.COLLECTED)).append(" 帮: ").append(getData(TimeType.MONTH, DataType.HELPED)).append(" 浇: ").append(getData(TimeType.MONTH, DataType.WATERED));
        table.append("\n今日  收: ").append(getData(TimeType.DAY, DataType.COLLECTED)).append(" 帮: ").append(getData(TimeType.DAY, DataType.HELPED)).append(" 浇: ").append(getData(TimeType.DAY, DataType.WATERED));
        table.append("\n被水次数  日: ").append(getData(TimeType.DAY, DataType.WATEREDCOUNT)).append(" 月: ").append(getData(TimeType.MONTH, DataType.WATEREDCOUNT)).append(" 年: ").append(getData(TimeType.YEAR, DataType.WATEREDCOUNT));
        table.append("\n浇水次数  日: ").append(getData(TimeType.DAY, DataType.WATERINGCOUNT)).append(" 月: ").append(getData(TimeType.MONTH, DataType.WATERINGCOUNT)).append(" 年: ").append(getData(TimeType.YEAR, DataType.WATERINGCOUNT));
        return table.toString();
    }
    
    public static String getText(Context context) {
        return getText(context.getString(R.string.year), context.getString(R.string.month), context.getString(R.string.day), context.getString(R.string.collected), context.getString(R.string.helped), context.getString(R.string.watered), context.getString(R.string.wateredcount),
                context.getString(R.string.wateringcount));
    }
    
    public static String getText(String year, String month, String day, String collected, String helped, String watered, String wateredcount, String wateringcount) {
        return year + "  " + collected + ": " + getData(TimeType.YEAR, DataType.COLLECTED) + " " + helped + ": " + getData(TimeType.YEAR, DataType.HELPED) + " " + watered + ": " + getData(TimeType.YEAR, DataType.WATERED) +
               "\n" + month + "  " + collected + ": " + getData(TimeType.MONTH, DataType.COLLECTED) + " " + helped + ": " + getData(TimeType.MONTH, DataType.HELPED) + " " + watered + ": " + getData(TimeType.MONTH, DataType.WATERED) +
               "\n" + day + "  " + collected + ": " + getData(TimeType.DAY, DataType.COLLECTED) + " " + helped + ": " + getData(TimeType.DAY, DataType.HELPED) + " " + watered + ": " + getData(TimeType.DAY, DataType.WATERED) +
               "\n" + wateredcount + "  " + "日" + ": " + getData(TimeType.DAY, DataType.WATEREDCOUNT) + "; " + "月" + ": " + getData(TimeType.MONTH, DataType.WATEREDCOUNT) + ";  " + "年" + ": " + getData(TimeType.YEAR, DataType.WATEREDCOUNT) +
               "\n" + wateringcount + "  " + "日" + ": " + getData(TimeType.DAY, DataType.WATERINGCOUNT) + ";  " + "月" + ": " + getData(TimeType.MONTH, DataType.WATERINGCOUNT) + ";  " + "年" + ": " + getData(TimeType.YEAR, DataType.WATERINGCOUNT);
    }
    
    public static synchronized Statistics load() {
        return load("");
    }

    /** 切换到指定账号统计：先保存旧账号，再读新账号（不迁移历史，缺文件即初始化空）。 */
    public static synchronized Statistics load(String userId) {
        String uid = userId == null ? "" : userId.trim();
        if (!uid.equals(currentUid)) {
            save();
            currentUid = uid;
        }
        boolean readFailed = false;
        try {
            File statisticsFile = FileUtil.getStatisticsFile(currentUid);
            if (statisticsFile.exists()) {
                String json = FileUtil.readFromFile(statisticsFile);
                JsonUtil.copyMapper().readerForUpdating(INSTANCE).readValue(json);
                String formatted = JsonUtil.toFormatJsonString(INSTANCE);
                if (formatted != null && !formatted.equals(json)) {
                    Log.i(TAG, "重新格式化 statistics.json");
                    Log.system(TAG, "重新格式化 statistics.json");
                    FileUtil.write2File(formatted, statisticsFile);
                }
            }
            else {
                JsonUtil.copyMapper().updateValue(INSTANCE, new Statistics());
                Log.i(TAG, "初始化 statistics.json");
                Log.system(TAG, "初始化 statistics.json");
                FileUtil.write2File(JsonUtil.toFormatJsonString(INSTANCE), statisticsFile);
            }
        }
        catch (Throwable t) {
            readFailed = true;
            Log.printStackTrace(TAG, t);
            // 不覆盖磁盘：保留损坏文件，内存回退默认值，防止偶发读取失败导致统计数据永久丢失
            Log.error(TAG, "统计文件格式有误，内存已重置（未覆盖磁盘）");
            Log.system(TAG, "统计文件格式有误，内存已重置（未覆盖磁盘）");
            try {
                JsonUtil.copyMapper().updateValue(INSTANCE, new Statistics());
            }
            catch (JsonMappingException e) {
                Log.printStackTrace(TAG, e);
            }
        }
        // 读完立即按今天日期清零跨天残留，避免“先加数后保存”时被跨天清零把当天数据冲掉
        if (!readFailed) {
            try {
                if (updateDay(Calendar.getInstance())) {
                    FileUtil.write2File(JsonUtil.toFormatJsonString(INSTANCE), FileUtil.getStatisticsFile(currentUid));
                }
            } catch (Throwable t) {
                Log.printStackTrace(TAG, t);
            }
        }
        return INSTANCE;
    }
    
    public static synchronized void unload() {
        try {
            JsonUtil.copyMapper().updateValue(INSTANCE, new Statistics());
        }
        catch (JsonMappingException e) {
            Log.printStackTrace(TAG, e);
        }
    }
    
    public static synchronized void save() {
        save(Calendar.getInstance());
    }
    
    public static synchronized void save(Calendar nowCalendar) {
        if (updateDay(nowCalendar)) {
            Log.system(TAG, "重置 statistics.json");
        }
        else {
            Log.system(TAG, "保存 statistics.json");
        }
        FileUtil.write2File(JsonUtil.toFormatJsonString(INSTANCE), FileUtil.getStatisticsFile(currentUid));
    }
    
    public static Boolean updateDay(Calendar nowCalendar) {
        int ye = nowCalendar.get(Calendar.YEAR);
        int mo = nowCalendar.get(Calendar.MONTH) + 1;
        int da = nowCalendar.get(Calendar.DAY_OF_MONTH);
        if (ye != INSTANCE.year.time) {
            INSTANCE.year.reset(ye);
            INSTANCE.month.reset(mo);
            INSTANCE.day.reset(da);
        }
        else if (mo != INSTANCE.month.time) {
            INSTANCE.month.reset(mo);
            INSTANCE.day.reset(da);
        }
        else if (da != INSTANCE.day.time) {
            INSTANCE.day.reset(da);
        }
        else {
            return false;
        }
        return true;
    }
    
    public enum TimeType {
        YEAR, MONTH, DAY
    }
    
    public enum DataType {
        TIME, COLLECTED, HELPED, WATERED, WATEREDCOUNT, WATERINGCOUNT
    }
    
    @Data
    public static class TimeStatistics {
        int time;
        int collected, helped, watered, wateredcount, wateringcount;
        /** 被收（支付宝 robbedTotal 口径；旧文件无此字段读为 0） */
        int robbed;
        
        public TimeStatistics() {
        }
        
        TimeStatistics(int i) {
            reset(i);
        }
        
        public void reset(int i) {
            time = i;
            collected = 0;
            helped = 0;
            watered = 0;
            wateredcount = 0;
            wateringcount = 0;
            robbed = 0;
        }
    }
    
}
