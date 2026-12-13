package com.erke.assistant.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 本地数据库：
 * reminders        报名提醒（一次性闹钟的持久化，重启后靠它恢复）
 * completed_marks  「已完成」手动标记（纯本地，不同步服务器）
 * activity_cache   活动详情缓存（先展示旧数据再联网刷新，也用于离线对照）
 */
public class DbHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "erke_assistant.db";
    private static final int DB_VERSION = 2;

    private static volatile DbHelper instance;

    public static DbHelper get(Context context) {
        if (instance == null) {
            synchronized (DbHelper.class) {
                if (instance == null) {
                    instance = new DbHelper(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private DbHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE reminders("
                + "activity_id TEXT PRIMARY KEY,"
                + "name TEXT NOT NULL DEFAULT '',"
                + "sign_start INTEGER NOT NULL,"
                + "remind_at INTEGER NOT NULL,"
                + "lead_minutes INTEGER NOT NULL,"
                + "created_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE completed_marks("
                + "activity_id TEXT PRIMARY KEY,"
                + "name TEXT NOT NULL DEFAULT '',"
                + "marked_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE activity_cache("
                + "activity_id TEXT PRIMARY KEY,"
                + "json TEXT NOT NULL,"
                + "updated_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE IF NOT EXISTS plaza_cache("
                + "key TEXT PRIMARY KEY,"
                + "json TEXT NOT NULL,"
                + "updated_at INTEGER NOT NULL)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("CREATE TABLE IF NOT EXISTS plaza_cache("
                    + "key TEXT PRIMARY KEY,"
                    + "json TEXT NOT NULL,"
                    + "updated_at INTEGER NOT NULL)");
        }
    }

    // ---------------- 提醒 ----------------

    public void putReminder(String activityId, String name, long signStart,
                            long remindAt, int leadMinutes) {
        ContentValues v = new ContentValues();
        v.put("activity_id", activityId);
        v.put("name", name);
        v.put("sign_start", signStart);
        v.put("remind_at", remindAt);
        v.put("lead_minutes", leadMinutes);
        v.put("created_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("reminders", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void deleteReminder(String activityId) {
        getWritableDatabase().delete("reminders", "activity_id=?",
                new String[]{activityId});
    }

    public boolean hasReminder(String activityId) {
        try (Cursor c = getReadableDatabase().query("reminders",
                new String[]{"activity_id"}, "activity_id=?",
                new String[]{activityId}, null, null, null)) {
            return c != null && c.moveToFirst();
        }
    }

    public List<Reminder> allReminders() {
        List<Reminder> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("reminders", null, null, null,
                null, null, "remind_at ASC")) {
            if (c != null) {
                while (c.moveToNext()) {
                    Reminder r = new Reminder();
                    r.activityId = c.getString(c.getColumnIndexOrThrow("activity_id"));
                    r.name = c.getString(c.getColumnIndexOrThrow("name"));
                    r.signStart = c.getLong(c.getColumnIndexOrThrow("sign_start"));
                    r.remindAt = c.getLong(c.getColumnIndexOrThrow("remind_at"));
                    r.leadMinutes = c.getInt(c.getColumnIndexOrThrow("lead_minutes"));
                    out.add(r);
                }
            }
        }
        return out;
    }

    /** 提醒记录。 */
    public static class Reminder {
        public String activityId = "";
        public String name = "";
        public long signStart;
        public long remindAt;
        public int leadMinutes;
    }

    /** 所有已设提醒的活动 id（列表角标用）。 */
    public Set<String> reminderIds() {
        Set<String> ids = new HashSet<>();
        for (Reminder r : allReminders()) {
            ids.add(r.activityId);
        }
        return ids;
    }

    // ---------------- 已完成标记 ----------------

    public void markCompleted(String activityId, String name) {
        ContentValues v = new ContentValues();
        v.put("activity_id", activityId);
        v.put("name", name);
        v.put("marked_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("completed_marks", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void unmarkCompleted(String activityId) {
        getWritableDatabase().delete("completed_marks", "activity_id=?",
                new String[]{activityId});
    }

    public boolean isCompleted(String activityId) {
        try (Cursor c = getReadableDatabase().query("completed_marks",
                new String[]{"activity_id"}, "activity_id=?",
                new String[]{activityId}, null, null, null)) {
            return c != null && c.moveToFirst();
        }
    }

    public Set<String> completedIds() {
        Set<String> ids = new HashSet<>();
        try (Cursor c = getReadableDatabase().query("completed_marks",
                new String[]{"activity_id"}, null, null, null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    ids.add(c.getString(0));
                }
            }
        }
        return ids;
    }

    // ---------------- 活动缓存 ----------------

    public void cacheActivity(String activityId, String json) {
        ContentValues v = new ContentValues();
        v.put("activity_id", activityId);
        v.put("json", json);
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("activity_cache", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** 没有缓存返回 null。 */
    public String cachedActivity(String activityId) {
        try (Cursor c = getReadableDatabase().query("activity_cache",
                new String[]{"json"}, "activity_id=?",
                new String[]{activityId}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        }
        return null;
    }

    // ---------------- 广场列表缓存（离线秒开） ----------------

    public void putPlazaCache(String json) {
        ContentValues v = new ContentValues();
        v.put("key", "plaza");
        v.put("json", json);
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("plaza_cache", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public String plazaCache() {
        try (Cursor c = getReadableDatabase().query("plaza_cache",
                new String[]{"json"}, "key=?",
                new String[]{"plaza"}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        }
        return null;
    }
}
