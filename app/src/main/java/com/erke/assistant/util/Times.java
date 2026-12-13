package com.erke.assistant.util;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 时间格式化（只在主线程使用）。 */
public final class Times {

    private static final SimpleDateFormat SHORT =
            new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
    private static final SimpleDateFormat FULL =
            new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);

    private Times() {
    }

    public static String fmt(long ts) {
        return ts <= 0 ? "—" : SHORT.format(new Date(ts));
    }

    public static String fmtFull(long ts) {
        return ts <= 0 ? "—" : FULL.format(new Date(ts));
    }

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
        return fmt(start) + " ~ " + fmt(end);
    }
}
