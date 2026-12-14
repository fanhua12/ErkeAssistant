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
 * favorites        「收藏」标记（纯本地，与报名/完成状态无关）
 * activity_cache   活动详情缓存（先展示旧数据再联网刷新，也用于离线对照）
 * plaza_cache      广场列表缓存（离线秒开）
 *
 * 所有键都带当前登录 uid 前缀（"uid|原始键"），换账号互不可见。
 */
public class DbHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "erke_assistant.db";
    private static final int DB_VERSION = 4;

    private static volatile DbHelper instance;
    private final Context appContext;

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
        appContext = context.getApplicationContext();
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
        db.execSQL("CREATE TABLE favorites("
                + "activity_id TEXT PRIMARY KEY,"
                + "name TEXT NOT NULL DEFAULT '',"
                + "json TEXT NOT NULL DEFAULT '',"
                + "added_at INTEGER NOT NULL)");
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
        if (oldVersion < 3) {
            // 给旧数据补当前账号前缀；没登录就无从归属，直接清掉
            String uid = uid();
            if (uid.isEmpty()) {
                db.execSQL("DELETE FROM reminders");
                db.execSQL("DELETE FROM completed_marks");
                db.execSQL("DELETE FROM activity_cache");
                db.execSQL("DELETE FROM plaza_cache");
            } else {
                db.execSQL("UPDATE reminders SET activity_id='" + uid + "|' || activity_id");
                db.execSQL("UPDATE completed_marks SET activity_id='" + uid
                        + "|' || activity_id");
                db.execSQL("UPDATE activity_cache SET activity_id='" + uid
                        + "|' || activity_id");
                db.execSQL("UPDATE plaza_cache SET key='" + uid + "|' || key");
            }
        }
        if (oldVersion < 4) {
            db.execSQL("CREATE TABLE IF NOT EXISTS favorites("
                    + "activity_id TEXT PRIMARY KEY,"
                    + "name TEXT NOT NULL DEFAULT '',"
                    + "json TEXT NOT NULL DEFAULT '',"
                    + "added_at INTEGER NOT NULL)");
        }
    }

    private String uid() {
        return new com.erke.assistant.net.Session(appContext).uid();
    }

    /** 存储键 = uid 前缀 + 原始键，实现账号隔离。 */
    private String key(String raw) {
        return uid() + "|" + raw;
    }

    /** 读取时去掉 uid 前缀。 */
    private static String strip(String stored) {
        int i = stored == null ? -1 : stored.indexOf('|');
        return i < 0 ? stored : stored.substring(i + 1);
    }

    // ---------------- 提醒 ----------------

    public void putReminder(String activityId, String name, long signStart,
                            long remindAt, int leadMinutes) {
        ContentValues v = new ContentValues();
        v.put("activity_id", key(activityId));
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
                new String[]{key(activityId)});
    }

    public boolean hasReminder(String activityId) {
        try (Cursor c = getReadableDatabase().query("reminders",
                new String[]{"activity_id"}, "activity_id=?",
                new String[]{key(activityId)}, null, null, null)) {
            return c != null && c.moveToFirst();
        }
    }

    public List<Reminder> allReminders() {
        List<Reminder> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("reminders", null,
                "activity_id LIKE ?", new String[]{uid() + "|%"},
                null, null, "remind_at ASC")) {
            if (c != null) {
                while (c.moveToNext()) {
                    Reminder r = new Reminder();
                    r.activityId = strip(
                            c.getString(c.getColumnIndexOrThrow("activity_id")));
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
        v.put("activity_id", key(activityId));
        v.put("name", name);
        v.put("marked_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("completed_marks", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void unmarkCompleted(String activityId) {
        getWritableDatabase().delete("completed_marks", "activity_id=?",
                new String[]{key(activityId)});
    }

    public boolean isCompleted(String activityId) {
        try (Cursor c = getReadableDatabase().query("completed_marks",
                new String[]{"activity_id"}, "activity_id=?",
                new String[]{key(activityId)}, null, null, null)) {
            return c != null && c.moveToFirst();
        }
    }

    public Set<String> completedIds() {
        Set<String> ids = new HashSet<>();
        try (Cursor c = getReadableDatabase().query("completed_marks",
                new String[]{"activity_id"}, "activity_id LIKE ?",
                new String[]{uid() + "|%"}, null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    ids.add(strip(c.getString(0)));
                }
            }
        }
        return ids;
    }

    // ---------------- 收藏 ----------------

    /** json 存活动快照：收藏了广场里没报名的活动时，收藏页也能离线渲染卡片。 */
    public void addFavorite(String activityId, String name, String json) {
        ContentValues v = new ContentValues();
        v.put("activity_id", key(activityId));
        v.put("name", name);
        v.put("json", json == null ? "" : json);
        v.put("added_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("favorites", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void removeFavorite(String activityId) {
        getWritableDatabase().delete("favorites", "activity_id=?",
                new String[]{key(activityId)});
    }

    public boolean isFavorite(String activityId) {
        try (Cursor c = getReadableDatabase().query("favorites",
                new String[]{"activity_id"}, "activity_id=?",
                new String[]{key(activityId)}, null, null, null)) {
            return c != null && c.moveToFirst();
        }
    }

    public Set<String> favoriteIds() {
        Set<String> ids = new HashSet<>();
        try (Cursor c = getReadableDatabase().query("favorites",
                new String[]{"activity_id"}, "activity_id LIKE ?",
                new String[]{uid() + "|%"}, null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    ids.add(strip(c.getString(0)));
                }
            }
        }
        return ids;
    }

    /** 收藏列表，按收藏时间倒序（新收的排前面）。 */
    public List<Favorite> allFavorites() {
        List<Favorite> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("favorites", null,
                "activity_id LIKE ?", new String[]{uid() + "|%"},
                null, null, "added_at DESC")) {
            if (c != null) {
                while (c.moveToNext()) {
                    Favorite f = new Favorite();
                    f.activityId = strip(
                            c.getString(c.getColumnIndexOrThrow("activity_id")));
                    f.name = c.getString(c.getColumnIndexOrThrow("name"));
                    f.json = c.getString(c.getColumnIndexOrThrow("json"));
                    out.add(f);
                }
            }
        }
        return out;
    }

    /** 收藏记录。 */
    public static class Favorite {
        public String activityId = "";
        public String name = "";
        public String json = "";
    }

    // ---------------- 活动缓存 ----------------

    public void cacheActivity(String activityId, String json) {
        ContentValues v = new ContentValues();
        v.put("activity_id", key(activityId));
        v.put("json", json);
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("activity_cache", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** 没有缓存返回 null。 */
    public String cachedActivity(String activityId) {
        try (Cursor c = getReadableDatabase().query("activity_cache",
                new String[]{"json"}, "activity_id=?",
                new String[]{key(activityId)}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        }
        return null;
    }

    // ---------------- 广场列表缓存（离线秒开） ----------------

    public void putPlazaCache(String json) {
        ContentValues v = new ContentValues();
        v.put("key", key("plaza"));
        v.put("json", json);
        v.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("plaza_cache", null, v,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    public String plazaCache() {
        try (Cursor c = getReadableDatabase().query("plaza_cache",
                new String[]{"json"}, "key=?",
                new String[]{key("plaza")}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        }
        return null;
    }
}
