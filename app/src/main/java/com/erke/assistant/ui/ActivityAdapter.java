package com.erke.assistant.ui;

import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.erke.assistant.R;
import com.erke.assistant.model.Activity;
import com.erke.assistant.util.Times;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 活动列表适配器：行类型 = 分组标题 / 活动卡片 / 底部「加载更多」。
 * mineMode=true 时每个卡片右侧显示「标为已完成 / 撤销」按钮。
 */
public class ActivityAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_ITEM = 1;
    private static final int TYPE_FOOTER = 2;

    public static final int FOOTER_MORE = 0;
    public static final int FOOTER_LOADING = 1;
    public static final int FOOTER_DONE = 2;

    public interface Listener {
        void onItemClick(Activity activity);

        /** 我的活动-已报名：取消报名（服务器操作）。 */
        void onCancelClick(Activity activity);

        /** 广场-报名中：列表上直接报名。 */
        void onQuickJoin(Activity activity);

        /** 广场-倒计时归零：该活动转为报名中，需要重排分组。 */
        void onCountdownEnd(Activity activity);

        void onLoadMore();
    }

    private final List<Object> rows = new ArrayList<>();
    // 回收时 View 已脱离窗口，必须通过同一个 Handler 取消先前投递的任务。
    private final Handler tickerHandler = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final boolean mineMode;
    private final Set<String> reminderIds = new HashSet<>();
    private String highlight = "";
    private int footerState = FOOTER_MORE;

    public ActivityAdapter(Listener listener, boolean mineMode) {
        this.listener = listener;
        this.mineMode = mineMode;
    }

    /** data 里 String 是分组标题，Activity 是条目。 */
    public void submit(List<Object> data) {
        rows.clear();
        rows.addAll(data);
        notifyDataSetChanged();
    }

    /** 已设置报名提醒的活动 id，列表上显示小铃铛。 */
    public void setReminderIds(Set<String> ids) {
        reminderIds.clear();
        if (ids != null) {
            reminderIds.addAll(ids);
        }
        notifyDataSetChanged();
    }

    /** 搜索关键词：命中的活动名部分高亮。 */
    public void setHighlight(String query) {
        highlight = query == null ? "" : query;
        notifyDataSetChanged();
    }

    public void setFooterState(int state) {
        if (mineMode) {
            return;
        }
        footerState = state;
        notifyItemChanged(rows.size());
    }

    @Override
    public int getItemCount() {
        return rows.size() + (mineMode ? 0 : 1);
    }

    @Override
    public int getItemViewType(int position) {
        if (!mineMode && position == rows.size()) {
            return TYPE_FOOTER;
        }
        return rows.get(position) instanceof String ? TYPE_HEADER : TYPE_ITEM;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        switch (viewType) {
            case TYPE_HEADER:
                return new HeaderVH(inflater.inflate(R.layout.item_header, parent, false));
            case TYPE_FOOTER:
                return new FooterVH(inflater.inflate(R.layout.item_footer, parent, false));
            default:
                return new ItemVH(inflater.inflate(R.layout.item_activity, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof HeaderVH) {
            ((HeaderVH) holder).text.setText((String) rows.get(position));
        } else if (holder instanceof FooterVH) {
            FooterVH footer = (FooterVH) holder;
            switch (footerState) {
                case FOOTER_LOADING:
                    footer.text.setText(R.string.loading);
                    footer.itemView.setOnClickListener(null);
                    break;
                case FOOTER_DONE:
                    footer.text.setText(R.string.no_more);
                    footer.itemView.setOnClickListener(null);
                    break;
                default:
                    footer.text.setText(R.string.load_more);
                    footer.itemView.setOnClickListener(v -> listener.onLoadMore());
            }
        } else {
            ((ItemVH) holder).bind((Activity) rows.get(position));
        }
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewRecycled(holder);
        if (holder instanceof ItemVH) {
            ((ItemVH) holder).stopTicker();
        }
    }

    private class ItemVH extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView chip;
        final TextView tag;
        final View bell;
        final TextView sub1;
        final TextView sub2;
        final TextView sub3;
        final TextView countdown;
        final Button action2;
        private Runnable ticker;

        ItemVH(View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.item_name);
            chip = itemView.findViewById(R.id.item_chip);
            tag = itemView.findViewById(R.id.item_tag);
            bell = itemView.findViewById(R.id.item_bell);
            sub1 = itemView.findViewById(R.id.item_sub1);
            sub2 = itemView.findViewById(R.id.item_sub2);
            sub3 = itemView.findViewById(R.id.item_sub3);
            countdown = itemView.findViewById(R.id.item_countdown);
            action2 = itemView.findViewById(R.id.item_action2);
        }

        void stopTicker() {
            if (ticker != null) {
                tickerHandler.removeCallbacks(ticker);
                ticker = null;
            }
        }

        void bind(Activity a) {
            stopTicker();
            countdown.setVisibility(View.GONE);
            name.setText(highlighted(a.name));
            chip.setText(a.stateLabel());
            bell.setVisibility(!mineMode && reminderIds.contains(a.aid)
                    ? View.VISIBLE : View.GONE);
            if (mineMode && a.showFinishTag()) {
                tag.setVisibility(View.VISIBLE);
                tag.setText(a.finishTag());
                ((GradientDrawable) tag.getBackground()).setColor(
                        ContextCompat.getColor(itemView.getContext(),
                                a.finishTagColorRes()));
            } else {
                tag.setVisibility(View.GONE);
            }
            GradientDrawable bg = (GradientDrawable) chip.getBackground();
            bg.setColor(ContextCompat.getColor(itemView.getContext(), a.stateColorRes()));

            sub1.setText(joinNonEmpty(" · ", a.organizer, a.category, a.level, a.credit));
            sub1.setVisibility(sub1.getText().length() == 0 ? View.GONE : View.VISIBLE);
            String timeLine;
            if (a.signStart > 0 || a.signEnd > 0) {
                timeLine = "报名：" + Times.range(a.signStart, a.signEnd);
            } else if (a.actStart > 0 || a.actEnd > 0) {
                timeLine = "活动：" + Times.range(a.actStart, a.actEnd);
            } else {
                timeLine = "";
            }
            sub2.setText(timeLine);
            sub2.setVisibility(timeLine.isEmpty() ? View.GONE : View.VISIBLE);
            sub3.setText(quotaLine(a));
            sub3.setVisibility(sub3.getText().length() == 0 ? View.GONE : View.VISIBLE);

            if (mineMode) {
                boolean auto = a.isPastAcademicYear();
                // 已结束（状态已结束或已过活动结束时间）不再提供取消报名
                boolean timeEnded = a.actEnd > 0
                        && a.actEnd <= System.currentTimeMillis();
                boolean canCancel = !auto && !a.signUpId.isEmpty()
                        && !Activity.STATE_ENDED.equals(a.state) && !timeEnded;
                action2.setVisibility(canCancel ? View.VISIBLE : View.GONE);
                action2.setText(R.string.btn_cancel_signup);
                action2.setOnClickListener(canCancel
                        ? v -> listener.onCancelClick(a) : null);
                if (canCancel) {
                    tintButton(R.color.state_full);
                }
            } else {
                bindPlazaAction(a);
            }
            itemView.setOnClickListener(v -> listener.onItemClick(a));
        }

        /** 广场卡片按钮：未开始=倒计时（灰），报名中=立即报名（绿），已满=灰，结束=隐藏。 */
        void bindPlazaAction(Activity a) {
            // 复用卡片必须先清掉上一个活动留下的点击事件
            action2.setOnClickListener(null);
            switch (a.state) {
                case Activity.STATE_SOON: {
                    if (a.signStart > 0 && a.signStartPrecise) {
                        // 固定尺寸和行高的 TextView：换秒只重绘文字，不触发布局。
                        action2.setVisibility(View.GONE);
                        startTicker(a);
                    } else {
                        action2.setVisibility(View.VISIBLE);
                        action2.setText(R.string.waiting_open);
                        tintButton(R.color.state_ended);
                    }
                    break;
                }
                case Activity.STATE_OPEN: {
                    action2.setVisibility(View.VISIBLE);
                    action2.setText(R.string.btn_join_now);
                    action2.setOnClickListener(v -> listener.onQuickJoin(a));
                    tintButton(R.color.state_open);
                    break;
                }
                case Activity.STATE_FULL: {
                    action2.setVisibility(View.VISIBLE);
                    action2.setText(R.string.state_full);
                    action2.setOnClickListener(null);
                    tintButton(R.color.state_ended);
                    break;
                }
                default:
                    action2.setVisibility(View.GONE);
                    action2.setOnClickListener(null);
            }
        }

        private void tintButton(int colorRes) {
            action2.setBackgroundTintList(ContextCompat.getColorStateList(
                    itemView.getContext(), colorRes));
            action2.setTextColor(0xFFFFFFFF);
        }

        /** 每秒刷新倒计时；归零后按钮变「立即报名」并通知重排分组。 */
        private void startTicker(final Activity a) {
            countdown.setVisibility(View.VISIBLE);
            ((GradientDrawable) countdown.getBackground()).setColor(
                    ContextCompat.getColor(itemView.getContext(), R.color.state_ended));
            ticker = new Runnable() {
                private String last = "";

                @Override
                public void run() {
                    // 已被新绑定取代的任务不能再写入复用后的卡片。
                    if (ticker != this) {
                        return;
                    }
                    long remain = a.signStart - System.currentTimeMillis();
                    if (remain <= 0) {
                        stopTicker();
                        a.state = Activity.STATE_OPEN;
                        a.statusRaw = 3;
                        countdown.setVisibility(View.GONE);
                        action2.setVisibility(View.VISIBLE);
                        action2.setText(R.string.btn_join_now);
                        action2.setOnClickListener(v -> listener.onQuickJoin(a));
                        tintButton(R.color.state_open);
                        // 首次绑定时也可能已经到点，列表重排必须等本次布局结束。
                        itemView.post(() -> listener.onCountdownEnd(a));
                        return;
                    }
                    String text = countdownText(remain);
                    if (!text.equals(last)) {
                        last = text;
                        countdown.setText(text);
                    }
                    // 对齐整秒边界，避免逐行的执行耗时累积成不同步的跳秒。
                    tickerHandler.postDelayed(this, nextTickDelay(System.currentTimeMillis()));
                }
            };
            ticker.run();
        }

        private static String countdownText(long remain) {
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

        private static long nextTickDelay(long now) {
            return 1000L - Math.floorMod(now, 1000L);
        }

        /** 命中搜索词的活动名加黄色底纹高亮。 */
        private CharSequence highlighted(String text) {
            if (highlight.isEmpty()) {
                return text;
            }
            String lower = text.toLowerCase(Locale.CHINA);
            String q = highlight.toLowerCase(Locale.CHINA);
            int idx = lower.indexOf(q);
            if (idx < 0) {
                return text;
            }
            SpannableString sp = new SpannableString(text);
            while (idx >= 0) {
                sp.setSpan(new BackgroundColorSpan(0x80FFD54F),
                        idx, idx + q.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                idx = lower.indexOf(q, idx + q.length());
            }
            return sp;
        }
    }

    private static String quotaLine(Activity a) {
        StringBuilder sb = new StringBuilder();
        if (a.joined > 0) {
            sb.append("已报 ").append(a.joined).append(" 人");
        }
        if (a.capacity > 0) {
            appendSep(sb).append("容量 ").append(a.capacity).append(" 人");
        } else if (a.quota == -1) {
            appendSep(sb).append("名额不限");
        }
        if (a.quota >= 0) {
            appendSep(sb).append("剩余 ").append(a.quota).append(" 个");
        }
        return sb.toString();
    }

    private static StringBuilder appendSep(StringBuilder sb) {
        if (sb.length() > 0) {
            sb.append(" · ");
        }
        return sb;
    }

    private static String joinNonEmpty(String sep, String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append(sep);
                }
                sb.append(p);
            }
        }
        return sb.toString();
    }

    static class HeaderVH extends RecyclerView.ViewHolder {
        final TextView text;

        HeaderVH(View itemView) {
            super(itemView);
            text = itemView.findViewById(R.id.header_text);
        }
    }

    static class FooterVH extends RecyclerView.ViewHolder {
        final TextView text;

        FooterVH(View itemView) {
            super(itemView);
            text = itemView.findViewById(R.id.footer_text);
        }
    }
}
