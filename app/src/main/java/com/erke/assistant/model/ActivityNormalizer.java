package com.erke.assistant.model;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 活动归一化：各接口返回字段名不统一，用多候选名容错提取。
 * 状态码映射：1/2 未开始报名，3 报名中，4 进行中，5/6/7 已结束。
 */
public final class ActivityNormalizer {

    private ActivityNormalizer() {
    }

    public static Activity normalize(JSONObject a) {
        Activity act = new Activity();
        act.rawJson = a.toString();

        act.aid = pick(a, "activityId", "id", "activityid", "actId");
        act.name = nonEmpty(pick(a, "activityName", "name", "title", "actName"), "(无标题)");

        String joinedRaw = pick(a, "joinNum", "joinUserNum", "enrollNum", "signupNum",
                "joinCount", "alreadyJoinNum");
        boolean joinedKnown = !joinedRaw.isEmpty();
        act.joined = toInt(joinedRaw, 0);

        String capRaw = pick(a, "joinmaxnum", "activityMaxNum", "maxNum", "quota",
                "joinMaxNum", "limitNum", "personNum");
        if (capRaw.isEmpty()) {
            act.capacity = -1;
            act.quota = -2;
        } else if ("不限".equals(capRaw.trim())) {
            act.capacity = -1;
            act.quota = -1;
        } else {
            act.capacity = toInt(capRaw, -1);
            if (!joinedKnown) {
                act.quota = -2;
            } else {
                act.quota = act.capacity > 0 ? Math.max(act.capacity - act.joined, 0) : -1;
            }
        }

        act.statusRaw = toInt(pick(a, "status", "activityStatus", "state", "statusCode"), -1);
        act.statusText = pick(a, "statusText", "stateText", "statusDesc");
        String signStartRaw = pick(a, "joinstartdate", "signupStartTime", "signStartTime",
                "applyStartTime", "enrollStartTime", "registrationStartTime", "joinStartDate");
        act.signStart = parseTime(signStartRaw);
        act.signStartPrecise = isPreciseTime(signStartRaw);
        act.signEnd = parseTime(pick(a, "joinenddate", "signupEndTime", "signEndTime",
                "applyEndTime", "enrollEndTime", "registrationEndTime", "joinEndDate"), true);
        act.actStart = parseTime(pick(a, "startdateDate", "activityStartTime", "startTime",
                "beginTime", "startDate", "activitytime"));
        act.actEnd = parseTime(pick(a, "enddate", "activityEndTime", "endTime", "finishTime",
                "endDate", "activityStartTime", "activitytime"), true);

        long now = System.currentTimeMillis();
        switch (act.statusRaw) {
            case 1:
            case 2:
                act.state = Activity.STATE_SOON;
                break;
            case 3:
                act.state = Activity.STATE_OPEN;
                break;
            case 4:
                act.state = Activity.STATE_RUNNING;
                break;
            case 5:
            case 6:
            case 7:
                act.state = Activity.STATE_ENDED;
                break;
            default:
                // 状态码不认识：先用官方文案推断，再用时间推断
                if (act.statusText.contains("未开始")) {
                    act.state = Activity.STATE_SOON;
                } else if (act.statusText.contains("报名")
                        && !act.statusText.contains("结束")) {
                    act.state = Activity.STATE_OPEN;
                } else if (act.statusText.contains("进行")) {
                    act.state = Activity.STATE_RUNNING;
                } else if (act.statusText.contains("结束") || act.statusText.contains("完结")) {
                    // 「报名已结束」不代表活动结束：按活动时间判断活动中/已结束
                    act.state = (act.actEnd > 0 && now <= act.actEnd)
                            ? Activity.STATE_RUNNING : Activity.STATE_ENDED;
                } else if (act.signStart > 0 && now < act.signStart) {
                    act.state = Activity.STATE_SOON;
                } else if (act.signEnd > 0 && now > act.signEnd) {
                    act.state = (act.actEnd > 0 && now < act.actEnd)
                            ? Activity.STATE_RUNNING : Activity.STATE_ENDED;
                } else if (act.signStart > 0 && act.signEnd > 0) {
                    act.state = Activity.STATE_OPEN;
                } else {
                    act.state = Activity.STATE_UNKNOWN;
                }
        }
        if (Activity.STATE_OPEN.equals(act.state) && act.quota == 0) {
            act.state = Activity.STATE_FULL;
        }
        // 服务器状态码/文案有滞后（我的活动列表甚至没有报名截止时间字段）：
        // 报名截止已过、或官方文案明说「报名已结束」时，按活动时间改判
        boolean signupClosed = (act.signEnd > 0 && now > act.signEnd)
                || (act.statusText.contains("报名")
                        && act.statusText.contains("结束"));
        if (signupClosed
                && (Activity.STATE_OPEN.equals(act.state)
                || Activity.STATE_FULL.equals(act.state))) {
            act.state = (act.actEnd > 0 && now <= act.actEnd)
                    ? Activity.STATE_RUNNING : Activity.STATE_ENDED;
        }
        // 最终兜底：当前时间还在活动时段内，一律「活动中」；
        // 结束时间过了才允许显示「已结束」
        if (act.actStart > 0 && act.actEnd > 0
                && (Activity.STATE_ENDED.equals(act.state)
                || Activity.STATE_UNKNOWN.equals(act.state))
                && now >= act.actStart && now <= act.actEnd) {
            act.state = Activity.STATE_RUNNING;
        }

        act.category = pick(a, "catalog2name", "categoryName", "sourceTypeName", "typeName",
                "activityTypeName", "classifyName");
        act.level = pick(a, "level", "activityLevel", "levelName");
        // 级别字段可能是数字码，优先用 levelText
        String levelText = pick(a, "levelText");
        if (!levelText.isEmpty()) {
            act.level = levelText;
        }
        act.organizer = pick(a, "schoolname", "createUnitName", "organizer", "unitName",
                "publishUnitName", "departmentName");
        act.place = pick(a, "address", "place", "location", "venue");
        act.credit = pickCredit(a);
        act.creditValue = pickCreditValue(a);
        act.joinTip = pick(a, "joinTip", "signUpTip", "tip");

        act.canJoin = "true".equalsIgnoreCase(pick(a, "canJoin"));
        act.canCancel = "true".equalsIgnoreCase(pick(a, "cancel", "joinCanCancel"));
        act.signUpId = pick(a, "signUpId", "signupId");
        act.recorded = "1".equals(pick(a, "recordflag", "recordFlag"));
        act.signedIn = "true".equalsIgnoreCase(pick(a, "signinFlag"))
                || buttonListContains(a, 3);
        // 详情接口在没报名时也会返回 injoin=true，不能信；只看 signUpId
        act.joinedByMe = !act.signUpId.isEmpty() && !"0".equals(act.signUpId)
                && !"null".equalsIgnoreCase(act.signUpId);

        String shareCode = pick(a, "shareCode", "share");
        if (!shareCode.isEmpty()) {
            act.shareUrl = "https://apph5.5idream.net/share/activity?share=" + shareCode;
        }
        return act;
    }

