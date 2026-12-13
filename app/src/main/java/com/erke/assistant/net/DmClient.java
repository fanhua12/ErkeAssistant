package com.erke.assistant.net;

import com.erke.assistant.crypto.DmCrypto;
import com.erke.assistant.crypto.DmDes;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 到梦空间 App API 客户端。
 *
 * 协议：POST https://appdmkj.5idream.net/{path}
 *       Header: standardUA(设备指纹JSON) / user-agent: okhttp/3.11.0
 *       Body:   d=<加密参数> (form-urlencoded)
 * 所有业务参数都放进加密体，没有 Authorization 头。
 */
public class DmClient {

    public static final String HOST = "https://appdmkj.5idream.net";
    private static final String PATH_LOGIN_PHONE = "/v2/login/phone";
    private static final String PATH_ACTIVITIES = "/v2/activity/activities";
    private static final String PATH_DETAIL = "/v2/activity/detail";
    private static final String PATH_SIGNUP_SUBMIT = "/v2/signup/submit";
    private static final String PATH_SIGNUP_INFO = "/v2/signup/info";
    private static final String PATH_SIGNUP_CANCEL = "/v2/signup/cancel";
    private static final String PATH_MINE_LIST = "/v2/activity/mine/list";
    private static final String PATH_MINE_HOMEPAGE = "/v3/user/mine_homepage";
    private static final String VERSION = "5.0.0";

    private final OkHttpClient http;
    private final DeviceIdentity identity;
    private String uid = "";
    private String token = "";
    private long lastCall = 0;

    public DmClient(DeviceIdentity identity) {
        this.identity = identity;
        this.http = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .proxy(Proxy.NO_PROXY)
                .build();
    }

    public void setCredentials(String uid, String token) {
        this.uid = uid == null ? "" : uid;
        this.token = token == null ? "" : token;
    }

    public String getUid() {
        return uid;
    }

    /** 账号 + 密码登录，换回 uid / token / 个人资料。 */
    public LoginResult loginAccount(String account, String password) throws ApiException {
        Map<String, String> base = new LinkedHashMap<>();
        base.put("uid", "");
        base.put("token", "");
        base.put("account", account);
        base.put("pwd", DmDes.encryptPassword(password));
        base.put("version", VERSION);
        base.put("signToken", DmCrypto.signToken(base));

        JSONObject data = execute(PATH_LOGIN_PHONE, DmCrypto.makeD(base));
        LoginResult result = new LoginResult();
        result.uid = data.optString("uid", "");
        result.token = data.optString("token", "");
        result.name = firstNonEmpty(data.optString("displayName"), data.optString("name"));
        result.school = data.optString("schoolName", "");
        result.college = data.optString("collegeName", "");
        result.studentId = data.optString("studentId", "");
        result.phone = data.optString("phone", "");
        this.uid = result.uid;
        this.token = result.token;
        return result;
    }

    /** 全校活动列表（分页）。 */
    public JSONObject activities(int page) throws ApiException {
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("page", String.valueOf(page));
        return post(PATH_ACTIVITIES, extra, true, true);
    }

    /** 活动详情。注意：此接口不能带 timestamp。 */
    public JSONObject detail(String activityId) throws ApiException {
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("activityId", activityId);
        return post(PATH_DETAIL, extra, true, false);
    }

    /** 我参与的活动。需要 keyword/page/type 三件套，且不能带 timestamp。 */
    public JSONObject mineList(int page) throws ApiException {
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("page", String.valueOf(page));
        extra.put("keyword", "");
        extra.put("type", "1");
        return post(PATH_MINE_LIST, extra, true, false);
    }

    /** 报名前置信息（joinTip / joinMaxNum / 是否需要验证码），不能带 timestamp。 */
    public JSONObject signupInfo(String activityId) throws ApiException {
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("activityId", activityId);
        return post(PATH_SIGNUP_INFO, extra, true, false);
    }

