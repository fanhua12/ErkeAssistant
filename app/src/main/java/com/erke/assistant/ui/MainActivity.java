package com.erke.assistant.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.erke.assistant.R;
import com.erke.assistant.net.Api;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;

/** 主界面：底部三个页签「活动广场 / 我的活动 / 统计」。 */
public class MainActivity extends AppCompatActivity {

    private static final int REQ_NOTIFICATION = 1001;

    private PlazaFragment plazaFragment;
    private MyActivitiesFragment mineFragment;
    private StatsFragment statsFragment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Api.get(this).session().isLoggedIn()) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        setContentView(R.layout.activity_main);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        String name = Api.get(this).session().name();
        if (!name.isEmpty()) {
            toolbar.setSubtitle(name);
        }
        toolbar.inflateMenu(R.menu.main_menu);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.menu_logout) {
                confirmLogout();
                return true;
            }
            return false;
        });

        plazaFragment = new PlazaFragment();
        mineFragment = new MyActivitiesFragment();
        statsFragment = new StatsFragment();
        getSupportFragmentManager().beginTransaction()
                .add(R.id.fragment_container, mineFragment, "mine")
                .hide(mineFragment)
                .add(R.id.fragment_container, statsFragment, "stats")
                .hide(statsFragment)
                .add(R.id.fragment_container, plazaFragment, "plaza")
                .commit();

        BottomNavigationView nav = findViewById(R.id.bottom_nav);
        nav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            Fragment show = id == R.id.nav_plaza ? plazaFragment
                    : id == R.id.nav_mine ? mineFragment : statsFragment;
            getSupportFragmentManager().beginTransaction()
                    .setReorderingAllowed(true)
                    .hide(plazaFragment)
                    .hide(mineFragment)
                    .hide(statsFragment)
                    .show(show)
                    .commit();
            return true;
        });

        requestNotificationPermission();
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this,
                        Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQ_NOTIFICATION);
        }
    }

    private void confirmLogout() {
        new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Erke_DestructiveDialog)
                .setIcon(R.drawable.ic_dialog_warning)
                .setTitle(R.string.logout)
                .setMessage(R.string.logout_confirm)
                .setPositiveButton(R.string.logout, (d, w) -> {
                    Api.get(this).logout();
                    Intent i = new Intent(this, LoginActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(i);
                    finish();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** 凭据失效（10004/10005/10007）时由页面调用：清会话并回登录页。 */
    public void onSessionExpired() {
        Api.get(this).logout();
        Toast.makeText(this, R.string.session_expired, Toast.LENGTH_LONG).show();
        Intent i = new Intent(this, LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }
}
