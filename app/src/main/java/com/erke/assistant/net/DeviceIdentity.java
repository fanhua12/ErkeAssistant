package com.erke.assistant.net;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Locale;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 设备指纹（standardUA）。
 * uuid / jPushId / 机型档案生成后持久化复用，不要每次更换：
 * 服务端风控按设备指纹记录，身份稳定才不容易被标记。
 */
public class DeviceIdentity {

    private static final String PREFS = "device_identity";
    private static final String[][] PRESETS = {
            {"yingyongbao", "V2301A", "qcom/sm8475", "15"},
            {"appstore", "PGT-AN10", "qcom/sm8550", "14"},
            {"huawei", "ALN-AL00", "qcom/sm8475", "15"},
            {"oppo", "PJD110", "qcom/sm8650", "15"},
    };

    private final SharedPreferences prefs;
    private String uuid;
    private String jPushId;
    private String channelName;
    private String device;
    private String hardware;
    private String sysVersion;
    private long createTime;

    public DeviceIdentity(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        load();
    }

    private void load() {
        uuid = prefs.getString("uuid", null);
        jPushId = prefs.getString("jpush_id", null);
        channelName = prefs.getString("channel_name", null);
        if (uuid == null || jPushId == null || channelName == null) {
            regenerate();
            return;
        }
        device = prefs.getString("device", "");
        hardware = prefs.getString("hardware", "");
        sysVersion = prefs.getString("sys_version", "");
        createTime = prefs.getLong("create_time", System.currentTimeMillis() - 86400000L);
    }

    /** 生成一套全新设备指纹（被风控标记后可调用更换）。 */
    public final void regenerate() {
        Random random = new Random();
        String[] preset = PRESETS[random.nextInt(PRESETS.length)];
        uuid = UUID.randomUUID().toString().replace("-", "");
        jPushId = String.format(Locale.ROOT, "%013x", System.currentTimeMillis() % (long) Math.pow(16, 13));
        channelName = preset[0];
        device = preset[1];
        hardware = preset[2];
        sysVersion = preset[3];
        createTime = System.currentTimeMillis() - 86400000L;
        prefs.edit()
                .putString("uuid", uuid)
                .putString("jpush_id", jPushId)
                .putString("channel_name", channelName)
                .putString("device", device)
                .putString("hardware", hardware)
                .putString("sys_version", sysVersion)
                .putLong("create_time", createTime)
                .apply();
    }

    public String getJPushId() {
        return jPushId;
    }

    /** 构造 standardUA 头（键排序紧凑 JSON，字段对齐 App 5.0.0）。 */
    public String standardUA() {
        long now = System.currentTimeMillis();
        TreeMap<String, String> profile = new TreeMap<>();
        profile.put("channelName", channelName);
        profile.put("countryCode", "CN");
        profile.put("createTime", String.valueOf(createTime));
        profile.put("device", device);
        profile.put("hardware", hardware);
        profile.put("jPushId", jPushId);
        profile.put("modifyTime", String.valueOf(now - 3600000L));
        profile.put("operator", "wifi");
        profile.put("screenResolution", "1264-2584");
        profile.put("startTime", String.valueOf(now - 600000L));
        profile.put("sysVersion", sysVersion);
        profile.put("system", "android");
        profile.put("uuid", uuid);
        profile.put("version", "5.0.0");
        return new JSONObject(profile).toString();
    }
}
