package com.erke.assistant.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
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
import com.google.android.material.tabs.TabLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 我的活动：服务器拉「我参与的」列表，按本地标记分成
 * 「已报名 / 已完成」两栏；点「标为已完成」移动到已完成栏，可撤销。
 * 标记只存本地，不会同步到到梦空间服务器。
 */
public class MyActivitiesFragment extends Fragment implements ActivityAdapter.Listener {

    private static final int MAX_PAGES = 8;

    private SwipeRefreshLayout swipe;
    private TextView emptyView;
    private TextView scoreBar;
    private TabLayout tabs;
    private ActivityAdapter adapter;

    private List<Activity> all = new ArrayList<>();
    private Set<String> completedIds = new HashSet<>();
    private boolean loading = false;
    /** 0=已报名 1=已完成 */
    private int currentTab = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_mine, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        swipe = view.findViewById(R.id.swipe);
        emptyView = view.findViewById(R.id.empty_text);
        scoreBar = view.findViewById(R.id.mine_score_bar);
        tabs = view.findViewById(R.id.mine_tabs);
        tabs.addTab(tabs.newTab());
        tabs.addTab(tabs.newTab());
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                currentTab = tab.getPosition();
                render();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
        });
        RecyclerView list = view.findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new ActivityAdapter(this, true);
        list.setAdapter(adapter);
        swipe.setOnRefreshListener(this::load);
        load();
    }

    private void load() {
        if (loading || !isAdded()) {
            return;
        }
        loading = true;
        swipe.setRefreshing(true);
        DmClient client = Api.get(requireContext()).client();
        Async.call(() -> {
            LoadResult r = new LoadResult();
            Set<String> seen = new HashSet<>();
            for (int p = 1; p <= MAX_PAGES; p++) {
                List<Activity> pageList = ActivityNormalizer.normalizeList(
                        ActivityNormalizer.findList(client.mineList(p), 0));
                if (pageList.isEmpty()) {
                    break;
                }
                int added = 0;
                for (Activity a : pageList) {
                    if (seen.add(a.aid)) {
                        r.list.add(a);
                        added++;
                    }
                }
                if (added == 0) {
                    break; // 这一页全是重复，说明翻到底了
                }
            }
            r.scoreText = fetchScoreText(client);
            return r;
        }, (r, error) -> {
            loading = false;
            if (!isAdded()) {
                return;
            }
            swipe.setRefreshing(false);
            if (error != null) {
                if (error instanceof ApiException
                        && ((ApiException) error).isAuthExpired()) {
                    ((MainActivity) requireActivity()).onSessionExpired();
                } else {
                    Toast.makeText(requireContext(), error.getMessage(),
                            Toast.LENGTH_LONG).show();
                }
                return;
            }
            all = r.list;
            if (r.scoreText.isEmpty()) {
                scoreBar.setVisibility(View.GONE);
            } else {
                scoreBar.setVisibility(View.VISIBLE);
                scoreBar.setText(getString(R.string.my_score) + r.scoreText);
            }
            completedIds = DbHelper.get(requireContext()).completedIds();
            adapter.setCompletedIds(completedIds);
            render();
        });
    }

    /** 我的分数：学时 / 学分 / 诚信等账户余额（称号证书带跳转，不放这里）。 */
    private static String fetchScoreText(DmClient client) {
        try {
            JSONObject home = client.mineHomepage();
            JSONArray accounts = home.optJSONArray("accountList");
            if (accounts == null) {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < accounts.length(); i++) {
                JSONObject acc = accounts.optJSONObject(i);
                if (acc == null) {
                    continue;
                }
                String type = ActivityNormalizer.pick(acc, "type");
                if (!"1".equals(type) && !"2".equals(type)) {
                    continue;
                }
                String name = ActivityNormalizer.pick(acc,
                        "accountTypeSchoolName", "accountTypeName");
                String money = ActivityNormalizer.fmtNum(
                        ActivityNormalizer.pick(acc, "accountMoney"));
                if (name.isEmpty() || money.isEmpty()) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append(" · ");
                }
                sb.append(name).append(" ").append(money);
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static class LoadResult {
        final List<Activity> list = new ArrayList<>();
        String scoreText = "";
    }

    private void render() {
        List<Activity> joined = new ArrayList<>();
        List<Activity> done = new ArrayList<>();
        for (Activity a : all) {
            if (completedIds.contains(a.aid) || a.isPastAcademicYear()) {
                done.add(a);
            } else {
                joined.add(a);
            }
        }
        // 顶部左右页签切换，避免两栏上下堆叠翻太久
        tabs.getTabAt(0).setText(String.format(Locale.CHINA, "%s（%d）",
                getString(R.string.mine_signed_up), joined.size()));
        tabs.getTabAt(1).setText(String.format(Locale.CHINA, "%s（%d）",
                getString(R.string.mine_completed), done.size()));

        List<Activity> show = currentTab == 0 ? joined : done;
        List<Object> rows = new ArrayList<>(show);
        adapter.submit(rows);
        emptyView.setText(currentTab == 0
                ? R.string.empty_mine : R.string.empty_mine_done);
        emptyView.setVisibility(show.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onItemClick(Activity activity) {
        ActivityDetailActivity.open(requireContext(), activity.aid, activity.name);
    }

    @Override
    public void onActionClick(Activity activity) {
        DbHelper db = DbHelper.get(requireContext());
        if (completedIds.contains(activity.aid)) {
            db.unmarkCompleted(activity.aid);
            completedIds.remove(activity.aid);
            Toast.makeText(requireContext(), R.string.undo_tip, Toast.LENGTH_SHORT).show();
        } else {
            db.markCompleted(activity.aid, activity.name);
            completedIds.add(activity.aid);
            Toast.makeText(requireContext(), R.string.mark_tip, Toast.LENGTH_SHORT).show();
        }
        adapter.setCompletedIds(completedIds);
        render();
    }

    @Override
    public void onCancelClick(Activity activity) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.confirm_cancel_title)
                .setMessage(R.string.confirm_cancel_message)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    DmClient client = Api.get(requireContext()).client();
                    String signUpId = activity.signUpId;
                    Async.call(() -> client.cancel(signUpId), (data, error) -> {
                        if (!isAdded()) {
                            return;
                        }
                        if (error != null) {
                            Toast.makeText(requireContext(),
                                    "取消失败：" + error.getMessage(),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        Toast.makeText(requireContext(),
                                R.string.cancel_signup_success, Toast.LENGTH_SHORT).show();
                        load();
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public void onLoadMore() {
        // 我的活动一次性拉完，没有翻页
    }
}
