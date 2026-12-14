package com.erke.assistant.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Html;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.erke.assistant.R;
import com.erke.assistant.db.DbHelper;
import com.erke.assistant.model.Activity;
import com.erke.assistant.model.ActivityNormalizer;
import com.erke.assistant.net.Api;
import com.erke.assistant.net.ApiException;
import com.erke.assistant.net.DmClient;
import com.erke.assistant.reminder.ReminderScheduler;
import com.erke.assistant.util.Async;
import com.erke.assistant.util.Times;
import com.google.android.material.appbar.MaterialToolbar;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 活动详情：字段与官方 App 对齐，全部字段按候选名容错提取；
 * 取不到的字段不显示，另有「原始数据」展示接口完整 JSON，保证信息不丢。
 * 支持：设置报名提醒（一次性）、立即报名、取消报名。
 */
public class ActivityDetailActivity extends AppCompatActivity {

    public static final String EXTRA_ACTIVITY_ID = "activity_id";
    public static final String EXTRA_ACTIVITY_NAME = "activity_name";
    public static final String EXTRA_AUTO_SIGNUP = "auto_signup";

    private static final int[] LEAD_OPTIONS = {1, 3, 5, 10, 15, 30};

    private String activityId;
    private boolean autoSignup;
    private boolean autoSignupConsumed = false;

    private Activity activity;
    private JSONObject signupInfo;
    private DbHelper db;
    private MaterialToolbar toolbar;

    private TextView titleView;
    private TextView chipView;
    private LinearLayout rowsContainer;
    private TextView descTitle;
    private TextView descView;
    private Button remindButton;
    private Button signupButton;
    private Button markButton;

    public static void open(Context context, String activityId, String name) {
        Intent i = new Intent(context, ActivityDetailActivity.class);
        i.putExtra(EXTRA_ACTIVITY_ID, activityId);
        i.putExtra(EXTRA_ACTIVITY_NAME, name);
        context.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);
        activityId = getIntent().getStringExtra(EXTRA_ACTIVITY_ID);
        String name = getIntent().getStringExtra(EXTRA_ACTIVITY_NAME);
        autoSignup = getIntent().getBooleanExtra(EXTRA_AUTO_SIGNUP, false);
        db = DbHelper.get(this);