    /**
     * 把详情接口的数据合并回列表条目：列表接口时间只有日期没有时分，
     * 详情接口才有精确时间和名额，取到后覆盖（0/-2 表示详情也没给，保留原值）。
     */
    public static void mergeInto(Activity base, JSONObject detail) {
        Activity d = normalize(detail);
        // 详情 JSON 是列表字段的超集，整体替换：列表缓存落盘后，
        // 下次冷启动直接带精确时间和学分，倒计时秒出
        base.rawJson = detail.toString();
        if (d.signStart > 0 && (d.signStartPrecise || base.signStart <= 0)) {
            base.signStart = d.signStart;
            base.signStartPrecise = d.signStartPrecise;
        }
        if (d.signEnd > 0) {
            base.signEnd = d.signEnd;
        }
        if (d.actStart > 0) {
            base.actStart = d.actStart;
        }
        if (d.actEnd > 0) {
            base.actEnd = d.actEnd;
        }
        if (d.quota > -2) {
            base.quota = d.quota;
            base.joined = d.joined > 0 ? d.joined : base.joined;
            base.capacity = d.capacity;
        }
        if (!d.category.isEmpty()) {
            base.category = d.category;
        }
        if (!d.level.isEmpty()) {
            base.level = d.level;
        }
        if (!d.organizer.isEmpty()) {
            base.organizer = d.organizer;
        }
        if (!d.place.isEmpty()) {
            base.place = d.place;
        }
        if (!d.credit.isEmpty()) {
            base.credit = d.credit;
        }
        if (d.creditValue > base.creditValue) {
            base.creditValue = d.creditValue;
        }
        if (!d.joinTip.isEmpty()) {
            base.joinTip = d.joinTip;
        }
        base.canJoin = d.canJoin;
        base.recorded = d.recorded || base.recorded;
        base.signedIn = d.signedIn || base.signedIn;
        if (base.statusRaw < 0 && d.statusRaw >= 0) {
            base.statusRaw = d.statusRaw;
        }
        if (Activity.STATE_UNKNOWN.equals(base.state)
                && !Activity.STATE_UNKNOWN.equals(d.state)) {
            base.state = d.state;
        }
    }

