package com.gathin.tvhome;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;

/**
 * The "+" tile's picker: a glass panel in the middle of the screen listing the installed apps that are not on
 * Home (name and icon, A to Z). OK on a row puts that app back on Home (LibraryApps, the same store the tile
 * menu's "Remove" writes) and closes the picker. With nothing to add, a short hint instead.
 */
final class AddAppsDialog {
    /** Labels and icons load off the UI thread, as in the app library. */
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor();

    private final Activity activity;
    private final Predicate<String> onHome;
    private final Set<String> excludedApps;
    private final Runnable changed;
    private final Runnable dismissed;
    private final boolean reducedMotion;
    private final float density;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinearLayout panel;
    private final LinearLayout rows;
    final PopupWindow popup;
    private boolean closed;

    AddAppsDialog(Activity activity, boolean reducedMotion, Predicate<String> onHome, Set<String> excludedApps,
                  Runnable changed, Runnable dismissed) {
        this.activity = activity;
        this.reducedMotion = reducedMotion;
        this.onHome = onHome;
        this.excludedApps = excludedApps;
        this.changed = changed;
        this.dismissed = dismissed;
        density = activity.getResources().getDisplayMetrics().density;
        boolean rtl = activity.getResources().getBoolean(R.bool.rtl_menu_bar);

        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        panel.setBackgroundResource(R.drawable.glass_panel);
        panel.setPadding(dp(10), dp(12), dp(10), dp(10));

        TextView title = new TextView(activity);
        title.setText(R.string.add_app_title);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(18);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(8), dp(2), dp(8), dp(10));
        panel.addView(title, new LinearLayout.LayoutParams(-1, -2));

        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(rows, new ScrollView.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, -2));

        View decor = activity.getWindow().getDecorView();
        int width = Math.min(dp(420), Math.max(dp(240), decor.getWidth() - dp(64)));
        popup = new PopupWindow(panel, width, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setAnimationStyle(0);
        popup.setOnDismissListener(() -> {
            if (closed) return;
            closed = true;
            dismissed.run();
        });
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    void close() {
        if (popup.isShowing()) popup.dismiss();
        else if (!closed) {
            closed = true;
            dismissed.run();
        }
    }

    void show() {
        PackageManager pm = activity.getPackageManager();
        String self = activity.getPackageName();
        LOADER.execute(() -> {
            Map<String, ResolveInfo> unique = new LinkedHashMap<>();
            // TV apps first, then phone apps that only have a LAUNCHER entry.
            for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
                for (ResolveInfo info : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
                    if (info.activityInfo == null || !info.activityInfo.exported) continue;
                    String pkg = info.activityInfo.packageName;
                    if (!unique.containsKey(pkg)) unique.put(pkg, info);
                }
            }
            List<HomeAddCandidates.App> installed = new ArrayList<>();
            Map<String, Drawable> icons = new HashMap<>();
            Set<String> home = new java.util.HashSet<>();
            for (Map.Entry<String, ResolveInfo> e : unique.entrySet()) {
                String pkg = e.getKey();
                String label;
                try { label = Cards.cleanLabel(String.valueOf(e.getValue().loadLabel(pm)), pkg); }
                catch (RuntimeException unavailable) { label = pkg; }
                installed.add(new HomeAddCandidates.App(pkg, label));
                try { icons.put(pkg, e.getValue().loadIcon(pm)); }
                catch (RuntimeException unavailable) { /* row without an icon */ }
                if (onHome.test(pkg)) home.add(pkg);
            }
            List<HomeAddCandidates.App> missing = HomeAddCandidates.missing(installed, home, self, excludedApps,
                    Collator.getInstance(activity.getResources().getConfiguration().getLocales().get(0)));
            main.post(() -> {
                if (closed || activity.isFinishing() || activity.isDestroyed()) return;
                if (missing.isEmpty()) {
                    Toast.makeText(activity, R.string.add_app_all_shown, Toast.LENGTH_SHORT).show();
                    close();
                    return;
                }
                fill(missing, icons);
                reveal();
            });
        });
    }

    private void fill(List<HomeAddCandidates.App> missing, Map<String, Drawable> icons) {
        rows.removeAllViews();
        for (HomeAddCandidates.App app : missing) {
            View row = activity.getLayoutInflater().inflate(R.layout.item_input, rows, false);
            ImageView icon = row.findViewById(R.id.icon);
            Drawable d = icons.get(app.pkg);
            icon.setImageTintList(null);
            if (d != null) icon.setImageDrawable(d);
            else icon.setImageResource(R.drawable.ic_apps);
            ViewGroup.LayoutParams ilp = icon.getLayoutParams();
            ilp.width = ilp.height = dp(28);
            icon.setLayoutParams(ilp);
            row.findViewById(R.id.dot).setVisibility(View.GONE);
            row.findViewById(R.id.status).setVisibility(View.GONE);
            ((TextView) row.findViewById(R.id.title)).setText(app.label);
            row.setContentDescription(app.label);
            row.setOnClickListener(v -> add(app.pkg));
            // Swallow key repeats of OK so a held OK does not add and then act on Home behind the picker.
            row.setOnKeyListener((v, code, event) -> (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER)
                    && event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() > 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(46));
            lp.topMargin = dp(2);
            rows.addView(row, lp);
        }
        // Keep the panel on screen: at most about two thirds of the screen height, the rest scrolls.
        int maxRows = Math.max(3, (int) (activity.getWindow().getDecorView().getHeight() * 0.66f / dp(48)) - 1);
        if (missing.size() > maxRows) {
            View scroll = (View) rows.getParent();
            scroll.getLayoutParams().height = maxRows * dp(48);
        }
    }

    private void add(String pkg) {
        if (LibraryApps.save(activity, pkg, true)) {
            changed.run();
        } else {
            Toast.makeText(activity, R.string.library_save_failed, Toast.LENGTH_LONG).show();
        }
        close();
    }

    private void reveal() {
        popup.showAtLocation(activity.getWindow().getDecorView(), Gravity.CENTER, 0, 0);
        View container = panel.getRootView();
        if (container.getLayoutParams() instanceof WindowManager.LayoutParams) {
            WindowManager.LayoutParams params = (WindowManager.LayoutParams) container.getLayoutParams();
            params.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            params.dimAmount = 0.55f;
            activity.getWindowManager().updateViewLayout(container, params);
        }
        panel.setAlpha(0f);
        panel.animate().alpha(1f).setDuration(reducedMotion ? Motion.REDUCED_MS : 180).start();
        if (rows.getChildCount() > 0) rows.getChildAt(0).requestFocus();
    }
}
