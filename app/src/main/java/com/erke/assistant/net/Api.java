package com.erke.assistant.net;

import android.content.Context;

/** 全局单例：设备指纹 + API 客户端 + 会话。 */
public final class Api {

    private static volatile Api instance;

    private final DeviceIdentity identity;
    private final DmClient client;
    private final Session session;

    private Api(Context context) {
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
        session.clear();
        client.setCredentials("", "");
    }
}
