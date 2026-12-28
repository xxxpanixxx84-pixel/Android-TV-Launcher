package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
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
import androidx.recyclerview.widget.SimpleItemAnimator;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-app Debloating Assistant with direct Localhost-ADB ({@code 127.0.0.1:5555}, no PC required)
 * disable/re-enable support plus Android App-Info fallback.
 *
 * <p>"Gerät scannen &amp; optimieren" scans the installed system apps offline via {@link PackageManager}
 * and lists only the currently active apps/services that the curated {@link DebloatCatalog} marks as
 * safe or optional to disable. The mode button cycles Scan recommendations → Known bloatware → All system apps.
 */
public final class DebloatAssistantActivity extends Activity {
    private static final int COLOR_ACTIVE = 0xFF66D19E;
    private static final int COLOR_DISABLED = 0xFF9BA7B2;
    private static final int COLOR_TIER_SAFE = 0xFF8FE3B8;
    private static final int COLOR_TIER_OPTIONAL = 0xFFFFD27A;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger loadGeneration = new AtomicInteger();
    private final LocalAdbClient.CancelHandle cancelHandle = new LocalAdbClient.CancelHandle();
    /** Packages disabled from the scan list; kept visible (as "Deaktiviert") until the next scan or mode switch. */
    private final Set<String> scanKeptDisabled = new HashSet<>();

    private ExecutorService worker;
    private AdbCrypto cachedCrypto; // Accessed only on worker thread.

    private TextView scanButton;
    private TextView modeToggle;
    private TextView summaryView;
    private TextView statusView;
    private TextView emptyView;
    private RecyclerView list;
    private Adapter adapter;
    private AlertDialog activeDialog;