        toolbar = findViewById(R.id.detail_toolbar);
        toolbar.setTitle(R.string.detail_title);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.inflateMenu(R.menu.menu_detail);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_favorite && activity != null) {
                ActivityAdapter.toggleFavorite(this, activity);
                updateButtons();
                return true;
            }
            return false;
        });

        titleView = findViewById(R.id.detail_title);
        chipView = findViewById(R.id.detail_chip);
        countdownView = findViewById(R.id.detail_countdown);
        rowsContainer = findViewById(R.id.detail_rows);
        descTitle = findViewById(R.id.detail_desc_title);
        descView = findViewById(R.id.detail_desc);
        remindButton = findViewById(R.id.btn_remind);
        signupButton = findViewById(R.id.btn_signup);
        markButton = findViewById(R.id.btn_mark);

        // 先展示本地缓存（秒开），再联网拉最新数据
        String cached = db.cachedActivity(activityId);
        if (cached != null) {
            try {
                render(ActivityNormalizer.normalize(new JSONObject(cached)));
            } catch (Exception ignored) {
                // 缓存损坏就等网络数据
            }
        }
        loadDetail();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从系统设置（精确闹钟权限）返回后刷新按钮状态
        if (activity != null) {
            updateButtons();
            startTickerIfNeeded();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        tickHandler.removeCallbacks(ticker);
    }

    // ---------------- 开抢倒计时 ----------------

    private TextView countdownView;
    private final android.os.Handler tickHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (activity == null || activity.signStart <= 0) {
                return;
            }
            long remain = activity.signStart - System.currentTimeMillis();
            if (remain <= 0) {
                countdownView.setVisibility(View.GONE);
                activity.state = Activity.STATE_OPEN;
                activity.statusRaw = 3;
                chipView.setText(activity.stateLabel());
                ((GradientDrawable) chipView.getBackground()).setColor(
                        ContextCompat.getColor(ActivityDetailActivity.this,
                                activity.stateColorRes()));
                updateButtons();
                Toast.makeText(ActivityDetailActivity.this,
                        R.string.countdown_opened, Toast.LENGTH_LONG).show();
                return;
            }
            countdownView.setText(getString(R.string.countdown_prefix)
                    + formatRemain(remain));
            tickHandler.postDelayed(this, 1000);
        }
    };

    /** 未开始报名且有精确时间才走秒；只有日期时给静态提示。 */
    private void startTickerIfNeeded() {
        tickHandler.removeCallbacks(ticker);
        if (activity == null || !Activity.STATE_SOON.equals(activity.state)
                || activity.signStart <= 0) {
            countdownView.setVisibility(View.GONE);
            return;
        }
        long remain = activity.signStart - System.currentTimeMillis();
        if (remain <= 0) {
            countdownView.setVisibility(View.GONE);
            return;
        }
        countdownView.setVisibility(View.VISIBLE);
        if (activity.signStartPrecise) {
            ticker.run();
        } else {
            countdownView.setText("预计 " + Times.fmtFull(activity.signStart)
                    + " 开始报名");
        }
    }

    private static String formatRemain(long remain) {
        long sec = (remain + 999) / 1000;
        long d = sec / 86400;
        long h = sec % 86400 / 3600;
        long m = sec % 3600 / 60;
        long s = sec % 60;
        if (d > 0) {
            return String.format(Locale.CHINA, "%d天%02d:%02d:%02d", d, h, m, s);
        }
        return String.format(Locale.CHINA, "%02d:%02d:%02d", h, m, s);
    }

    private void loadDetail() {
        DmClient client = Api.get(this).client();
        Async.call(() -> client.detail(activityId), (data, error) -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (error != null) {
                if (error instanceof ApiException
                        && ((ApiException) error).isAuthExpired()) {
                    handleSessionExpired();
                    return;
                }
                if (activity == null) {
                    Toast.makeText(this, "详情加载失败：" + error.getMessage(),
                            Toast.LENGTH_LONG).show();
                }
                return;
            }
            db.cacheActivity(activityId, data.toString());
            render(ActivityNormalizer.normalize(data));
            loadSignupInfo();
        });
    }

    private void loadSignupInfo() {
        DmClient client = Api.get(this).client();
        Async.call(() -> client.signupInfo(activityId), (info, error) -> {
            if (isFinishing() || isDestroyed() || error != null) {
                return;
            }
            signupInfo = info;
            maybeAutoSignup();
        });
    }

    private void render(Activity a) {
        activity = a;
        titleView.setText(a.name);
        chipView.setText(a.stateLabel());
        int stateColor = ContextCompat.getColor(this, a.stateColorRes());
        ((GradientDrawable) chipView.getBackground()).setColor(ColorUtils.blendARGB(
                ContextCompat.getColor(this, R.color.card), stateColor, 0.10f));
        chipView.setTextColor(stateColor);

        rowsContainer.removeAllViews();
        addRow(getString(R.string.label_state), a.stateLabel());
        addRow(getString(R.string.label_category), a.category);
        addRow(getString(R.string.label_level), a.level);
        addRow(getString(R.string.label_organizer), a.organizer);
        addRow(getString(R.string.label_place), a.place);
        addRow(getString(R.string.label_credit), a.credit);
        addRow(getString(R.string.label_sign_time),
                Times.rangeFull(a.signStart, a.signEnd));
        addRow(getString(R.string.label_act_time),
                Times.rangeFull(a.actStart, a.actEnd));
        addRow(getString(R.string.label_quota), quotaLine(a));
        addRow(getString(R.string.label_jointip), a.joinTip);
        addRow(getString(R.string.label_share), a.shareUrl);

        // 活动简介：字段名不统一，多候选提取，可能带 HTML
        String desc = "";
        try {
            desc = ActivityNormalizer.pick(new JSONObject(a.rawJson),
                    "activityDesc", "activityIntroduction", "introduction",
                    "description", "activityContent", "content", "desc", "detail");
        } catch (Exception ignored) {
        }
        boolean hasDesc = !desc.isEmpty();
        descTitle.setVisibility(hasDesc ? View.VISIBLE : View.GONE);
        descView.setVisibility(hasDesc ? View.VISIBLE : View.GONE);
        if (hasDesc) {
            descView.setText(Html.fromHtml(desc, Html.FROM_HTML_MODE_COMPACT));
        }

        updateButtons();
        startTickerIfNeeded();
        maybeAutoSignup();
    }

    private void updateButtons() {
        if (activity == null) {
            return;
        }
        long now = System.currentTimeMillis();

        boolean remindable = activity.signStart > now && !activity.joinedByMe;
        remindButton.setVisibility(remindable ? View.VISIBLE : View.GONE);
        if (remindable) {
            boolean has = db.hasReminder(activityId);
            remindButton.setText(has ? R.string.btn_cancel_remind : R.string.btn_remind);
            remindButton.setOnClickListener(v -> {
                if (db.hasReminder(activityId)) {
                    cancelReminder();
                } else {
                    pickLeadTime();
                }
            });
        }

        boolean open = Activity.STATE_OPEN.equals(activity.state);
        // 报名截止后就不能再取消（服务器规则：活动不在报名中不能取消）
        if (activity.joinedByMe && activity.canCancelNow()) {
            // 已报名：同一个按钮变「报名中」，再点走取消报名流程
            signupButton.setVisibility(View.VISIBLE);
            signupButton.setText(R.string.btn_signed_state);
            signupButton.setOnClickListener(v -> confirmCancelSignup());
        } else if (open) {
            signupButton.setVisibility(View.VISIBLE);
            signupButton.setText(R.string.btn_start_signup);
            signupButton.setOnClickListener(v -> confirmSignup());
        } else {
            signupButton.setVisibility(View.GONE);
        }

        // 标为已完成 / 撤销：只对本机已报名的活动提供，纯本地标记
        boolean markable = activity.joinedByMe;
        markButton.setVisibility(markable ? View.VISIBLE : View.GONE);
        if (markable) {
            boolean done = db.isCompleted(activityId);
            markButton.setText(done ? R.string.undo_completed
                    : R.string.mark_completed);
            markButton.setOnClickListener(v -> {
                if (db.isCompleted(activityId)) {
                    db.unmarkCompleted(activityId);
                    Toast.makeText(this, R.string.undo_tip, Toast.LENGTH_SHORT).show();
                } else {
                    db.markCompleted(activityId, activity.name);
                    Toast.makeText(this, R.string.mark_tip, Toast.LENGTH_SHORT).show();
                }
                updateButtons();
            });
        }

        // 工具栏星标：已收藏点亮为星标色，未收藏跟随文字色
        MenuItem favItem = toolbar.getMenu().findItem(R.id.action_favorite);
        if (favItem != null && favItem.getIcon() != null) {
            boolean fav = db.isFavorite(activityId);
            favItem.setTitle(fav ? R.string.fav_remove_action
                    : R.string.fav_add_action);
            favItem.getIcon().setTint(ContextCompat.getColor(this,
                    fav ? R.color.star : R.color.text_main));
        }
    }

    // ---------------- 提醒 ----------------

    private void pickLeadTime() {
        String[] items = new String[LEAD_OPTIONS.length];
        for (int i = 0; i < LEAD_OPTIONS.length; i++) {
            items[i] = "提前 " + LEAD_OPTIONS[i] + " 分钟";
        }
        final int[] choice = {2}; // 默认提前 5 分钟
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.reminder_dialog_title)
                .setSingleChoiceItems(items, choice[0], (d, which) -> choice[0] = which)
                .setPositiveButton(android.R.string.ok, (d, w) ->
                        setReminder(LEAD_OPTIONS[choice[0]]))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void setReminder(int leadMinutes) {
        if (!androidx.core.app.NotificationManagerCompat.from(this)
                .areNotificationsEnabled()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.btn_remind)
                    .setMessage(R.string.reminder_need_notify)
                    .setPositiveButton(R.string.btn_go_settings, (d, w) -> {
                        Intent i = new Intent(
                                Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                        startActivity(i);
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        if (!ReminderScheduler.canScheduleExact(this)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.btn_remind)
                    .setMessage(R.string.reminder_need_permission)
                    .setPositiveButton(R.string.btn_go_settings, (d, w) ->
                            startActivity(new Intent(
                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        String err = ReminderScheduler.schedule(this, activityId, activity.name,
                activity.signStart, leadMinutes);
        if (err == null) {
            Toast.makeText(this, String.format(Locale.CHINA,
                    getString(R.string.reminder_set), leadMinutes),
                    Toast.LENGTH_LONG).show();
            updateButtons();
        } else {
            Toast.makeText(this, err, Toast.LENGTH_LONG).show();
        }
    }

    private void cancelReminder() {
        ReminderScheduler.cancel(this, activityId);
        Toast.makeText(this, R.string.reminder_cancelled, Toast.LENGTH_SHORT).show();
        updateButtons();
    }

    // ---------------- 报名 / 取消报名 ----------------

    private void confirmSignup() {
        if (needsForm()) {
            new MaterialAlertDialogBuilder(this)
                    .setMessage(R.string.signup_need_form)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.confirm_signup_title)
                .setMessage(getString(R.string.confirm_signup_message)
                        + "\n" + activity.name)
                .setPositiveButton(R.string.btn_signup, (d, w) -> doSignup())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** 报名需要填额外表单或验证码时，客户端无法代填，引导去官方 App。 */
    private boolean needsForm() {
        if (signupInfo == null) {
            return false;
        }
        JSONArray fields = signupInfo.optJSONArray("formFieldList");
        if (fields == null) {
            fields = signupInfo.optJSONArray("fieldList");
        }
        if (fields != null && fields.length() > 0) {
            return true;
        }
        String captcha = ActivityNormalizer.pick(signupInfo,
                "needCaptcha", "captcha", "verifyCode");
        return "true".equalsIgnoreCase(captcha) || "1".equals(captcha);
    }

    private void doSignup() {
        signupButton.setEnabled(false);
        DmClient client = Api.get(this).client();
        Async.call(() -> client.submit(activityId, "[]", ""), (data, error) -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            signupButton.setEnabled(true);
            if (error != null) {
                Toast.makeText(this, "报名失败：" + error.getMessage(),
                        Toast.LENGTH_LONG).show();
                return;
            }
            Toast.makeText(this, R.string.signup_success, Toast.LENGTH_LONG).show();
            loadDetail();
        });
    }

    private void confirmCancelSignup() {
        new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Erke_DestructiveDialog)
                .setIcon(R.drawable.ic_dialog_warning)
                .setTitle(R.string.confirm_cancel_title)
                .setMessage(R.string.confirm_cancel_message)
                .setPositiveButton(R.string.visual_confirm_cancel, (d, w) -> {
                    DmClient client = Api.get(this).client();
                    String signUpId = activity.signUpId;
                    Async.call(() -> client.cancel(signUpId), (data, error) -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        if (error != null) {
                            Toast.makeText(this, "取消失败：" + error.getMessage(),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        Toast.makeText(this, R.string.cancel_signup_success,
                                Toast.LENGTH_SHORT).show();
                        loadDetail();
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** 通知「立即报名」进来时：数据就绪后自动弹报名确认框（仍需手动确认）。 */
    private void maybeAutoSignup() {
        if (!autoSignup || autoSignupConsumed || activity == null) {
            return;
        }
        if (Activity.STATE_OPEN.equals(activity.state) && !activity.joinedByMe) {
            autoSignupConsumed = true;
            confirmSignup();
        }
    }

    // ---------------- 工具 ----------------

    private void addRow(String label, String value) {
        if (value == null || value.trim().isEmpty() || "—".equals(value.trim())) {
            return;
        }
        View row = getLayoutInflater().inflate(R.layout.detail_row, rowsContainer, false);
        ((TextView) row.findViewById(R.id.detail_label)).setText(label);
        TextView valueView = row.findViewById(R.id.detail_value);
        valueView.setText(value.trim());
        linkifyQq(valueView);
        if (getString(R.string.label_share).equals(label)) {
            makeCopyLink(valueView, value.trim());
            // 行内 TextView 是可选中状态，会拦截 span 点击——整行直接可点最稳
            final String link = value.trim();
            row.setOnClickListener(v -> copyToClipboard(link, R.string.copied_link));
        }
        rowsContainer.addView(row);
    }

    private void copyToClipboard(String text, int toastRes) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        cm.setPrimaryClip(new ClipData("复制", new String[]{"text/plain"},
                new ClipData.Item(text)));
        Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show();
    }

    /** 整行可点：复制活动分享链接。 */
    private void makeCopyLink(TextView tv, final String text) {
        SpannableString sp = new SpannableString(tv.getText());
        sp.setSpan(new ClickableSpan() {
            @Override
            public void onClick(View widget) {
                ClipboardManager cm = (ClipboardManager)
                        getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("活动链接", text));
                Toast.makeText(ActivityDetailActivity.this,
                        R.string.copied_link, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void updateDrawState(TextPaint ds) {
                ds.setColor(ContextCompat.getColor(
                        ActivityDetailActivity.this, R.color.accent));
                ds.setUnderlineText(true);
            }
        }, 0, sp.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setTextIsSelectable(false);
        tv.setText(sp);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
    }

    /** 匹配「qq / 群」后面的 5-12 位群号，点按复制到剪贴板。 */
    private static final Pattern QQ_GROUP =
            Pattern.compile("(?i)(?:qq|群)[^\\d]{0,6}(\\d{5,12})");

    private void linkifyQq(TextView tv) {
        CharSequence text = tv.getText();
        Matcher m = QQ_GROUP.matcher(text);
        SpannableString sp = new SpannableString(text);
        boolean any = false;
        while (m.find()) {
            any = true;
            final String num = m.group(1);
            sp.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View widget) {
                    ClipboardManager cm = (ClipboardManager)
                            getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("QQ群号", num));
                    Toast.makeText(ActivityDetailActivity.this,
                            "已复制QQ群号：" + num, Toast.LENGTH_SHORT).show();
                }

                @Override
                public void updateDrawState(TextPaint ds) {
                    ds.setColor(ContextCompat.getColor(
                            ActivityDetailActivity.this, R.color.accent));
                    ds.setUnderlineText(true);
                }
            }, m.start(1), m.end(1), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (any) {
            // 文本可选中会和点击 span 冲突，含群号的行改为链接点击模式
            tv.setTextIsSelectable(false);
            tv.setText(sp);
            tv.setMovementMethod(LinkMovementMethod.getInstance());
        }
    }

    private static String quotaLine(Activity a) {
        StringBuilder sb = new StringBuilder();
        if (a.joined > 0) {
            sb.append("已报名 ").append(a.joined).append(" 人");
        }
        if (a.capacity > 0) {
            appendSep(sb).append("容量 ").append(a.capacity).append(" 人");
        } else if (a.quota == -1) {
            appendSep(sb).append("名额不限");
        }
        if (a.quota >= 0) {
            appendSep(sb).append("剩余 ").append(a.quota).append(" 个");
        }
        return sb.length() == 0 ? "" : sb.toString();
    }

    private static StringBuilder appendSep(StringBuilder sb) {
        if (sb.length() > 0) {
            sb.append(" · ");
        }
        return sb;
    }

    private void handleSessionExpired() {
        Api.get(this).logout();
        Toast.makeText(this, R.string.session_expired, Toast.LENGTH_LONG).show();
        Intent i = new Intent(this, LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }
}
