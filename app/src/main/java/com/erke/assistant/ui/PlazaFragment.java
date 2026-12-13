package com.erke.assistant.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.erke.assistant.R;
import com.erke.assistant.db.DbHelper;
import com.erke.assistant.model.Activity;
import com.erke.assistant.model.ActivityNormalizer;
import com.erke.assistant.net.Api;
import com.erke.assistant.net.ApiException;
import com.erke.assistant.net.DmClient;
import com.erke.assistant.util.Async;

import androidx.appcompat.app.AlertDialog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 活动广场：全校活动按「未开始报名 / 报名中 / 已结束」三组展示。
 * 下拉刷新拉第 1 页，底部「加载更多」翻页；列表先出缓存再联网（离线秒开）。
 * 「未开始报名」的活动会后台补拉详情拿到精确开抢时间，卡片上显示秒级倒计时，
 * 开抢瞬间按钮自动变为可点的「立即报名」，手动秒抢。
 */
public class PlazaFragment extends Fragment implements ActivityAdapter.Listener {

    /** 一次补拉详情的上限（有 0.5s 节流，太多会拖慢） */
    private static final int ENRICH_LIMIT = 25;

    private SwipeRefreshLayout swipe;
    private TextView emptyView;
    private EditText searchEdit;
    private ActivityAdapter adapter;

