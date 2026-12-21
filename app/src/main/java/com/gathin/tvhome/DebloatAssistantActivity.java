package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-app Debloating Assistant (Solution 2: opens Android's native App Info screen per package so the user
 * decides what to disable/enable, with zero ADB and zero network permissions).
 */
public final class DebloatAssistantActivity extends Activity {
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger loadGeneration = new AtomicInteger();

    private TextView modeToggle;
    private TextView emptyView;
    private RecyclerView list;
    private Adapter adapter;
    private boolean showAllSystemApps;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_debloat_assistant);

        modeToggle = findViewById(R.id.debloatModeToggle);
        emptyView = findViewById(R.id.debloatEmpty);
        list = findViewById(R.id.debloatList);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        list.setAdapter(adapter);

        modeToggle.setOnClickListener(v -> {
            showAllSystemApps = !showAllSystemApps;
            refreshPackages();
        });
        updateModeLabel(0);
        modeToggle.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPackages();
    }

    @Override
    protected void onDestroy() {
        loadGeneration.incrementAndGet();
        super.onDestroy();
    }

    private void refreshPackages() {
        final int gen = loadGeneration.incrementAndGet();
        final boolean allSystem = showAllSystemApps;
        final String ownPkg = getPackageName();
        final PackageManager pm = getPackageManager();
        LOADER.execute(() -> {
            List<ApplicationInfo> installed = pm.getInstalledApplications(PackageManager.GET_META_DATA);
            List<DebloatCatalog.Entry> matches = new ArrayList<>();
            for (ApplicationInfo ai : installed) {
                boolean isSystem = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                if (!DebloatCatalog.includeInMode(ai.packageName, isSystem, ownPkg, allSystem)) continue;
                String label;
                try {
                    CharSequence cs = pm.getApplicationLabel(ai);
                    label = cs != null && cs.length() > 0 ? cs.toString() : ai.packageName;
                } catch (RuntimeException ignored) {
                    label = ai.packageName;
                }
                int setting;
                try {
                    setting = pm.getApplicationEnabledSetting(ai.packageName);
                } catch (RuntimeException ignored) {
                    setting = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
                }
                boolean disabled = DebloatCatalog.isDisabled(setting, ai.enabled);
                matches.add(new DebloatCatalog.Entry(ai.packageName, label, disabled));
            }
            DebloatCatalog.sortEntries(matches);
            mainHandler.post(() -> {
                if (loadGeneration.get() != gen || isFinishing() || isDestroyed()) return;
                updateModeLabel(matches.size());
                adapter.submit(matches);
                emptyView.setVisibility(matches.isEmpty() ? View.VISIBLE : View.GONE);
                list.setVisibility(matches.isEmpty() ? View.GONE : View.VISIBLE);
            });
        });
    }

    private void updateModeLabel(int count) {
        int modeRes = showAllSystemApps ? R.string.debloat_mode_all_system : R.string.debloat_mode_known;
        modeToggle.setText(getString(R.string.debloat_mode_button, getString(modeRes), count));
    }

    private void openAppInfo(String pkg) {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + pkg));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private final class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        private final List<DebloatCatalog.Entry> items = new ArrayList<>();

        Adapter() {
            setHasStableIds(true);
        }

        @Override
        public long getItemId(int position) {
            return items.get(position).pkg.hashCode();
        }

        void submit(List<DebloatCatalog.Entry> fresh) {
            items.clear();
            items.addAll(fresh);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_debloat_app, parent, false);
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            DebloatCatalog.Entry e = items.get(position);
            h.label.setText(e.label);
            h.pkg.setText(e.pkg);
            if (e.disabled) {
                h.status.setText(R.string.debloat_status_disabled);
                h.status.setTextColor(0xFF9BA7B2);
            } else {
                h.status.setText(R.string.debloat_status_active);
                h.status.setTextColor(0xFF66D19E);
            }
            h.itemView.setOnClickListener(v -> openAppInfo(e.pkg));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final TextView label;
            final TextView pkg;
            final TextView status;

            Holder(View itemView) {
                super(itemView);
                label = itemView.findViewById(R.id.debloatAppLabel);
                pkg = itemView.findViewById(R.id.debloatAppPackage);
                status = itemView.findViewById(R.id.debloatAppStatus);
            }
        }
    }
}