    private DebloatCatalog.Mode mode = DebloatCatalog.Mode.SCAN;
    private boolean busy;
    private String pendingFocusPkg;
    private int pendingFocusPos = RecyclerView.NO_POSITION;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_debloat_assistant);

        worker = Executors.newSingleThreadExecutor();
        scanButton = findViewById(R.id.debloatScanButton);
        modeToggle = findViewById(R.id.debloatModeToggle);
        summaryView = findViewById(R.id.debloatScanSummary);
        statusView = findViewById(R.id.debloatStatus);
        emptyView = findViewById(R.id.debloatEmpty);
        list = findViewById(R.id.debloatList);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        list.setAdapter(adapter);
        // No cross-fade flash when a row switches between "Aktiv" and "Deaktiviert" (notifyItemChanged).
        RecyclerView.ItemAnimator animator = list.getItemAnimator();
        if (animator instanceof SimpleItemAnimator) {
            ((SimpleItemAnimator) animator).setSupportsChangeAnimations(false);
        }

        scanButton.setOnClickListener(v -> {
            if (busy) return;
            mode = DebloatCatalog.Mode.SCAN;
            scanKeptDisabled.clear();
            clearPendingFocus();
            statusView.setText(R.string.debloat_scanning);
            refreshPackages();
        });
        modeToggle.setOnClickListener(v -> {
            if (busy) return;
            mode = DebloatCatalog.nextMode(mode);
            scanKeptDisabled.clear();
            clearPendingFocus();
            refreshPackages();
        });
        updateModeLabel(0);
        scanButton.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!busy) {
            refreshPackages();
        }
    }

    @Override
    protected void onDestroy() {
        loadGeneration.incrementAndGet();
        mainHandler.removeCallbacksAndMessages(null);
        dismissActiveDialog();
        cancelHandle.cancel();
        if (worker != null) {
            worker.shutdownNow();
            worker = null;
        }
        super.onDestroy();
    }

    private void clearPendingFocus() {
        pendingFocusPkg = null;
        pendingFocusPos = RecyclerView.NO_POSITION;
    }

    private void dismissActiveDialog() {
        if (activeDialog != null) {
            if (activeDialog.isShowing()) {
                activeDialog.dismiss();
            }
            activeDialog = null;
        }
    }

    private void refreshPackages() {
        ExecutorService exec = worker;
        if (exec == null || exec.isShutdown()) return;

        final int gen = loadGeneration.incrementAndGet();
        final DebloatCatalog.Mode loadMode = mode;
        final Set<String> kept = loadMode == DebloatCatalog.Mode.SCAN ? new HashSet<>(scanKeptDisabled) : null;
        final String ownPkg = getPackageName();
        final PackageManager pm = getPackageManager();
        exec.execute(() -> {
            List<ApplicationInfo> installed = pm.getInstalledApplications(0);
            List<DebloatCatalog.Entry> matches = new ArrayList<>();
            for (ApplicationInfo ai : installed) {
                String pkg = ai.packageName;
                boolean isSystem = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
                // Cheap pre-filter before the per-app enabled-state Binder call (only SCAN depends on "disabled").
                DebloatCatalog.Recommendation rec = DebloatCatalog.recommendationFor(pkg, ownPkg);
                if (!DebloatCatalog.isCandidateForMode(pkg, isSystem, ownPkg, loadMode, rec)) continue;
                int setting;
                try {
                    setting = pm.getApplicationEnabledSetting(pkg);
                } catch (RuntimeException ignored) {
                    setting = PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
                }
                boolean disabled = DebloatCatalog.isDisabled(setting, ai.enabled);
                if (!DebloatCatalog.includeInMode(pkg, isSystem, disabled, ownPkg, loadMode, kept, rec)) continue;
                String label;
                try {
                    CharSequence cs = pm.getApplicationLabel(ai);
                    label = cs != null && cs.length() > 0 ? cs.toString() : pkg;
                } catch (RuntimeException ignored) {
                    label = pkg;
                }
                matches.add(new DebloatCatalog.Entry(pkg, label, disabled, rec));
            }
            if (loadMode == DebloatCatalog.Mode.ALL_SYSTEM) {
                DebloatCatalog.sortEntries(matches);
            } else {
                DebloatCatalog.sortByTierThenLabel(matches);
            }
            final int[] active = DebloatCatalog.countActiveByTier(matches);
            mainHandler.post(() -> {
                if (loadGeneration.get() != gen || isFinishing() || isDestroyed()) return;
                updateModeLabel(loadMode == DebloatCatalog.Mode.SCAN ? active[0] + active[1] : matches.size());
                updateSummary(loadMode, active);
                adapter.submit(matches);
                boolean empty = matches.isEmpty();
                // In scan mode the summary already says "Top! Keine weiteren …", so no second empty hint.
                boolean showEmpty = empty && loadMode != DebloatCatalog.Mode.SCAN;
                emptyView.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
                list.setVisibility(empty ? View.GONE : View.VISIBLE);
                restorePendingFocus(matches);
                if (!busy && getString(R.string.debloat_scanning).contentEquals(statusView.getText())) {
                    statusView.setText(R.string.stock_launcher_ready);
                }
            });
        });
    }

    private void updateSummary(DebloatCatalog.Mode shownMode, int[] active) {
        if (shownMode != DebloatCatalog.Mode.SCAN) {
            summaryView.setVisibility(View.GONE);
            return;
        }
        String device = DebloatCatalog.deviceLabel(Build.MANUFACTURER, Build.MODEL);
        int total = active[0] + active[1];
        summaryView.setText(total == 0
                ? getString(R.string.debloat_scan_summary_none, device)
                : getString(R.string.debloat_scan_summary, device, total, active[0], active[1]));
        summaryView.setVisibility(View.VISIBLE);
    }

    private void restorePendingFocus(List<DebloatCatalog.Entry> matches) {
        String targetPkg = pendingFocusPkg;
        int fallbackPos = pendingFocusPos;
        pendingFocusPkg = null;
        pendingFocusPos = RecyclerView.NO_POSITION;
        if (targetPkg == null || matches.isEmpty()) return;

        int targetPos = -1;
        for (int i = 0; i < matches.size(); i++) {
            if (targetPkg.equals(matches.get(i).pkg)) {
                targetPos = i;
                break;
            }
        }
        if (targetPos < 0 && fallbackPos >= 0) {
            targetPos = Math.min(fallbackPos, matches.size() - 1);
        }
        if (targetPos < 0) return;

        final int focusPos = targetPos;
        list.scrollToPosition(focusPos);
        list.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            RecyclerView.ViewHolder vh = list.findViewHolderForAdapterPosition(focusPos);
            if (vh != null) {
                vh.itemView.requestFocus();
            }
        });
    }

    private void updateModeLabel(int count) {
        int labelRes;
        if (mode == DebloatCatalog.Mode.SCAN) {
            labelRes = R.string.debloat_mode_button_scan;
        } else if (mode == DebloatCatalog.Mode.ALL_SYSTEM) {
            labelRes = R.string.debloat_mode_button_all;
        } else {
            labelRes = R.string.debloat_mode_button_known;
        }
        modeToggle.setText(getString(labelRes, count));
    }

    private static boolean isSafe(DebloatCatalog.Recommendation rec) {
        return rec.tier == DebloatCatalog.Tier.SAFE;
    }

    private void showAppActionDialog(DebloatCatalog.Entry entry, int adapterPosition) {
        if (busy || isFinishing() || isDestroyed()) return;
        dismissActiveDialog();

        View content = LayoutInflater.from(this).inflate(R.layout.dialog_debloat_action, null);
        TextView pkgView = content.findViewById(R.id.debloatDialogPackage);
        TextView stateView = content.findViewById(R.id.debloatDialogState);
        TextView descView = content.findViewById(R.id.debloatDialogDescription);
        TextView tierView = content.findViewById(R.id.debloatDialogTier);
        TextView noteView = content.findViewById(R.id.debloatDialogNote);
        TextView toggleBtn = content.findViewById(R.id.debloatDialogToggle);
        TextView appInfoBtn = content.findViewById(R.id.debloatDialogAppInfo);
        TextView cancelBtn = content.findViewById(R.id.debloatDialogCancel);

        pkgView.setText(entry.pkg);
        String stateText = getString(entry.disabled ? R.string.debloat_status_disabled : R.string.debloat_status_active);
        stateView.setText(getString(R.string.debloat_dialog_state, stateText));
        stateView.setTextColor(entry.disabled ? COLOR_DISABLED : COLOR_ACTIVE);

        DebloatCatalog.Recommendation rec = entry.recommendation;
        if (rec != null) {
            descView.setText(rec.descriptionRes);
            descView.setVisibility(View.VISIBLE);
            boolean safe = isSafe(rec);
            tierView.setText(safe ? R.string.debloat_dialog_tier_safe : R.string.debloat_dialog_tier_optional);
            tierView.setTextColor(safe ? COLOR_TIER_SAFE : COLOR_TIER_OPTIONAL);
            tierView.setVisibility(View.VISIBLE);
        }

        boolean protectedPkg = DebloatCatalog.isProtectedCriticalPackage(entry.pkg, getPackageName());
        boolean disabling = !entry.disabled;
        boolean isStockLauncher = StockLauncherCatalog.knownLaunchers().containsKey(entry.pkg);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(entry.label)
                .setView(content)
                .create();
        dialog.setOnDismissListener(d -> {
            if (activeDialog == dialog) {
                activeDialog = null;
            }
        });

        if (disabling && protectedPkg) {
            toggleBtn.setVisibility(View.GONE);
            noteView.setText(R.string.debloat_dialog_protected_note);
            noteView.setVisibility(View.VISIBLE);
        } else {
            toggleBtn.setText(disabling ? R.string.debloat_action_disable_adb : R.string.debloat_action_enable_adb);
            toggleBtn.setOnClickListener(v -> {
                dialog.dismiss();
                runAdbToggle(entry, disabling);
            });
            if (isStockLauncher) {
                noteView.setText(R.string.debloat_dialog_stock_launcher_note);
                noteView.setVisibility(View.VISIBLE);
            }
        }

        appInfoBtn.setOnClickListener(v -> {
            dialog.dismiss();
            pendingFocusPkg = entry.pkg;
            pendingFocusPos = adapterPosition;
            openAppInfo(entry.pkg);
        });
        cancelBtn.setOnClickListener(v -> dialog.dismiss());

        activeDialog = dialog;
        dialog.show();
        (toggleBtn.getVisibility() == View.VISIBLE ? toggleBtn : appInfoBtn).requestFocus();
    }

    private boolean isOwnLauncherEnabled() {
        try {
            return LocalAdbUi.isPackageEnabled(getPackageManager(), getPackageName());
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private boolean queryPackageDisabled(PackageManager pm, String pkg, boolean fallbackDisabled) {
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            int setting = pm.getApplicationEnabledSetting(pkg);
            return DebloatCatalog.isDisabled(setting, ai.enabled);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            return fallbackDisabled;
        }
    }

    private void runAdbToggle(DebloatCatalog.Entry entry, boolean disabling) {
        if (busy) return;

        final String ownPkg = getPackageName();
        if (disabling && DebloatCatalog.isProtectedCriticalPackage(entry.pkg, ownPkg)) {
            statusView.setText(R.string.debloat_dialog_protected_note);
            return;
        }
        if (disabling && StockLauncherCatalog.knownLaunchers().containsKey(entry.pkg) && !isOwnLauncherEnabled()) {
            statusView.setText(R.string.stock_launcher_err_own_disabled);
            return;
        }

        final String cmd;
        try {
            cmd = disabling
                    ? DebloatCatalog.buildDisableCommand(entry.pkg, ownPkg)
                    : DebloatCatalog.buildEnableCommand(entry.pkg);
        } catch (IllegalArgumentException e) {
            statusView.setText(getString(R.string.stock_launcher_err_pm, LocalAdbUi.safeMessage(e)));
            return;
        }

        ExecutorService exec = worker;
        if (exec == null || exec.isShutdown()) return;

        busy = true;
        setControlsEnabled(false);
        statusView.setText(getString(R.string.debloat_status_connecting, entry.label));

        final PackageManager pm = getPackageManager();
        exec.execute(() -> {
            AdbCrypto crypto = cachedCrypto;
            if (crypto == null) {
                try {
                    crypto = AdbCrypto.loadOrCreate(getFilesDir());
                    cachedCrypto = crypto;
                } catch (Exception e) {
                    postToggleFinished(getString(R.string.stock_launcher_err_crypto, LocalAdbUi.safeMessage(e)),
                            null, false);
                    return;
                }
            }

            LocalAdbClient.Result res = LocalAdbClient.runShellCommand(crypto, cmd, cancelHandle);
            if (!res.success) {
                postToggleFinished(LocalAdbUi.formatError(this, res), null, false);
                return;
            }
            if (!DebloatCatalog.isPmOutputSuccess(res.output, disabling)) {
                String detail = res.output.trim();
                postToggleFinished(getString(R.string.stock_launcher_err_pm,
                        detail.isEmpty() ? entry.pkg : entry.pkg + ": " + detail), null, false);
                return;
            }
            boolean actualDisabled = queryPackageDisabled(pm, entry.pkg, disabling);
            String done = getString(
                    actualDisabled ? R.string.debloat_done_disabled : R.string.debloat_done_enabled,
                    entry.label);
            postToggleFinished(done, entry.pkg, actualDisabled);
        });
    }

    private void setControlsEnabled(boolean enabled) {
        modeToggle.setEnabled(enabled);
        modeToggle.setAlpha(enabled ? 1f : 0.45f);
        scanButton.setEnabled(enabled);
        scanButton.setAlpha(enabled ? 1f : 0.45f);
    }

    private void postToggleFinished(String message, String updatedPkg, boolean actualDisabled) {
        mainHandler.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            busy = false;
            setControlsEnabled(true);
            statusView.setText(message);
            if (updatedPkg == null) return;
            if (mode == DebloatCatalog.Mode.SCAN) {
                if (actualDisabled) {
                    scanKeptDisabled.add(updatedPkg);
                } else {
                    scanKeptDisabled.remove(updatedPkg);
                }
            }
            if (adapter.updateDisabledState(updatedPkg, actualDisabled)) {
                if (mode == DebloatCatalog.Mode.SCAN) {
                    int[] active = DebloatCatalog.countActiveByTier(adapter.items);
                    updateModeLabel(active[0] + active[1]);
                    updateSummary(mode, active);
                }
            } else {
                pendingFocusPkg = updatedPkg;
                refreshPackages();
            }
        });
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

        boolean updateDisabledState(String pkg, boolean disabled) {
            for (int i = 0; i < items.size(); i++) {
                DebloatCatalog.Entry current = items.get(i);
                if (pkg.equals(current.pkg)) {
                    items.set(i, current.withDisabled(disabled));
                    notifyItemChanged(i);
                    return true;
                }
            }
            return false;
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
            DebloatCatalog.Recommendation rec = e.recommendation;
            if (rec != null) {
                h.description.setText(rec.descriptionRes);
                h.description.setVisibility(View.VISIBLE);
                boolean safe = isSafe(rec);
                h.tier.setText(safe ? R.string.debloat_tier_safe : R.string.debloat_tier_optional);
                h.tier.setTextColor(safe ? COLOR_TIER_SAFE : COLOR_TIER_OPTIONAL);
                h.tier.setBackgroundResource(safe
                        ? R.drawable.debloat_tier_safe_bg : R.drawable.debloat_tier_optional_bg);
                h.tier.setVisibility(View.VISIBLE);
            } else {
                h.description.setVisibility(View.GONE);
                h.tier.setVisibility(View.GONE);
            }
            if (e.disabled) {
                h.status.setText(R.string.debloat_status_disabled);
                h.status.setTextColor(COLOR_DISABLED);
            } else {
                h.status.setText(R.string.debloat_status_active);
                h.status.setTextColor(COLOR_ACTIVE);
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final TextView label;
            final TextView pkg;
            final TextView description;
            final TextView tier;
            final TextView status;

            Holder(View itemView) {
                super(itemView);
                label = itemView.findViewById(R.id.debloatAppLabel);
                pkg = itemView.findViewById(R.id.debloatAppPackage);
                description = itemView.findViewById(R.id.debloatAppDescription);
                tier = itemView.findViewById(R.id.debloatAppTier);
                status = itemView.findViewById(R.id.debloatAppStatus);
                itemView.setOnClickListener(v -> {
                    int pos = getBindingAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION || pos >= items.size()) return;
                    showAppActionDialog(items.get(pos), pos);
                });
            }
        }
    }
}
