package com.erke.assistant.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.erke.assistant.R;
import com.erke.assistant.db.DbHelper;
import com.erke.assistant.model.Activity;
import com.erke.assistant.model.ActivityNormalizer;
import com.erke.assistant.net.Api;
import com.erke.assistant.net.ApiException;
import com.erke.assistant.net.DmClient;
import com.erke.assistant.util.Async;
import com.erke.assistant.util.Times;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 统计页：本学年二课数据一览——
 * 账户分数、报名/签到/发分情况、分类分布、活动时间冲突检测。
 */
public class StatsFragment extends Fragment {

    private static final int MAX_PAGES = 8;

    private SwipeRefreshLayout swipe;
    private TextView statusView;
    private View scoreCard;
    private TextView scoreView;
    private View overviewCard;
    private TextView overviewView;
    private View categoryCard;
    private TextView categoryView;
    private View conflictCard;
    private TextView conflictView;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_stats, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        statusView = view.findViewById(R.id.stats_status);
        scoreCard = view.findViewById(R.id.stats_card_score);
        scoreView = view.findViewById(R.id.stats_score);
        overviewCard = view.findViewById(R.id.stats_card_overview);
        overviewView = view.findViewById(R.id.stats_overview);
        categoryCard = view.findViewById(R.id.stats_card_category);
        categoryView = view.findViewById(R.id.stats_category);
        conflictCard = view.findViewById(R.id.stats_card_conflict);
        conflictView = view.findViewById(R.id.stats_conflict);
        swipe = view.findViewById(R.id.swipe);
        swipe.setOnRefreshListener(this::load);
        load();
    }

    private void load() {
        if (!isAdded()) {
            return;
        }
        swipe.setRefreshing(true);
        statusView.setVisibility(View.VISIBLE);
        statusView.setText(R.string.stats_loading);
        DmClient client = Api.get(requireContext()).client();
        Async.call(() -> {
            List<Activity> list = new ArrayList<>();
            Set<String> seenIds = new java.util.HashSet<>();
            for (int p = 1; p <= MAX_PAGES; p++) {
                List<Activity> pageList = ActivityNormalizer.normalizeList(
                        ActivityNormalizer.findList(client.mineList(p), 0));
                if (pageList.isEmpty()) {
                    break;
                }
                int added = 0;
                for (Activity a : pageList) {
                    if (seenIds.add(a.aid)) {
                        list.add(a);
                        added++;
                    }
                }
                if (added == 0) {
                    break;
                }
            }
            String score = MyActivitiesFragment.fetchScoreText(client);
            return new Object[]{list, score};
        }, (result, error) -> {
            if (!isAdded()) {
                return;
            }
            swipe.setRefreshing(false);
            if (error != null) {
                if (error instanceof ApiException
                        && ((ApiException) error).isAuthExpired()) {
                    ((MainActivity) requireActivity()).onSessionExpired();
                } else {
                    statusView.setText("加载失败：" + error.getMessage());
                    Toast.makeText(requireContext(), error.getMessage(),
                            Toast.LENGTH_LONG).show();
                }
                return;
            }
            @SuppressWarnings("unchecked")
            List<Activity> list = (List<Activity>) result[0];
            render(list, (String) result[1]);
        });
    }

    private void render(List<Activity> list, String score) {
        Set<String> completedIds = DbHelper.get(requireContext()).completedIds();

        // 分数卡
        if (score.isEmpty()) {
            scoreCard.setVisibility(View.GONE);
        } else {
            scoreCard.setVisibility(View.VISIBLE);
            scoreView.setText(score);
        }

        // 本学年概览
        int thisYear = 0;
        int done = 0;
        int recorded = 0;
        int signed = 0;
        int unsigned = 0;
        double creditSum = 0;
        Map<String, Integer> categories = new TreeMap<>();
        List<Activity> timed = new ArrayList<>();
        for (Activity a : list) {
            if (a.isPastAcademicYear() || completedIds.contains(a.aid)) {
                done++;
            }
            if (a.isPastAcademicYear()) {
                continue; // 往学年不计入本学年统计
            }
            thisYear++;
            if (a.recorded) {
                recorded++;
            }
            if (a.signedIn) {
                signed++;
            } else if (Activity.STATE_ENDED.equals(a.state)
                    || (a.actEnd > 0 && a.actEnd <= System.currentTimeMillis())) {
                unsigned++;
            }
            creditSum += parseCredit(a.credit);
            String cat = a.category.isEmpty() ? "未分类" : a.category;
            Integer c = categories.get(cat);
            categories.put(cat, c == null ? 1 : c + 1);
            if (a.actStart > 0 && a.actEnd > 0) {
                timed.add(a);
            }
        }
        statusView.setVisibility(View.GONE);
        overviewCard.setVisibility(View.VISIBLE);
        overviewView.setText(String.format(Locale.CHINA,
                "本学年已报名：%d 个\n已完成：%d 个\n已发分：%d 个\n已签到：%d 个"
                        + "\n已结束未签到：%d 个\n学分合计（约）：%s",
                thisYear, done, recorded, signed, unsigned,
                fmtNum(creditSum)));

        // 分类分布
        if (categories.isEmpty()) {
            categoryCard.setVisibility(View.GONE);
        } else {
            categoryCard.setVisibility(View.VISIBLE);
            StringBuilder sb = new StringBuilder();
            List<Map.Entry<String, Integer>> entries =
                    new ArrayList<>(categories.entrySet());
            entries.sort((x, y) -> y.getValue() - x.getValue());
            for (Map.Entry<String, Integer> e : entries) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(e.getKey()).append("：").append(e.getValue()).append(" 个");
            }
            categoryView.setText(sb);
        }

        // 时间冲突（本学年已报名、活动时间有重叠）
        List<String> conflicts = new ArrayList<>();
        timed.sort((x, y) -> Long.compare(x.actStart, y.actStart));
        for (int i = 0; i < timed.size(); i++) {
            for (int j = i + 1; j < timed.size(); j++) {
                Activity x = timed.get(i);
                Activity y = timed.get(j);
                if (y.actStart >= x.actEnd) {
                    break; // 已按开始时间排序，后面不可能更早
                }
                if (conflicts.size() < 10) {
                    conflicts.add(String.format(Locale.CHINA,
                            "《%s》(%s) × 《%s》(%s)",
                            cut(x.name), Times.range(x.actStart, x.actEnd),
                            cut(y.name), Times.range(y.actStart, y.actEnd)));
                }
            }
        }
        conflictCard.setVisibility(View.VISIBLE);
        if (conflicts.isEmpty()) {
            conflictView.setText(R.string.stats_no_conflict);
        } else {
            StringBuilder sb = new StringBuilder(getString(R.string.stats_conflict_hint));
            for (String c : conflicts) {
                sb.append('\n').append("· ").append(c);
            }
            conflictView.setText(sb);
        }
    }

    /** 「2学分」「1 学分(限700人)；2 学分」→ 取最大数字。 */
    private static double parseCredit(String credit) {
        double best = 0;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d+(?:\\.\\d+)?)").matcher(credit == null ? "" : credit);
        while (m.find()) {
            try {
                best = Math.max(best, Double.parseDouble(m.group(1)));
            } catch (NumberFormatException ignored) {
            }
        }
        return best;
    }

    private static String fmtNum(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v)
                : String.format(Locale.CHINA, "%.1f", v);
    }

    private static String cut(String s) {
        return s.length() > 14 ? s.substring(0, 14) + "…" : s;
    }
}
