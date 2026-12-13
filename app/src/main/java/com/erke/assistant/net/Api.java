package com.erke.assistant.net;

import android.content.Context;

import com.erke.assistant.reminder.ReminderScheduler;

/** 全局单例：设备指纹 + API 客户端 + 会话。 */
public final class Api {

    private static volatile Api instance;

    private final Context appContext;
    private final DeviceIdentity identity;
    private final DmClient client;
    private final Session session;

    private Api(Context context) {
        appContext = context.getApplicationContext();
        identity = new DeviceIdentity(context);
        client = new DmClient(identity);
        session = new Session(context);
        client.setCredentials(session.uid(), session.token());
    }

    public static Api get(Context context) {
        if (instance == null) {
            synchronized (Api.class) {
                if (instance == null) {
                    instance = new Api(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    public DmClient client() {
        return client;
    }

    public Session session() {
        return session;
    }

    public void logout() {
        // 先取消当前账号的待触发闹钟（会话清掉后就找不到归属了）
        ReminderScheduler.cancelAll(appContext);
        session.clear();
        client.setCredentials("", "");
    }
}