    private final List<Activity> all = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private final Set<String> enriched = new HashSet<>();
    private boolean enriching = false;
    private String searchQuery = "";
    private int page = 0;
    private boolean loading = false;
    private boolean noMore = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_plaza, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        swipe = view.findViewById(R.id.swipe);
        emptyView = view.findViewById(R.id.empty_text);
        searchEdit = view.findViewById(R.id.search_edit);
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                searchQuery = s.toString().trim();
                render();
            }
        });
        RecyclerView list = view.findViewById(R.id.list);
        LinearLayoutManager lm = new LinearLayoutManager(requireContext());
        list.setLayoutManager(lm);
        // 关掉条目动画：列表频繁局部刷新时避免交叉淡入造成的闪动
        list.setItemAnimator(null);
        adapter = new ActivityAdapter(this, false);
        list.setAdapter(adapter);
        swipe.setOnRefreshListener(() -> load(true));
        loadCacheFirst();
        load(true);
    }

    /** 先用上次缓存的列表渲染，联网结果到达后覆盖：弱网/无网也能立刻看到内容。 */
    private void loadCacheFirst() {
        String cached = DbHelper.get(requireContext()).plazaCache();
        if (cached == null || !all.isEmpty()) {
            return;
        }
        try {
            JSONArray arr = new JSONArray(cached);
            for (Activity a : ActivityNormalizer.normalizeList(arr)) {
                if (seen.add(a.aid)) {
                    all.add(a);
                }
            }
            render();
        } catch (Exception ignored) {
            // 缓存坏了就当没有
        }
    }

    private void saveCache() {
        JSONArray arr = new JSONArray();
        int n = 0;
        for (Activity a : all) {
            if (n++ >= 120 || a.rawJson.isEmpty()) {
                continue;
            }
            try {
                arr.put(new JSONObject(a.rawJson));
            } catch (Exception ignored) {
            }
        }
        DbHelper.get(requireContext()).putPlazaCache(arr.toString());
    }

    @Override
    public void onResume() {
        super.onResume();
        // 从详情页设完提醒回来，刷新铃铛角标
        if (adapter != null && isAdded()) {
            adapter.setReminderIds(DbHelper.get(requireContext()).reminderIds());
        }
    }

    private void load(boolean reset) {
        if (loading || !isAdded()) {
            return;
        }
        loading = true;
        final int target = reset ? 1 : page + 1;
        if (reset) {
            swipe.setRefreshing(true);
        } else {
            adapter.setFooterState(ActivityAdapter.FOOTER_LOADING);
        }
        DmClient client = Api.get(requireContext()).client();
        Async.call(() -> ActivityNormalizer.normalizeList(
                        ActivityNormalizer.findList(client.activities(target), 0)),
                (list, error) -> {
                    loading = false;
                    if (!isAdded()) {
                        return;
                    }
                    swipe.setRefreshing(false);
                    if (error != null) {
                        adapter.setFooterState(ActivityAdapter.FOOTER_MORE);
                        if (error instanceof ApiException
                                && ((ApiException) error).isAuthExpired()) {
                            ((MainActivity) requireActivity()).onSessionExpired();
                        } else {
                            Toast.makeText(requireContext(), error.getMessage(),
                                    Toast.LENGTH_LONG).show();
                        }
                        return;
                    }
                    page = target;
                    if (reset) {
                        all.clear();
                        seen.clear();
                        noMore = false;
                    }
                    int added = 0;
                    for (Activity a : list) {
                        if (seen.add(a.aid)) {
                            all.add(a);
                            added++;
                        }
                    }
                    if (list.isEmpty() || added == 0) {
                        noMore = true;
                    }
                    if (reset) {
                        enriched.clear();
                    }
                    render();
                    saveCache();
                    enrich();
                });
    }

    /**
     * 列表接口的时间只有日期没有时分，报名精确开抢时间要逐条拉详情。
     * 只补「未开始报名 / 报名中」且还没拉过的活动，后台串行拉，拉完刷新。
     */
    private void enrich() {
        if (enriching || !isAdded()) {
            return;
        }
        final List<Activity> targets = new ArrayList<>();
        for (Activity a : all) {
            if (targets.size() >= ENRICH_LIMIT) {
                break;
            }
            // 列表接口只给日期时倒计时不可信，也要补拉详情拿精确开抢时间
            boolean needTime = Activity.STATE_SOON.equals(a.state)
                    && (a.signStart <= 0 || !a.signStartPrecise);
            boolean needQuota = (Activity.STATE_SOON.equals(a.state)
                    || Activity.STATE_OPEN.equals(a.state)) && a.quota == -2;
            if ((needTime || needQuota) && !enriched.contains(a.aid)) {
                targets.add(a);
            }
        }
        if (targets.isEmpty()) {
            return;
        }
        // 未开始报名的排前面：倒计时最急用
        targets.sort((x, y) -> Boolean.compare(
                !Activity.STATE_SOON.equals(x.state), !Activity.STATE_SOON.equals(y.state)));
        enriching = true;
        DmClient client = Api.get(requireContext()).client();
        DbHelper db = DbHelper.get(requireContext());
        Async.call(() -> {
            android.os.Handler main = new android.os.Handler(
                    android.os.Looper.getMainLooper());
            int n = 0;
            for (Activity a : targets) {
                try {
                    JSONObject det = client.detail(a.aid);
                    ActivityNormalizer.mergeInto(a, det);
                    db.cacheActivity(a.aid, det.toString());
                    enriched.add(a.aid);
                    n++;
                    if (n % 3 == 0) {
                        // 边拉边刷：拿到精确时间就立刻出倒计时，不等整批
                        main.post(this::render);
                    }
                } catch (Exception e) {
                    enriched.add(a.aid); // 拉不到也别反复重试
                    if (e instanceof ApiException
                            && ((ApiException) e).isAuthExpired()) {
                        break;
                    }
                }
            }
            return null;
        }, (v, error) -> {
            enriching = false;
            if (!isAdded()) {
                return;
            }
            if (error instanceof ApiException
                    && ((ApiException) error).isAuthExpired()) {
                ((MainActivity) requireActivity()).onSessionExpired();
                return;
            }
            render();
            saveCache();
        });
    }

    private void render() {
        // 搜索：在已加载的活动里即时过滤（服务器列表接口不支持搜索参数）
        List<Activity> source = all;
        if (!searchQuery.isEmpty()) {
            String q = searchQuery.toLowerCase(Locale.CHINA);
            source = new ArrayList<>();
            for (Activity a : all) {
                String hay = (a.name + " " + a.organizer + " " + a.category
                        + " " + a.place).toLowerCase(Locale.CHINA);
                if (hay.contains(q)) {
                    source.add(a);
                }
            }
        }

        List<Activity> soon = new ArrayList<>();
        List<Activity> open = new ArrayList<>();
        List<Activity> ended = new ArrayList<>();
        for (Activity a : source) {
            switch (a.state) {
                case Activity.STATE_SOON:
                    soon.add(a);
                    break;
                case Activity.STATE_OPEN:
                case Activity.STATE_FULL:
                    open.add(a);
                    break;
                default:
                    ended.add(a);
            }
        }
        List<Object> rows = new ArrayList<>();
        appendGroup(rows, getString(R.string.state_soon), soon);
        appendGroup(rows, getString(R.string.state_open), open);
        appendGroup(rows, getString(R.string.state_ended), ended);
        adapter.setReminderIds(DbHelper.get(requireContext()).reminderIds());
        adapter.setHighlight(searchQuery);
        adapter.submit(rows);
        adapter.setFooterState(noMore
                ? ActivityAdapter.FOOTER_DONE : ActivityAdapter.FOOTER_MORE);
        if (source.isEmpty()) {
            emptyView.setText(searchQuery.isEmpty()
                    ? R.string.empty_plaza : R.string.empty_search);
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
        }
    }

    private void appendGroup(List<Object> rows, String title, List<Activity> group) {
        if (group.isEmpty()) {
            return;
        }
        rows.add(String.format(Locale.CHINA, "%s（%d）", title, group.size()));
        rows.addAll(group);
    }

    @Override
    public void onItemClick(Activity activity) {
        ActivityDetailActivity.open(requireContext(), activity.aid, activity.name);
    }

    @Override
    public void onCancelClick(Activity activity) {
        // 广场页没有取消报名按钮
    }

    @Override
    public void onQuickJoin(Activity activity) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.confirm_signup_title)
                .setMessage(getString(R.string.quick_join_message, activity.name))
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    DmClient client = Api.get(requireContext()).client();
                    String aid = activity.aid;
                    Async.call(() -> client.submit(aid, "[]", ""), (data, error) -> {
                        if (!isAdded()) {
                            return;
                        }
                        if (error != null) {
                            String msg = error.getMessage() == null
                                    ? "" : error.getMessage();
                            if (msg.contains("表单") || msg.contains("填写")
                                    || msg.contains("验证码")) {
                                Toast.makeText(requireContext(),
                                        R.string.quick_join_need_form,
                                        Toast.LENGTH_LONG).show();
                                ActivityDetailActivity.open(
                                        requireContext(), aid, activity.name);
                            } else {
                                Toast.makeText(requireContext(),
                                        "报名失败：" + msg, Toast.LENGTH_LONG).show();
                            }
                            return;
                        }
                        Toast.makeText(requireContext(),
                                R.string.signup_success, Toast.LENGTH_SHORT).show();
                        activity.joinedByMe = true;
                        load(true);
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public void onCountdownEnd(Activity activity) {
        // 有活动到点开抢了，重新分组渲染
        render();
    }

    @Override
    public void onLoadMore() {
        if (!noMore) {
            load(false);
        }
    }
}
