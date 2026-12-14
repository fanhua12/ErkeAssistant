package com.erke.assistant.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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
    private Set<String> favoriteIds = new HashSet<>();
    private boolean loading = false;
    /** 0=已报名 1=已完成 2=收藏 */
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
            DbHelper db = DbHelper.get(requireContext());
            completedIds = db.completedIds();
            favoriteIds = db.favoriteIds();
            adapter.setFavoriteIds(favoriteIds);
            render();
        });
    }

    /** 我的分数：学时 / 学分 / 诚信等账户余额（称号证书带跳转，不放这里）。 */
    static String fetchScoreText(DmClient client) {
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
        // 收藏与报名/完成状态无关：单独一栏，数据来自本地收藏表
        List<Activity> favs = favoriteList();

        // 顶部页签切换，避免多栏上下堆叠翻太久
        tabs.getTabAt(0).setText(String.format(Locale.CHINA, "%s（%d）",
                getString(R.string.mine_signed_up), joined.size()));
        tabs.getTabAt(1).setText(String.format(Locale.CHINA, "%s（%d）",
                getString(R.string.mine_completed), done.size()));
        tabs.getTabAt(2).setText(String.format(Locale.CHINA, "%s（%d）",
                getString(R.string.mine_favorites), favs.size()));

        List<Activity> show = currentTab == 0 ? joined
                : currentTab == 1 ? done : favs;
        adapter.setShowCancel(currentTab != 2);
        List<Object> rows = new ArrayList<>(show);
        adapter.submit(rows);
        emptyView.setText(currentTab == 0 ? R.string.empty_mine
                : currentTab == 1 ? R.string.empty_mine_done
                : R.string.empty_favorites);
        emptyView.setVisibility(show.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** 收藏栏列表：优先用服务器最新数据，没拉到的用收藏时的快照兜底。 */
    private List<Activity> favoriteList() {
        List<Activity> out = new ArrayList<>();
        for (DbHelper.Favorite f : DbHelper.get(requireContext()).allFavorites()) {
            Activity hit = null;
            for (Activity a : all) {
                if (a.aid.equals(f.activityId)) {
                    hit = a;
                    break;
                }
            }
            if (hit == null && !f.json.isEmpty()) {
                try {
                    hit = ActivityNormalizer.normalize(new JSONObject(f.json));
                } catch (Exception ignored) {
                    // 快照坏了就退化成只有标题的卡片
                }
            }
            if (hit == null) {
                hit = new Activity();
                hit.aid = f.activityId;
                hit.name = f.name;
            }
            out.add(hit);
        }
        return out;
    }

    @Override
    public void onItemClick(Activity activity) {
        ActivityDetailActivity.open(requireContext(), activity.aid, activity.name);
    }

    @Override
    public void onResume() {
        super.onResume();
        // 从详情页标记/撤销完成、收藏后回来，刷新分组与角标
        if (adapter != null && isAdded()) {
            DbHelper db = DbHelper.get(requireContext());
            completedIds = db.completedIds();
            favoriteIds = db.favoriteIds();
            adapter.setFavoriteIds(favoriteIds);
            render();
        }
    }

    @Override
    public void onItemLongClick(Activity activity) {
        ActivityAdapter.toggleFavorite(requireContext(), activity);
        favoriteIds = DbHelper.get(requireContext()).favoriteIds();
        adapter.setFavoriteIds(favoriteIds);
        render();
    }

    @Override
    public void onCancelClick(Activity activity) {
        new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Erke_DestructiveDialog)
                .setIcon(R.drawable.ic_dialog_warning)
                .setTitle(R.string.confirm_cancel_title)
                .setMessage(R.string.confirm_cancel_message)
                .setPositiveButton(R.string.visual_confirm_cancel, (d, w) -> {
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
