package com.erke.assistant.reminder;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.erke.assistant.App;
import com.erke.assistant.R;
import com.erke.assistant.db.DbHelper;
import com.erke.assistant.ui.ActivityDetailActivity;

import java.util.Locale;

/**
 * 闹钟到点：发一条一次性报名提醒通知。
 * 点通知或「立即报名」都会打开活动详情页并自动弹出报名确认框（仍需手动确认）。
 */
public class AlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String activityId = intent.getStringExtra(ReminderScheduler.EXTRA_ACTIVITY_ID);
        String name = intent.getStringExtra(ReminderScheduler.EXTRA_ACTIVITY_NAME);
        long signStart = intent.getLongExtra(ReminderScheduler.EXTRA_SIGN_START, 0);
        int leadMinutes = intent.getIntExtra(ReminderScheduler.EXTRA_LEAD_MINUTES, 5);
        if (activityId == null || activityId.isEmpty()) {
            return;
        }
        if (name == null || name.isEmpty()) {
            name = "该活动";
        }
        long now = System.currentTimeMillis();
        String text = signStart > now
                ? String.format(Locale.CHINA, "「%s」将在 %d 分钟后开始报名，抓紧！",
                        name, leadMinutes)
                : "「" + name + "」已开始报名，抓紧！";

        PendingIntent content = detailPendingIntent(context, activityId, name, 0);
        PendingIntent action = detailPendingIntent(context, activityId, name, 1);

        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(context, App.CHANNEL_REMINDER)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle(context.getString(R.string.reminder_notify_title))
                        .setContentText(text)
                        .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setCategory(NotificationCompat.CATEGORY_ALARM)
                        .setAutoCancel(true)
                        .setContentIntent(content)
                        .addAction(0, context.getString(R.string.notify_action_signup), action);

        try {
            NotificationManagerCompat.from(context).notify(activityId.hashCode(),
                    builder.build());
        } catch (SecurityException ignored) {
            // 未授予通知权限时静默放弃
        }
        // 一次性提醒：通知发出后再删记录，避免发失败时状态无处可查
        DbHelper.get(context).deleteReminder(activityId);
    }

    private static PendingIntent detailPendingIntent(Context context, String activityId,
                                                     String name, int requestCodeOffset) {
        Intent open = new Intent(context, ActivityDetailActivity.class);
        open.putExtra(ActivityDetailActivity.EXTRA_ACTIVITY_ID, activityId);
        open.putExtra(ActivityDetailActivity.EXTRA_ACTIVITY_NAME, name);
        open.putExtra(ActivityDetailActivity.EXTRA_AUTO_SIGNUP, true);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, activityId.hashCode() + requestCodeOffset,
                open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
