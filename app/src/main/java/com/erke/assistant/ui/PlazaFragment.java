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
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.erke.assistant.R;
import com.erke.assistant.model.Activity;
import com.erke.assistant.model.ActivityNormalizer;
import com.erke.assistant.net.Api;
import com.erke.assistant.net.ApiException;
import com.erke.assistant.net.DmClient;
import com.erke.assistant.util.Async;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 活动广场：全校活动按「未开始报名 / 报名中 / 已结束」三组展示。
 * 下拉刷新拉第 1 页，底部「加载更多」翻页。
 */
public class PlazaFragment extends Fragment implements ActivityAdapter.Listener {

    private SwipeRefreshLayout swipe;
    private TextView emptyView;
    private ActivityAdapter adapter;

    private final List<Activity> all = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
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
        RecyclerView list = view.findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new ActivityAdapter(this, false);
        list.setAdapter(adapter);
        swipe.setOnRefreshListener(() -> load(true));
        load(true);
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
                    render();
                });
    }

    private void render() {
        List<Activity> soon = new ArrayList<>();
        List<Activity> open = new ArrayList<>();
        List<Activity> ended = new ArrayList<>();
        for (Activity a : all) {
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
        adapter.submit(rows);
        adapter.setFooterState(noMore
                ? ActivityAdapter.FOOTER_DONE : ActivityAdapter.FOOTER_MORE);
        emptyView.setVisibility(all.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private static void appendGroup(List<Object> rows, String title, List<Activity> group) {
        if (group.isEmpty()) {
            return;
        }
        rows.add(title);
        rows.addAll(group);
    }

    @Override
    public void onItemClick(Activity activity) {
        ActivityDetailActivity.open(requireContext(), activity.aid, activity.name);
    }

    @Override
    public void onActionClick(Activity activity) {
        // 广场页没有条目按钮
    }

    @Override
    public void onLoadMore() {
        if (!noMore) {
            load(false);
        }
    }
}
