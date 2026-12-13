package com.erke.assistant;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;

public class App extends Application {

    public static final String CHANNEL_REMINDER = "reminder";

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_REMINDER,
                    getString(R.string.notification_channel_reminder),
                    NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("活动报名开始前的提醒通知");
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }
    }
}
