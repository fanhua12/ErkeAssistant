package com.erke.assistant.reminder;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机完成后恢复所有提醒（系统闹钟重启后会被清空）。 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            ReminderScheduler.rescheduleAll(context);
        }
    }
}
