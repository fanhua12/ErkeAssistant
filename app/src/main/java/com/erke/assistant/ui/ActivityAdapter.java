package com.erke.assistant.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.widget.Toast;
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
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import com.erke.assistant.R;
import com.erke.assistant.db.DbHelper;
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

        /** 长按卡片：收藏 / 取消收藏（纯本地）。 */
        void onItemLongClick(Activity activity);

        void onLoadMore();
    }

    private final List<Object> rows = new ArrayList<>();
    private final Listener listener;
    private final boolean mineMode;
    private final Set<String> reminderIds = new HashSet<>();
    private final Set<String> favoriteIds = new HashSet<>();
    private String highlight = "";
    private int footerState = FOOTER_MORE;
    /** 收藏页签不提供取消报名入口 */
    private boolean showCancel = true;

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

    public void setShowCancel(boolean show) {
        showCancel = show;
    }

    /** 已收藏的活动 id，卡片上显示小星标。 */
    public void setFavoriteIds(Set<String> ids) {
        favoriteIds.clear();
        if (ids != null) {
            favoriteIds.addAll(ids);
        }
        notifyDataSetChanged();
    }

    /** 长按卡片切换收藏（纯本地，不动服务器）；返回切换后是否已收藏。 */
    static boolean toggleFavorite(Context ctx, Activity a) {
        DbHelper db = DbHelper.get(ctx);
        boolean nowFav;
        if (db.isFavorite(a.aid)) {
            db.removeFavorite(a.aid);
            nowFav = false;
            Toast.makeText(ctx, R.string.fav_removed, Toast.LENGTH_SHORT).show();
        } else {
            db.addFavorite(a.aid, a.name, a.rawJson);
            nowFav = true;
            Toast.makeText(ctx, R.string.fav_added, Toast.LENGTH_SHORT).show();
        }
        return nowFav;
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

    private class ItemVH extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView chip;
        final TextView tag;
        final View bell;
        final View star;
        final TextView sub1;
        final TextView sub2;
        final TextView sub3;
        final Button action2;

        ItemVH(View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.item_name);
            chip = itemView.findViewById(R.id.item_chip);
            tag = itemView.findViewById(R.id.item_tag);
            bell = itemView.findViewById(R.id.item_bell);
            star = itemView.findViewById(R.id.item_star);
            sub1 = itemView.findViewById(R.id.item_sub1);
            sub2 = itemView.findViewById(R.id.item_sub2);
            sub3 = itemView.findViewById(R.id.item_sub3);
            action2 = itemView.findViewById(R.id.item_action2);
        }

        void bind(Activity a) {
            name.setText(highlighted(a.name));
            chip.setText(a.stateLabel());
            bell.setVisibility(!mineMode && reminderIds.contains(a.aid)
                    ? View.VISIBLE : View.GONE);
            star.setVisibility(favoriteIds.contains(a.aid)
                    ? View.VISIBLE : View.GONE);
            if (mineMode && a.showFinishTag()) {
                tag.setVisibility(View.VISIBLE);
                tag.setText(a.finishTag());
                int tagColor = ContextCompat.getColor(itemView.getContext(), a.finishTagColorRes());
                ((GradientDrawable) tag.getBackground()).setColor(ColorUtils.blendARGB(
                        ContextCompat.getColor(itemView.getContext(), R.color.card), tagColor, 0.10f));
                tag.setTextColor(tagColor);
            } else {
                tag.setVisibility(View.GONE);
            }
            GradientDrawable bg = (GradientDrawable) chip.getBackground();
            int stateColor = ContextCompat.getColor(itemView.getContext(), a.stateColorRes());
            bg.setColor(ColorUtils.blendARGB(ContextCompat.getColor(
                    itemView.getContext(), R.color.card), stateColor, 0.10f));
            chip.setTextColor(stateColor);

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
                // 只在报名时间范围内提供取消报名（正向判定，状态码不认识也不误放）
                boolean canCancel = showCancel && !auto && !a.signUpId.isEmpty()
                        && a.canCancelNow();
                action2.setVisibility(canCancel ? View.VISIBLE : View.GONE);
                action2.setText(R.string.btn_cancel_signup);
                action2.setOnClickListener(canCancel
                        ? v -> listener.onCancelClick(a) : null);
                if (canCancel) {
                    tintButton(R.color.state_full);
                }
            } else {
                // 广场卡片只展示活动信息，一切操作进详情页进行
                action2.setVisibility(View.GONE);
                action2.setOnClickListener(null);
            }
            itemView.setOnClickListener(v -> listener.onItemClick(a));
            itemView.setOnLongClickListener(v -> {
                listener.onItemLongClick(a);
                return true;
            });
        }

        private void tintButton(int colorRes) {
            int color = ContextCompat.getColor(itemView.getContext(), colorRes);
            int surface = ContextCompat.getColor(itemView.getContext(), R.color.card);
            action2.setBackgroundTintList(ColorStateList.valueOf(
                    ColorUtils.blendARGB(surface, color, 0.08f)));
            action2.setTextColor(color);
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
