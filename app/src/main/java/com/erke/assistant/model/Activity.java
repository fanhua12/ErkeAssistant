package com.erke.assistant.model;

import com.erke.assistant.R;

import java.util.Calendar;

/** 归一化后的活动。字段名各接口不统一，由 {@link ActivityNormalizer} 容错提取。 */
public class Activity {

    public static final String STATE_SOON = "soon";
    public static final String STATE_OPEN = "open";
    public static final String STATE_FULL = "full";
    public static final String STATE_RUNNING = "running";
    public static final String STATE_ENDED = "ended";
    public static final String STATE_UNKNOWN = "unknown";

    public String aid = "";
    public String name = "(无标题)";
    public String state = STATE_UNKNOWN;
    public int statusRaw = -1;

    /** 剩余名额：>=0 具体数量；-1 不限；-2 未知（详情未取到） */
    public int quota = -2;
    public int joined = 0;
    public int capacity = -1;

    public String category = "";
    public String level = "";
    /** 接口自带的状态文案（如「已结束」「进行中」），状态码不认识时用它兜底 */
    public String statusText = "";
    public String organizer = "";
    public String place = "";
    public String credit = "";
    public String joinTip = "";

    public boolean canJoin;
    public boolean canCancel;
    public boolean joinedByMe;
    /** 已发分（recordflag=1） */
    public boolean recorded;
    /** 已签到（signinFlag=true 或 buttonList 含 3） */
    public boolean signedIn;
    public String signUpId = "";
    public String shareUrl = "";

    /** 毫秒时间戳，0 表示未取到 */
    public long signStart;
    public long signEnd;
    public long actStart;
    public long actEnd;
    /** signStart 是否精确到时分（接口只给日期时为 false，倒计时不可信） */
    public boolean signStartPrecise;

    /** 结构化算出的最高学分值（来自 specialList/score 字段，非文案正则） */
    public double creditValue;

    /** 接口原始 JSON（兜底，保证信息不丢） */
    public String rawJson = "";

    public String stateLabel() {
        switch (state) {
            case STATE_SOON:    return "未开始报名";
            case STATE_OPEN:    return "报名中";
            case STATE_FULL:    return "已满员";
            case STATE_RUNNING: return "活动中";
            case STATE_ENDED:   return "已结束";
            default:            return statusText.isEmpty() ? "已结束" : statusText;
        }
    }

    public String quotaText() {
        if (quota == -2) {
            return "—";
        }
        if (quota < 0) {
            return "不限";
        }
        return String.valueOf(quota);
    }

    /** 状态标签对应的颜色资源。 */
    public int stateColorRes() {
        switch (state) {
            case STATE_SOON:    return R.color.state_soon;
            case STATE_OPEN:    return R.color.state_open;
            case STATE_FULL:    return R.color.state_full;
            case STATE_RUNNING: return R.color.state_running;
            default:            return R.color.state_ended;
        }
    }

    /**
     * 是否属于往学年（学年按每年 9 月 1 日切分）。
     * 往学年的已报名活动自动归入「已完成」，不用手动标记。
     */
    public boolean isPastAcademicYear() {
        long ref = actEnd > 0 ? actEnd : actStart;
        if (ref <= 0) {
            return false;
        }
        Calendar cal = Calendar.getInstance();
        int year = cal.get(Calendar.YEAR);
        if (cal.get(Calendar.MONTH) < Calendar.SEPTEMBER) {
            year--;
        }
        cal.clear();
        cal.set(year, Calendar.SEPTEMBER, 1, 0, 0, 0);
        return ref < cal.getTimeInMillis();
    }

    /**
     * 是否允许取消报名：只在报名时间范围内提供。
     * 有截止时间字段时以时间为准（并排除已结束/活动中），
     * 我的活动列表不带截止时间字段，此时只信「报名中/已满员」状态，
     * 避免状态码不认识（如官方文案「已完结」）时误放出取消入口。
     */
    public boolean canCancelNow() {
        if (signEnd > 0) {
            return System.currentTimeMillis() <= signEnd
                    && !STATE_ENDED.equals(state) && !STATE_RUNNING.equals(state);
        }
        return STATE_OPEN.equals(state) || STATE_FULL.equals(state);
    }

    /** 已结束/已完结的活动才显示签到发分状态标签。 */
    public boolean showFinishTag() {
        return STATE_ENDED.equals(state) || STATE_UNKNOWN.equals(state)
                || isPastAcademicYear();
    }

    /** 完成状态标签文案：已发分 > 已签到 > 未签到。 */
    public String finishTag() {
        if (recorded) {
            return "已发分";
        }
        return signedIn ? "已签到" : "未签到";
    }

    /** 完成状态标签颜色。 */
    public int finishTagColorRes() {
        if (recorded) {
            return R.color.state_open;
        }
        return signedIn ? R.color.state_running : R.color.state_ended;
    }
}