    /**
     * 提交报名。必须带 jPushId（与 standardUA 一致）和 useNumber，否则 -2000。
     */
    public JSONObject submit(String activityId, String formData, String remark) throws ApiException {
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("activityId", activityId);
        extra.put("data", formData == null ? "[]" : formData);
        extra.put("remark", remark == null ? "" : remark);
        extra.put("useNumber", "0");
        extra.put("jPushId", identity.getJPushId());
        return post(PATH_SIGNUP_SUBMIT, extra, true, true);
    }

    /** 取消报名。参数是 signUpId（不是 activityId），不能带 timestamp。 */
    public JSONObject cancel(String signUpId) throws ApiException {
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("signUpId", signUpId);
        return post(PATH_SIGNUP_CANCEL, extra, true, false);
    }

    /** 「我的」页数据（积分在 accountList 中 accountTypeSchoolName==积分 的 accountMoney）。 */
    public JSONObject mineHomepage() throws ApiException {
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("page", "1");
        return post(PATH_MINE_HOMEPAGE, extra, true, true);
    }

    /** 验证凭据是否有效。 */
    public boolean ping() {
        try {
            activities(1);
            return true;
        } catch (ApiException e) {
            return false;
        }
    }

    private JSONObject post(String path, Map<String, String> extra,
                            boolean auth, boolean ts) throws ApiException {
        Map<String, String> params = new LinkedHashMap<>();
        if (auth) {
            params.put("uid", uid);
            params.put("token", token);
            params.put("version", VERSION);
        }
        if (extra != null) {
            for (Map.Entry<String, String> entry : extra.entrySet()) {
                if (entry.getValue() != null) {
                    params.put(entry.getKey(), entry.getValue());
                }
            }
        }
        if (ts) {
            params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        }
        params.put("signToken", DmCrypto.signToken(params));
        return execute(path, DmCrypto.makeD(params));
    }

    private JSONObject execute(String path, String d) throws ApiException {
        throttle();
        RequestBody body = new FormBody.Builder().add("d", d).build();
        Request request = new Request.Builder()
                .url(HOST + path)
                .header("standardUA", identity.standardUA())
                .header("User-Agent", "okhttp/3.11.0")
                .header("Accept-Encoding", "gzip")
                .post(body)
                .build();
        try (Response response = http.newCall(request).execute()) {
            String text = response.body() != null ? response.body().string() : "";
            JSONObject json;
            try {
                json = new JSONObject(text);
            } catch (JSONException e) {
                throw new ApiException("BADJSON", "响应解析失败: " + truncate(text), null);
            }
            String code = json.optString("code", "");
            if ("100".equals(code)) {
                JSONObject data = json.optJSONObject("data");
                return data != null ? data : new JSONObject();
            }
            throw new ApiException(code, extractMsg(json), json);
        } catch (IOException e) {
            throw new ApiException("NETWORK", "网络错误: " + e.getMessage(), null);
        }
    }

    private static String extractMsg(JSONObject json) {
        JSONObject actionSheet = json.optJSONObject("actionSheet");
        if (actionSheet != null) {
            String content = actionSheet.optString("content", "");
            if (!content.isEmpty()) {
                return content;
            }
        }
        return json.optString("msg", "");
    }

    private void throttle() {
        long gap = (long) (500 * (0.85 + Math.random() * 0.35));
        long wait = lastCall + gap - System.currentTimeMillis();
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        lastCall = System.currentTimeMillis();
    }

    private static String firstNonEmpty(String a, String b) {
        return a != null && !a.isEmpty() ? a : (b == null ? "" : b);
    }

    private static String truncate(String s) {
        return s.length() > 200 ? s.substring(0, 200) : s;
    }

    /** 登录结果。 */
    public static class LoginResult {
        public String uid = "";
        public String token = "";
        public String name = "";
        public String school = "";
        public String college = "";
        public String studentId = "";
        public String phone = "";
    }
}
