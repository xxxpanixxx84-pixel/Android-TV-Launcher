package com.gathin.tvhome;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Localhost-ADB Stock Launcher Assistant ({@code 127.0.0.1:5555}, no PC required).
 *
 * <p>Allows the user to disable or re-enable the stock Android TV launcher directly on the TV once
 * Developer Options and USB/Network Debugging are turned on.
 */
public final class StockLauncherActivity extends Activity {
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final LocalAdbClient.CancelHandle cancelHandle = new LocalAdbClient.CancelHandle();
    private ExecutorService worker;
    private AdbCrypto cachedCrypto; // Accessed only on worker thread.

    private TextView detectedView;
    private TextView statusView;
    private TextView disableButton;
    private TextView enableButton;
    private TextView refreshButton;

    private List<StockLauncherCatalog.Entry> detectedLaunchers = Collections.emptyList();
    private boolean busy;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_stock_launcher);

        worker = Executors.newSingleThreadExecutor();
        detectedView = findViewById(R.id.stockLauncherDetected);
        statusView = findViewById(R.id.stockLauncherStatus);
        disableButton = findViewById(R.id.stockLauncherDisable);
        enableButton = findViewById(R.id.stockLauncherEnable);
        refreshButton = findViewById(R.id.stockLauncherRefresh);

        disableButton.setOnClickListener(v -> runAction(true));
        enableButton.setOnClickListener(v -> runAction(false));
        refreshButton.setOnClickListener(v -> {
            refreshStatus();
            statusView.setText(R.string.stock_launcher_status_refreshed);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!busy) {
            refreshStatus();
            if (getCurrentFocus() == null) {
                (detectedLaunchers.isEmpty() ? refreshButton : disableButton).requestFocus();
            }
        }
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        cancelHandle.cancel();
        if (worker != null) {
            worker.shutdownNow();
            worker = null;
        }
        super.onDestroy();
    }

    private void refreshStatus() {
        PackageManager pm = getPackageManager();
        Map<String, Boolean> states = new LinkedHashMap<>();
        for (String pkg : StockLauncherCatalog.knownLaunchers().keySet()) {
            try {
                states.put(pkg, isPackageEnabled(pm, pkg));
            } catch (PackageManager.NameNotFoundException ignored) {
                // Not installed on this TV.
            }
        }
        detectedLaunchers = StockLauncherCatalog.filterKnownLaunchers(states, getPackageName());
        renderDetectedLaunchers();
        updateButtonsEnabled();
    }

    private static boolean isPackageEnabled(PackageManager pm, String pkg)
            throws PackageManager.NameNotFoundException {
        ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
        int setting = pm.getApplicationEnabledSetting(pkg);
        return setting == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                || (setting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && ai.enabled);
    }

    private void renderDetectedLaunchers() {
        if (detectedLaunchers.isEmpty()) {
            detectedView.setText(R.string.stock_launcher_none_found);
            return;
        }
        String activeText = getString(R.string.debloat_status_active);
        String disabledText = getString(R.string.debloat_status_disabled);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < detectedLaunchers.size(); i++) {
            StockLauncherCatalog.Entry entry = detectedLaunchers.get(i);
            if (i > 0) sb.append('\n');
            sb.append(entry.displayName)
                    .append(" (").append(entry.packageName).append(") — ")
                    .append(entry.enabled ? activeText : disabledText);
        }
        detectedView.setText(sb.toString());
    }

    private void updateButtonsEnabled() {
        boolean hasTargets = !detectedLaunchers.isEmpty();
        boolean canRun = !busy && hasTargets;
        disableButton.setEnabled(canRun);
        enableButton.setEnabled(canRun);
        refreshButton.setEnabled(!busy);
        disableButton.setAlpha(canRun ? 1f : 0.45f);
        enableButton.setAlpha(canRun ? 1f : 0.45f);
        refreshButton.setAlpha(!busy ? 1f : 0.45f);
    }

    private boolean isOwnLauncherEnabled() {
        try {
            return isPackageEnabled(getPackageManager(), getPackageName());
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void runAction(boolean disabling) {
        if (busy || detectedLaunchers.isEmpty()) return;

        if (disabling && !isOwnLauncherEnabled()) {
            statusView.setText(R.string.stock_launcher_err_own_disabled);
            return;
        }

        final List<StockLauncherCatalog.Entry> targets = detectedLaunchers;
        final String ownPkg = getPackageName();
        final TextView focusReturn = disabling ? disableButton : enableButton;
        busy = true;
        updateButtonsEnabled();
        statusView.setText(R.string.stock_launcher_connecting);

        ExecutorService exec = worker;
        if (exec == null || exec.isShutdown()) {
            busy = false;
            updateButtonsEnabled();
            return;
        }

        exec.execute(() -> {
            AdbCrypto crypto = cachedCrypto;
            if (crypto == null) {
                try {
                    crypto = AdbCrypto.loadOrCreate(getFilesDir());
                    cachedCrypto = crypto;
                } catch (Exception e) {
                    postFinished(getString(R.string.stock_launcher_err_crypto, safeMessage(e)), focusReturn);
                    return;
                }
            }

            StringBuilder summary = new StringBuilder();
            boolean anyFailure = false;
            for (StockLauncherCatalog.Entry target : targets) {
                String cmd = disabling
                        ? StockLauncherCatalog.buildDisableCommand(target.packageName, ownPkg)
                        : StockLauncherCatalog.buildEnableCommand(target.packageName);
                LocalAdbClient.Result res = LocalAdbClient.runShellCommand(crypto, cmd, cancelHandle);
                if (!res.success) {
                    postFinished(formatAdbError(res), focusReturn);
                    return;
                }
                if (!StockLauncherCatalog.isPmOutputSuccess(res.output, disabling)) {
                    anyFailure = true;
                    if (summary.length() > 0) summary.append('\n');
                    summary.append(target.packageName).append(": ").append(res.output.trim());
                }
            }

            if (anyFailure) {
                postFinished(getString(R.string.stock_launcher_err_pm, summary.toString()), focusReturn);
            } else {
                postFinished(getString(disabling
                        ? R.string.stock_launcher_done_disabled
                        : R.string.stock_launcher_done_enabled), focusReturn);
            }
        });
    }

    private void postFinished(String message, TextView focusReturn) {
        mainHandler.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            busy = false;
            refreshStatus();
            statusView.setText(message);
            if (getCurrentFocus() == null) {
                (focusReturn.isEnabled() ? focusReturn : refreshButton).requestFocus();
            }
        });
    }

    private String formatAdbError(LocalAdbClient.Result res) {
        switch (res.errorType) {
            case CONNECTION_REFUSED:
                return getString(R.string.stock_launcher_err_refused);
            case AUTH_TIMEOUT:
                return getString(R.string.stock_launcher_err_auth_timeout);
            case PROTOCOL_ERROR:
                return getString(R.string.stock_launcher_err_protocol, res.errorDetail);
            case IO_ERROR:
            default:
                return getString(R.string.stock_launcher_err_io, res.errorDetail);
        }
    }

    private static String safeMessage(Exception e) {
        String msg = e.getMessage();
        return (msg == null || msg.isEmpty()) ? e.getClass().getSimpleName() : msg;
    }
}
