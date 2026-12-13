package com.erke.assistant.reminder;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;

import com.erke.assistant.db.DbHelper;

/**
 * 一次性精确闹钟：在「报名开始时间 - N 分钟」响一次，响过即删，不重复提醒。
 * 闹钟记录同时写库，重启后由 {@link BootReceiver} 恢复。
 */
public final class ReminderScheduler {

    public static final String EXTRA_ACTIVITY_ID = "activity_id";
    public static final String EXTRA_ACTIVITY_NAME = "activity_name";
    public static final String EXTRA_SIGN_START = "sign_start";
    public static final String EXTRA_LEAD_MINUTES = "lead_minutes";

    private ReminderScheduler() {
    }

    /** Android 12+ 需要用户授予「闹钟和提醒」权限才能设精确闹钟。 */
    public static boolean canScheduleExact(Context context) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
    }

    /**
     * 设置提醒。
     *
     * @return 错误文案；null 表示成功。"NO_EXACT_ALARM" 表示缺精确闹钟权限。
     */
    public static String schedule(Context context, String activityId, String name,
                                  long signStart, int leadMinutes) {
        if (signStart <= System.currentTimeMillis()) {
            return "报名时间已开始或无效，无法设置提醒";
        }
        if (!canScheduleExact(context)) {
            return "NO_EXACT_ALARM";
        }
        long remindAt = signStart - leadMinutes * 60_000L;
        if (remindAt <= System.currentTimeMillis()) {
            // 提前量已过但报名还没开始：3 秒后立即提醒
            remindAt = System.currentTimeMillis() + 3_000L;
        }
        AlarmManager am = context.getSystemService(AlarmManager.class);
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, remindAt,
                pendingIntent(context, activityId, name, signStart, leadMinutes, 0));
        DbHelper.get(context).putReminder(activityId, name, signStart, remindAt, leadMinutes);
        return null;
    }

    public static void cancel(Context context, String activityId) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        PendingIntent pi = existingPendingIntent(context, activityId);
        if (pi != null) {
            am.cancel(pi);
            pi.cancel();
        }
        DbHelper.get(context).deleteReminder(activityId);
    }

    /** 退出登录：取消当前账号所有待触发的系统闹钟并清空其提醒记录。 */
    public static void cancelAll(Context context) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        DbHelper db = DbHelper.get(context);
        for (DbHelper.Reminder r : db.allReminders()) {
            PendingIntent pi = existingPendingIntent(context, r.activityId);
            if (pi != null) {
                am.cancel(pi);
                pi.cancel();
            }
            db.deleteReminder(r.activityId);
        }
    }

    /** 开机后重设所有未过期提醒（关机会清空系统闹钟）。 */
    public static void rescheduleAll(Context context) {
        if (!canScheduleExact(context)) {
            return;
        }
        DbHelper db = DbHelper.get(context);
        AlarmManager am = context.getSystemService(AlarmManager.class);
        long now = System.currentTimeMillis();
        for (DbHelper.Reminder r : db.allReminders()) {
            if (r.signStart <= now) {
                db.deleteReminder(r.activityId);
                continue;
            }
            long remindAt = Math.max(r.remindAt, now + 3_000L);
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, remindAt,
                    pendingIntent(context, r.activityId, r.name, r.signStart,
                            r.leadMinutes, 0));
        }
    }

    private static PendingIntent pendingIntent(Context context, String activityId,
                                               String name, long signStart,
                                               int leadMinutes, int requestCodeOffset) {
        Intent intent = new Intent(context, AlarmReceiver.class);
        intent.putExtra(EXTRA_ACTIVITY_ID, activityId);
        intent.putExtra(EXTRA_ACTIVITY_NAME, name);
        intent.putExtra(EXTRA_SIGN_START, signStart);
        intent.putExtra(EXTRA_LEAD_MINUTES, leadMinutes);
        return PendingIntent.getBroadcast(context,
                activityId.hashCode() + requestCodeOffset, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent existingPendingIntent(Context context, String activityId) {
        Intent intent = new Intent(context, AlarmReceiver.class);
        return PendingIntent.getBroadcast(context, activityId.hashCode(), intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
    }
}
