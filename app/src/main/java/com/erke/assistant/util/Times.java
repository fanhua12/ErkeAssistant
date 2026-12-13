package com.erke.assistant.util;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** 时间格式化（只在主线程使用）。 */
public final class Times {

    private static final SimpleDateFormat SHORT =
            new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
    private static final SimpleDateFormat FULL =
            new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
    private static final SimpleDateFormat SHORT_DATE =
            new SimpleDateFormat("MM-dd", Locale.CHINA);
    private static final SimpleDateFormat FULL_DATE =
            new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);

    private Times() {
    }

    public static String fmt(long ts) {
        return ts <= 0 ? "—" : SHORT.format(new Date(ts));
    }

    public static String fmtFull(long ts) {
        return ts <= 0 ? "—" : FULL.format(new Date(ts));
    }

    /** 是否正好是零点（纯日期，无具体时刻）。 */
    private static boolean midnight(long ts) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ts);
        return c.get(Calendar.HOUR_OF_DAY) == 0 && c.get(Calendar.MINUTE) == 0
                && c.get(Calendar.SECOND) == 0 && c.get(Calendar.MILLISECOND) == 0;
    }

    /** 列表用区间：纯日期显示「MM-dd ~ MM-dd」，带时刻则显示到分钟。 */
    public static String range(long start, long end) {
        if (start <= 0 && end <= 0) {
            return "—";
        }
        if (start <= 0) {
            return "至 " + fmt(end);
        }
        if (end <= 0) {
            return fmt(start) + " 起";
        }
        if (midnight(start) && midnight(end)) {
            return SHORT_DATE.format(new Date(start))
                    + " ~ " + SHORT_DATE.format(new Date(end));
        }
        return fmt(start) + " ~ " + fmt(end);
    }

    /** 详情页用区间（带年份）。 */
    public static String rangeFull(long start, long end) {
        if (start <= 0 && end <= 0) {
            return "—";
        }
        if (start <= 0) {
            return "至 " + fmtFull(end);
        }
        if (end <= 0) {
            return fmtFull(start) + " 起";
        }
        if (midnight(start) && midnight(end)) {
            return FULL_DATE.format(new Date(start))
                    + " ~ " + FULL_DATE.format(new Date(end));
        }
        return fmtFull(start) + " ~ " + fmtFull(end);
    }
}
