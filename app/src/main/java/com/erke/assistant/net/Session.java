package com.erke.assistant.net;

import android.content.Context;
import android.content.SharedPreferences;

/** 登录会话（uid / token / 个人资料）持久化。 */
public class Session {

    private static final String PREFS = "session";

    private final SharedPreferences prefs;

    public Session(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public void save(String uid, String token, String name, String school) {
        prefs.edit()
                .putString("uid", uid)
                .putString("token", token)
                .putString("name", name)
                .putString("school", school)
                .apply();
    }

    public void clear() {
        prefs.edit().clear().apply();
    }

    public boolean isLoggedIn() {
        return uid().length() > 0 && token().length() > 0;
    }

    public String uid() {
        return prefs.getString("uid", "");
    }

    public String token() {
        return prefs.getString("token", "");
    }

    public String name() {
        return prefs.getString("name", "");
    }

    public String school() {
        return prefs.getString("school", "");
    }
}
