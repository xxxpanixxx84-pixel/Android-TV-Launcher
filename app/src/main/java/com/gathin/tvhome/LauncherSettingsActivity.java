package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Remote-friendly settings owned by the launcher; TV settings have their own top-bar button on Home. */
public final class LauncherSettingsActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    private SharedPreferences choices;
    private final TextView[] columnChoices = new TextView[4];
    private final TextView[] rowChoices = new TextView[4];
    private static final int[] DOCK_OPACITIES = {100, 70, 50, 30};
    private final TextView[] dockChoices = new TextView[DOCK_OPACITIES.length];
    private View designCard;
    private ImageView designPreview;
    private TextView wallpaperChoice;
    private Bitmap designPreviewBitmap;
    private LauncherBackground designPreviewBackground;
    private GradientDrawable borderSwatch;
    private TextView ambientGlowChoice;
    private boolean ambientGlowEnabled;
    private TextView animationsChoice;
    private TextView advancedChoice;
    private TextView focusBorderColorChoice;
    private TextView followThemeChoice;
    private AlertDialog activeDialog;
    private TextView openOnStartChoice;
    private int columns;
    private int rowsBelowDock;
    private int dockOpacity;
    private boolean animations;
    private boolean advancedEffects;
    private FocusBorderColor focusBorderColor;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_launcher_settings);
        choices = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        Config config = Config.load(this);
        columns = config.columns;
        rowsBelowDock = config.rowsBelowDock;
        dockOpacity = config.dockOpacity;
        animations = config.animations;
        advancedEffects = config.animations && config.advancedEffects;
        ambientGlowEnabled = Config.isAmbientGlowEnabled(choices);
        focusBorderColor = FocusBorderColor.load(choices);

        int[] ids = {R.id.columns4, R.id.columns5, R.id.columns6, R.id.columns7};
        for (int i = 0; i < ids.length; i++) {
            final int value = i + 4;
            columnChoices[i] = findViewById(ids[i]);
            columnChoices[i].setOnClickListener(v -> {
                if (columns == value) return;
                columns = value;
                choices.edit().putInt("columns", value).apply();
                changed();
                refresh();
            });
        }
        int[] rowIds = {R.id.rows0, R.id.rows1, R.id.rows2, R.id.rows3};
        for (int i = 0; i < rowIds.length; i++) {
            final int value = i;
            rowChoices[i] = findViewById(rowIds[i]);
            rowChoices[i].setOnClickListener(v -> {
                if (rowsBelowDock == value) return;
                rowsBelowDock = value;
                choices.edit().putInt(Config.ROWS_BELOW_DOCK_KEY, value).apply();
                changed();
                refresh();
            });
        }
        int[] dockIds = {R.id.dock100, R.id.dock70, R.id.dock50, R.id.dock30};
        for (int i = 0; i < dockIds.length; i++) {
            final int value = DOCK_OPACITIES[i];
            dockChoices[i] = findViewById(dockIds[i]);
            dockChoices[i].setOnClickListener(v -> {
                if (dockOpacity == value) return;
                dockOpacity = value;
                choices.edit().putInt(Config.DOCK_OPACITY_KEY, value).apply();
                changed();
                refresh();
            });
        }
        // Mirror text alignment without globally opting the launcher into RTL. Numeric rows
        // still need explicit ordering in Android's no-supportsRtl compatibility mode.
        if (getResources().getBoolean(R.bool.rtl_menu_bar))
            findViewById(android.R.id.content).setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (getResources().getBoolean(R.bool.rtl_app_grid)) {
            reverseRow(columnChoices);
            reverseRow(rowChoices);
            reverseRow(dockChoices);
        }
        designCard = findViewById(R.id.designCard);
        designPreview = findViewById(R.id.designPreview);
        wallpaperChoice = findViewById(R.id.wallpaperChoice);
        DesignPreviews.roundCorners(designPreview);
        designCard.setOnClickListener(v -> open(new Intent(this, DesignPickerActivity.class)));
        ambientGlowChoice = findViewById(R.id.ambientGlowChoice);
        ambientGlowChoice.setOnClickListener(v -> {
            ambientGlowEnabled = !ambientGlowEnabled;
            Config.setAmbientGlowEnabled(choices, ambientGlowEnabled);
            changed();
            refresh();
        });
        animationsChoice = findViewById(R.id.animationsChoice);
        animationsChoice.setOnClickListener(v -> {
            animations = !animations;
            if (!animations) advancedEffects = false;
            choices.edit().putBoolean("animations", animations)
                    .putBoolean("advanced_effects", advancedEffects).apply();
            changed();
            refresh();
        });
        advancedChoice = findViewById(R.id.advancedChoice);
        advancedChoice.setOnClickListener(v -> {
            if (advancedEffects) {
                setAdvanced(false);
            } else {
                showTrackedDialog(new AlertDialog.Builder(this)
                        .setTitle(R.string.advanced_effects)
                        .setMessage(R.string.advanced_effects_warning)
                        .setPositiveButton(R.string.enable, (dialog, which) -> setAdvanced(true))
                        .setNegativeButton(android.R.string.cancel, null)
                        .create());
            }
        });
        focusBorderColorChoice = findViewById(R.id.focusBorderColorChoice);
        focusBorderColorChoice.setOnClickListener(v -> showFocusBorderColorPicker());
        openOnStartChoice = findViewById(R.id.openOnStartChoice);
        if (config.openOnStartChoice) {
            openOnStartChoice.setVisibility(View.VISIBLE);
            openOnStartChoice.setOnClickListener(v -> showOpenOnStartPicker());
        }
        followThemeChoice = findViewById(R.id.followThemeChoice);
        followThemeChoice.setOnClickListener(v -> {
            if (!hasOnTvChoices()) return;
            choices.edit().remove("columns").remove(Config.ROWS_BELOW_DOCK_KEY).remove("animations")
                    .remove("advanced_effects").remove(Config.WALLPAPER_CHOICE_KEY)
                    .remove(Config.DOCK_OPACITY_KEY).remove(OpenOnStart.KEY).apply();
            Config current = Config.load(this);
            columns = current.columns;
            rowsBelowDock = current.rowsBelowDock;
            dockOpacity = current.dockOpacity;
            animations = current.animations;
            advancedEffects = current.animations && current.advancedEffects;
            changed();
            refresh();
        });
        findViewById(R.id.debloatChoice).setOnClickListener(v ->
                open(new Intent(this, DebloatAssistantActivity.class)));
        findViewById(R.id.stockLauncherChoice).setOnClickListener(v ->
                open(new Intent(this, StockLauncherActivity.class)));
        refresh();
        designCard.requestFocus();
    }

    private void reverseRow(TextView[] views) {
        LinearLayout row = (LinearLayout) views[0].getParent();
        row.removeAllViews();
        for (int i = views.length - 1; i >= 0; i--) row.addView(views[i]);
    }

    private void showFocusBorderColorPicker() {
        if (isFinishing() || isDestroyed()) return;
        LayoutInflater inflater = LayoutInflater.from(this);
        View content = inflater.inflate(R.layout.dialog_focus_border_color, null);
        LinearLayout list = content.findViewById(R.id.borderColorList);
        TextView cancelBtn = content.findViewById(R.id.borderColorCancel);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.focus_border_color_title)
                .setView(content)
                .create();

        int strokePx = Math.max(1, Math.round(getResources().getDisplayMetrics().density));
        View selectedRow = null;
        FocusBorderColor[] all = FocusBorderColor.values();
        for (int i = 0; i < all.length; i++) {
            final FocusBorderColor option = all[i];
            View row = inflater.inflate(R.layout.item_focus_border_color, list, false);
            if (i == 0) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
                lp.topMargin = 0;
                row.setLayoutParams(lp);
            }
            View swatch = row.findViewById(R.id.borderColorSwatch);
            TextView label = row.findViewById(R.id.borderColorLabel);
            TextView check = row.findViewById(R.id.borderColorCheck);

            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(option.argb());
            circle.setStroke(strokePx, option.isDefaultWhite() ? 0x99808080 : 0x66FFFFFF);
            swatch.setBackground(circle);

            label.setText(option.labelRes());
            boolean isCurrent = option == focusBorderColor;
            row.setSelected(isCurrent);
            if (isCurrent) {
                check.setText("\u2713");
                check.setVisibility(View.VISIBLE);
                selectedRow = row;
            }
            row.setOnClickListener(v -> {
                dialog.dismiss();
                if (option == focusBorderColor) return;
                focusBorderColor = option;
                FocusBorderColor.save(choices, option);
                changed();
                refresh();
            });
            list.addView(row);
        }
        cancelBtn.setOnClickListener(v -> dialog.dismiss());

        showTrackedDialog(dialog);
        if (selectedRow != null) {
            selectedRow.requestFocus();
        }
    }

    private void showTrackedDialog(AlertDialog dialog) {
        dismissActiveDialog();
        dialog.setOnDismissListener(d -> {
            if (activeDialog == dialog) activeDialog = null;
        });
        activeDialog = dialog;
        dialog.show();
    }

    private void dismissActiveDialog() {
        if (activeDialog != null) {
            if (activeDialog.isShowing()) activeDialog.dismiss();
            activeDialog = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Coming back from the design gallery: show the newly chosen background right away.
        if (choices != null && designCard != null) refresh();
    }

    @Override
    protected void onDestroy() {
        dismissActiveDialog();
        releaseDesignPreview();
        super.onDestroy();
    }

    private void releaseDesignPreview() {
        if (designPreview != null) designPreview.setImageDrawable(null);
        if (designPreviewBitmap != null) {
            designPreviewBitmap.recycle();
            designPreviewBitmap = null;
        }
        designPreviewBackground = null;
    }

    /** Settings card thumbnail (~480x270 px), decoded again only when the chosen background changed. */
    private void updateDesignPreview(LauncherBackground background) {
        if (designPreviewBackground == background && designPreviewBitmap != null) return;
        releaseDesignPreview();
        designPreviewBitmap = DesignPreviews.decode(getResources(), background, 480, 270);
        designPreviewBackground = background;
        designPreview.setImageBitmap(designPreviewBitmap);
    }


    /** Off, then every app with a TV entry point by name. Saved at once; it is read on the next boot. */
    private void showOpenOnStartPicker() {
        PackageManager pm = getPackageManager();
        List<String[]> apps = new ArrayList<>();
        Intent tv = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(tv, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            boolean seen = false;
            for (String[] a : apps) seen |= a[1].equals(pkg);
            if (!seen) apps.add(new String[]{r.loadLabel(pm).toString(), pkg});
        }
        Collections.sort(apps, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        String[] labels = new String[apps.size() + 1];
        labels[0] = getString(R.string.off);
        String current = choices.getString(OpenOnStart.KEY, "");
        int checked = 0;
        for (int i = 0; i < apps.size(); i++) {
            labels[i + 1] = apps.get(i)[0];
            if (apps.get(i)[1].equals(current)) checked = i + 1;
        }
        showTrackedDialog(new AlertDialog.Builder(this)
                .setTitle(R.string.open_on_start_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == 0) choices.edit().remove(OpenOnStart.KEY).apply();
                    else {
                        OpenOnStart.skipThisBoot(this);
                        choices.edit().putString(OpenOnStart.KEY, apps.get(which - 1)[1]).apply();
                    }
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    /** The picked app's name, its package when it is gone, or Off. */
    private String openOnStartLabel() {
        String pkg = choices.getString(OpenOnStart.KEY, "");
        if (pkg.isEmpty()) return getString(R.string.off);
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }


    /**
     * A choice was saved. Home rebuilds when it next resumes because the change count moved, whether these
     * settings are left with Back or with the remote's Home button (which cancels the activity result).
     */
    private void changed() {
        setResult(RESULT_OK);
        choices.edit().putLong(Config.SETTINGS_REVISION_KEY,
                choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
    }

    /** Small colour dot at the end of the Rahmenfarbe row showing the current focus border colour. */
    private void updateBorderSwatch() {
        float density = getResources().getDisplayMetrics().density;
        if (borderSwatch == null) {
            borderSwatch = new GradientDrawable();
            borderSwatch.setShape(GradientDrawable.OVAL);
            int size = Math.round(22 * density);
            borderSwatch.setSize(size, size);
            focusBorderColorChoice.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, borderSwatch, null);
        }
        borderSwatch.setColor(focusBorderColor.argb());
        borderSwatch.setStroke(Math.max(1, Math.round(density)),
                focusBorderColor.isDefaultWhite() ? 0x99808080 : 0x66FFFFFF);
    }

    private void setAdvanced(boolean enabled) {
        advancedEffects = enabled;
        choices.edit().putBoolean("advanced_effects", enabled).apply();
        changed();
        refresh();
    }

    private void refresh() {
        for (int i = 0; i < columnChoices.length; i++) {
            columnChoices[i].setSelected(columns == i + 4);
        }
        for (int i = 0; i < rowChoices.length; i++) {
            rowChoices[i].setSelected(rowsBelowDock == i);
        }
        for (int i = 0; i < dockChoices.length; i++) {
            dockChoices[i].setSelected(dockOpacity == DOCK_OPACITIES[i]);
        }
        animationsChoice.setText(getString(R.string.animations_state,
                getString(animations ? R.string.on : R.string.off)));
        advancedChoice.setText(getString(R.string.advanced_effects_state,
                getString(advancedEffects ? R.string.on : R.string.off)));
        advancedChoice.setEnabled(animations);
        advancedChoice.setAlpha(animations ? 1f : 0.5f);
        focusBorderColorChoice.setText(getString(R.string.focus_border_color_state,
                getString(focusBorderColor.labelRes())));
        updateBorderSwatch();
        LauncherBackground bgCurrent = LauncherBackground.load(choices);
        wallpaperChoice.setText(getString(R.string.design_state, getString(bgCurrent.labelRes())));
        updateDesignPreview(bgCurrent);
        ambientGlowChoice.setText(ambientGlowEnabled ? R.string.ambient_glow_on : R.string.ambient_glow_off);
        openOnStartChoice.setText(getString(R.string.open_on_start_state, openOnStartLabel()));
        followThemeChoice.setSelected(!hasOnTvChoices());
    }

    private boolean hasOnTvChoices() {
        return choices.contains("columns") || choices.contains(Config.ROWS_BELOW_DOCK_KEY)
                || choices.contains("animations") || choices.contains("advanced_effects")
                || choices.contains(Config.WALLPAPER_CHOICE_KEY) || choices.contains(Config.DOCK_OPACITY_KEY)
                || choices.contains(OpenOnStart.KEY);
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
        }
    }
}