    /** 在任意嵌套响应里找「看起来像活动数组」的 list。 */
    public static JSONArray findList(Object obj, int depth) {
        if (depth > 4 || obj == null) {
            return null;
        }
        if (obj instanceof JSONArray) {
            JSONArray arr = (JSONArray) obj;
            if (arr.length() > 0 && arr.opt(0) instanceof JSONObject) {
                JSONObject first = arr.optJSONObject(0);
                if (first != null && (first.has("activityName") || first.has("activityId")
                        || first.has("name") || first.has("title") || first.has("id"))) {
                    return arr;
                }
            }
            return null;
        }
        if (obj instanceof JSONObject) {
            JSONObject o = (JSONObject) obj;
            String[] containers = {"list", "records", "rows", "content", "data",
                    "activities", "items"};
            for (String key : containers) {
                Object v = o.opt(key);
                if (v instanceof JSONArray) {
                    JSONArray found = findList(v, depth + 1);
                    if (found != null) {
                        return found;
                    }
                }
            }
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                Object v = o.opt(keys.next());
                if (v instanceof JSONObject || v instanceof JSONArray) {
                    JSONArray found = findList(v, depth + 1);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    public static List<Activity> normalizeList(JSONArray arr) {
        List<Activity> out = new ArrayList<>();
        if (arr == null) {
            return out;
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item != null) {
                out.add(normalize(item));
            }
        }
        return out;
    }

    /** buttonList 是数字码数组（如 [1,2,3]），判断是否含某个码。 */
    private static boolean buttonListContains(JSONObject a, int code) {
        JSONArray arr = a.optJSONArray("buttonList");
        if (arr == null) {
            return false;
        }
        for (int i = 0; i < arr.length(); i++) {
            if (arr.optInt(i, -1) == code) {
                return true;
            }
        }
        return false;
    }

    /**
     * 活动学分/积分：优先 specialList 分档学分（如 初赛1分/700人、决赛2分/100人），
     * 其次列表的 maxScore（如「2学分」），最后 score 等字段（0 视为无）。
     */
    public static String pickCredit(JSONObject a) {
        JSONArray special = a.optJSONArray("specialList");
        if (special != null && special.length() > 0) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < special.length(); i++) {
                JSONObject s = special.optJSONObject(i);
                if (s == null) {
                    continue;
                }
                String unit = fmtNum(pick(s, "unitcount"));
                String name = pick(s, "name", "accountTypeName");
                String max = pick(s, "maxprovidecount");
                if (unit.isEmpty() && name.isEmpty()) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append("；");
                }
                sb.append(unit).append(" ").append(name);
                if (!max.isEmpty() && !"0".equals(max)) {
                    sb.append("(限").append(max).append("人)");
                }
            }
            if (sb.length() > 0) {
                return sb.toString();
            }
        }
        String maxScore = pick(a, "maxScore");
        if (!maxScore.isEmpty()) {
            return maxScore;
        }
        String sc = pick(a, "credit", "score", "creditScore", "integral");
        if (!sc.isEmpty() && !"0".equals(sc) && !"0.0".equals(sc)) {
            return sc;
        }
        return "";
    }

    /**
     * 结构化最高学分值：specialList 各项 unitcount（学分值，不是 maxprovidecount 人数），
     * 其次 maxScore / score 等数值字段。统计用这个，别用展示文案反推。
     */
    public static double pickCreditValue(JSONObject a) {
        double best = 0;
        JSONArray special = a.optJSONArray("specialList");
        if (special != null) {
            for (int i = 0; i < special.length(); i++) {
                JSONObject s = special.optJSONObject(i);
                if (s != null) {
                    best = Math.max(best, toDouble(pick(s, "unitcount")));
                }
            }
        }
        if (best <= 0) {
            best = toDouble(pick(a, "maxScore"));
        }
        if (best <= 0) {
            best = toDouble(pick(a, "credit", "score", "creditScore", "integral"));
        }
        return best;
    }

    private static double toDouble(String v) {
        try {
            return v == null || v.isEmpty() ? 0 : Double.parseDouble(v.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** "1.00" -> "1"，"31.6" -> "31.6"，非数字原样返回。 */
    public static String fmtNum(String v) {
        if (v == null || v.isEmpty()) {
            return "";
        }
        try {
            double d = Double.parseDouble(v);
            if (d == Math.rint(d)) {
                return String.valueOf((long) d);
            }
            return String.valueOf(d);
        } catch (NumberFormatException e) {
            return v;
        }
    }

    /** 按候选名取第一个非空值（大小写不敏感）。 */
    public static String pick(JSONObject obj, String... names) {
        if (obj == null) {
            return "";
        }
        for (String name : names) {
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (key.equalsIgnoreCase(name)) {
                    Object v = obj.opt(key);
                    if (v != null && !JSONObject.NULL.equals(v)) {
                        String s = String.valueOf(v).trim();
                        if (!s.isEmpty() && !"null".equalsIgnoreCase(s)) {
                            return s;
                        }
                    }
                }
            }
        }
        return "";
    }

    private static String nonEmpty(String s, String fallback) {
        return s.isEmpty() ? fallback : s;
    }

    private static int toInt(String v, int defaultValue) {
        if (v.isEmpty() || "不限".equals(v) || "null".equalsIgnoreCase(v)) {
            return defaultValue;
        }
        try {
            return (int) Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /** 原始时间串是否含时分（HH:mm）；纯数字时间戳天然精确。 */
    private static boolean isPreciseTime(String v) {
        if (v == null || v.isEmpty()) {
            return false;
        }
        return v.matches("\\d{10}|\\d{13}")
                || Pattern.compile("\\d{1,2}:\\d{2}").matcher(v).find();
    }

    /** 时间戳可能是 13 位毫秒 / 10 位秒 / 日期字符串（含点分日期与「至」区间串）。 */
    private static long parseTime(String v) {
        return parseTime(v, false);
    }

    /**
     * 解析时间。区间串（如 "2026.12.13 08:00 至 2026.12.21 21:00"）
     * last=false 取第一个日期，last=true 取最后一个日期。
     */
    private static long parseTime(String v, boolean last) {
        if (v == null || v.isEmpty() || "0".equals(v)) {
            return 0;
        }
        if (v.matches("\\d{13}")) {
            return Long.parseLong(v);
        }
        if (v.matches("\\d{10}")) {
            return Long.parseLong(v) * 1000L;
        }
        String text = v.replace("T", " ").trim();
        Matcher m = DATE_TOKEN.matcher(text);
        List<String> tokens = new ArrayList<>();
        while (m.find()) {
            tokens.add(m.group().replace('.', '-').replace('/', '-'));
        }
        if (tokens.isEmpty()) {
            return 0;
        }
        String chosen = last ? tokens.get(tokens.size() - 1) : tokens.get(0);
        String[] patterns = {"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd"};
        for (String p : patterns) {
            try {
                Date d = new SimpleDateFormat(p, Locale.ROOT).parse(chosen);
                if (d != null) {
                    return d.getTime();
                }
            } catch (Exception ignored) {
                // 换下一个格式
            }
        }
        return 0;
    }

    /** 匹配 "2026-12-13" / "2026.12.13 08:00" / "2026/12/13 08:00:00" 等日期片段。 */
    private static final Pattern DATE_TOKEN = Pattern.compile(
            "\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2}(?:[ T]\\d{1,2}:\\d{2}(?::\\d{2})?)?");
}
