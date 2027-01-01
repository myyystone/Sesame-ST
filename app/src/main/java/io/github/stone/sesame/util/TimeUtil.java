package io.github.stone.sesame.util;

import android.annotation.SuppressLint;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * @author Constanline
 * @since 2023/07/17
 */
public class TimeUtil {

    /** 蚂蚁森林收能量高峰：每天 7:00–7:30，此时服务端限流最严、能量竞争最激烈 */
    public static boolean isEnergyPeakTime() {
        return isEnergyPeakTime(System.currentTimeMillis());
    }

    /** 收能量高峰判定：以小时+分钟区间判断，避免依赖用户自定义的「仅收能量时间」配置 */
    public static boolean isEnergyPeakTime(long timeMillis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(timeMillis);
        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        int minute = calendar.get(Calendar.MINUTE);
        return hour == 7 && minute < 30;
    }

    public static Boolean checkNowInTimeRange(String timeRange) {
        return checkInTimeRange(System.currentTimeMillis(), timeRange);
    }

    public static Boolean checkInTimeRange(Long timeMillis, List<String> timeRangeList) {
        for (String timeRange : timeRangeList) {
            if (checkInTimeRange(timeMillis, timeRange)) {
                return true;
            }
        }
        return false;
    }

    public static Boolean checkInTimeRange(Long timeMillis, String timeRange) {
        try {
            String[] timeRangeArray = timeRange.split("-");
            if (timeRangeArray.length == 2) {
                String min = timeRangeArray[0];
                String max = timeRangeArray[1];
                return isAfterOrCompareTimeStr(timeMillis, min) && isBeforeOrCompareTimeStr(timeMillis, max);
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
        return false;
    }

    public static Boolean isNowBeforeTimeStr(String beforeTimeStr) {
        return isBeforeTimeStr(System.currentTimeMillis(), beforeTimeStr);
    }

    public static Boolean isNowAfterTimeStr(String afterTimeStr) {
        return isAfterTimeStr(System.currentTimeMillis(), afterTimeStr);
    }

    public static Boolean isNowBeforeOrCompareTimeStr(String beforeTimeStr) {
        return isBeforeOrCompareTimeStr(System.currentTimeMillis(), beforeTimeStr);
    }

    public static Boolean isNowAfterOrCompareTimeStr(String afterTimeStr) {
        return isAfterOrCompareTimeStr(System.currentTimeMillis(), afterTimeStr);
    }

    public static Boolean isBeforeTimeStr(Long timeMillis, String beforeTimeStr) {
        Integer compared = isCompareTimeStr(timeMillis, beforeTimeStr);
        if (compared != null) {
            return compared < 0;
        }
        return false;
    }

    public static Boolean isAfterTimeStr(Long timeMillis, String afterTimeStr) {
        Integer compared = isCompareTimeStr(timeMillis, afterTimeStr);
        if (compared != null) {
            return compared > 0;
        }
        return false;
    }

    public static Boolean isBeforeOrCompareTimeStr(Long timeMillis, String beforeTimeStr) {
        Integer compared = isCompareTimeStr(timeMillis, beforeTimeStr);
        if (compared != null) {
            return compared <= 0;
        }
        return false;
    }

    public static Boolean isAfterOrCompareTimeStr(Long timeMillis, String afterTimeStr) {
        Integer compared = isCompareTimeStr(timeMillis, afterTimeStr);
        if (compared != null) {
            return compared >= 0;
        }
        return false;
    }

    public static Integer isCompareTimeStr(Long timeMillis, String compareTimeStr) {
        try {
            Calendar timeCalendar = Calendar.getInstance();
            timeCalendar.setTimeInMillis(timeMillis);
            Calendar compareCalendar = getTodayCalendarByTimeStr(compareTimeStr);
            if (compareCalendar != null) {
                return timeCalendar.compareTo(compareCalendar);
            }
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
        return null;
    }

    public static Calendar getTodayCalendarByTimeStr(String timeStr) {
        return getCalendarByTimeStr((Long) null, timeStr);
    }

    public static Calendar getCalendarByTimeStr(Long timeMillis, String timeStr) {
        try {
            Calendar timeCalendar = getCalendarByTimeMillis(timeMillis);
            return getCalendarByTimeStr(timeCalendar, timeStr);
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
        return null;
    }

    public static Calendar getCalendarByTimeStr(Calendar timeCalendar, String timeStr) {
        try {
            int length = timeStr.length();
            switch (length) {
                case 6:
                    timeCalendar.set(Calendar.SECOND, Integer.parseInt(timeStr.substring(4)));
                    timeCalendar.set(Calendar.MINUTE, Integer.parseInt(timeStr.substring(2, 4)));
                    timeCalendar.set(Calendar.HOUR_OF_DAY, Integer.parseInt(timeStr.substring(0, 2)));
                    break;
                case 4:
                    timeCalendar.set(Calendar.SECOND, 0);
                    timeCalendar.set(Calendar.MINUTE, Integer.parseInt(timeStr.substring(2, 4)));
                    timeCalendar.set(Calendar.HOUR_OF_DAY, Integer.parseInt(timeStr.substring(0, 2)));
                    break;
                case 2:
                    timeCalendar.set(Calendar.SECOND, 0);
                    timeCalendar.set(Calendar.MINUTE, 0);
                    timeCalendar.set(Calendar.HOUR_OF_DAY, Integer.parseInt(timeStr.substring(0, 2)));
                    break;
                default:
                    return null;
            }
            timeCalendar.set(Calendar.MILLISECOND, 0);
            return timeCalendar;
        } catch (Exception e) {
            Log.printStackTrace(e);
        }
        return null;
    }

    public static Calendar getCalendarByTimeMillis(Long timeMillis) {
        Calendar timeCalendar = Calendar.getInstance();
        if (timeMillis != null) {
            timeCalendar.setTimeInMillis(timeMillis);
        }
        return timeCalendar;
    }

    public static String getTimeStr(long ts) {
        return DateFormat.getTimeInstance().format(new java.util.Date(ts));
    }

    public static String getDateStr() {
        return getDateStr(0);
    }

    public static String getDateStr(int plusDay) {
        Calendar c = Calendar.getInstance();
        if (plusDay != 0) {
            c.add(Calendar.DATE, plusDay);
        }
        return DateFormat.getDateInstance().format(c.getTime());
    }

    public static Calendar getToday() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    public static Calendar getNow() {
        return Calendar.getInstance();
    }

    /** 本线程「主动等待」计时作用域：sleep() 累计其中的节流/固定停留时长，收尾从墙钟里扣掉。 */
    private static final ThreadLocal<WaitScope> WAIT_SCOPE = new ThreadLocal<>();

    /** 一次模块执行的等待累计；parent 支持同线程嵌套（内层结束后恢复外层）。 */
    public static final class WaitScope {
        final WaitScope parent;
        long waitedMs;

        WaitScope(WaitScope parent) {
            this.parent = parent;
        }
    }

    /** 开启等待计时作用域；返回句柄供收尾读取并恢复外层。 */
    public static WaitScope beginWaitScope() {
        WaitScope scope = new WaitScope(WAIT_SCOPE.get());
        WAIT_SCOPE.set(scope);
        return scope;
    }

    /** 收尾：返回本作用域累计的等待毫秒数，并恢复外层作用域。 */
    public static long endWaitScope(WaitScope scope) {
        if (scope == null) {
            return 0L;
        }
        WAIT_SCOPE.set(scope.parent);
        return Math.max(0L, scope.waitedMs);
    }

    public static void sleep(long millis) {
        io.github.stone.sesame.data.task.ModelTask.checkCancelled();
        WaitScope scope = WAIT_SCOPE.get();
        long waitStart = scope == null ? 0L : System.nanoTime();
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new io.github.stone.sesame.data.task.TaskCancelledException();
        } finally {
            if (scope != null) {
                scope.waitedMs += Math.max(0L, (System.nanoTime() - waitStart) / 1_000_000L);
            }
        }
        io.github.stone.sesame.data.task.ModelTask.checkCancelled();
    }

    /**
     * 获取指定时间的周数
     * @param dateTime 时间
     * @return 当前年的第几周
     */
    public static int getWeekNumber(Date dateTime) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(dateTime);
        // 设置周的第一天为周一
        calendar.setFirstDayOfWeek(Calendar.MONDAY);
        return calendar.get(Calendar.WEEK_OF_YEAR);
    }

    /**
     * 比较第一个日历的天数小于第二个日历的天数
     * @param firstCalendar 第一个日历
     * @param secondCalendar 第二个日历
     * @return Boolean 如果小于，则为true，否则为false
     */
    public static Boolean isLessThanSecondOfDays(Calendar firstCalendar, Calendar secondCalendar) {
        return (firstCalendar.get(Calendar.YEAR) < secondCalendar.get(Calendar.YEAR))
                || (firstCalendar.get(Calendar.YEAR) == secondCalendar.get(Calendar.YEAR)
                && firstCalendar.get(Calendar.DAY_OF_YEAR) < secondCalendar.get(Calendar.DAY_OF_YEAR));
    }

    /**
     * 比较第一个时间戳的天数是否小于第二个时间戳的天数
     * @param firstTimestamp 第一个时间戳
     * @param secondTimestamp 第二个时间戳
     * @return Boolean 如果小于，则为true，否则为false
     */
    public static Boolean isLessThanSecondOfDays(Long firstTimestamp, Long secondTimestamp) {
        Calendar firstCalendar = getCalendarByTimeMillis(firstTimestamp);
        Calendar secondCalendar = getCalendarByTimeMillis(secondTimestamp);
        return isLessThanSecondOfDays(firstCalendar, secondCalendar);
    }

    /**
     * 通过时间戳比较传入的时间戳的天数是否小于当前时间戳的天数
     * @param timestamp 时间戳
     * @return Boolean 如果小于当前时间戳所计算的天数，则为true，否则为false
     */
    public static Boolean isLessThanNowOfDays(Long timestamp) {
        return isLessThanSecondOfDays(getCalendarByTimeMillis(timestamp), getNow());
    }

    /**
     * 判断两个日历对象是否为同一天
     * @param firstCalendar 第一个日历对象
     * @param secondCalendar 第二个日历对象
     * @return 两个日历对象是否为同一天
     */
    public static Boolean isSameDay(Calendar firstCalendar, Calendar secondCalendar) {
        return firstCalendar.get(Calendar.YEAR) == secondCalendar.get(Calendar.YEAR)
                && firstCalendar.get(Calendar.DAY_OF_YEAR) == secondCalendar.get(Calendar.DAY_OF_YEAR);
    }

    /**
     * 判断两个时间戳是否为同一天
     * @param firstTimestamp 第一个时间戳
     * @param secondTimestamp 第二个时间戳
     * @return 两个时间戳是否为同一天
     */
    public static Boolean isSameDay(Long firstTimestamp, Long secondTimestamp) {
        Calendar firstCalendar = getCalendarByTimeMillis(firstTimestamp);
        Calendar secondCalendar = getCalendarByTimeMillis(secondTimestamp);
        return isSameDay(firstCalendar, secondCalendar);
    }

    /**
     * 判断日历对象是否为今天
     * @param calendar 日历对象
     * @return 日历对象是否为今天
     */
    public static Boolean isToday(Calendar calendar) {
        return isSameDay(getToday(), calendar);
    }

    /**
     * 判断时间戳是否为今天
     * @param timestamp 时间戳
     * @return 时间戳是否为今天
     */
    public static Boolean isToday(Long timestamp) {
        return isToday(getCalendarByTimeMillis(timestamp));
    }

    @SuppressLint("SimpleDateFormat")
    public static DateFormat getCommonDateFormat() {
        return new SimpleDateFormat("dd日HH:mm:ss");
    }
    @SuppressLint("SimpleDateFormat")
    public static DateFormat getCommonDateFormatS() {
        return new SimpleDateFormat("dd日HHmmss");
    }

    @SuppressLint("SimpleDateFormat")
    public static String getCommonDate(Long timestamp) {
        return getCommonDateFormat().format(timestamp);
    }

    @SuppressLint("SimpleDateFormat")
    public static String getCommonDateS(Long timestamp) {
        return getCommonDateFormatS().format(timestamp);
    }

}
