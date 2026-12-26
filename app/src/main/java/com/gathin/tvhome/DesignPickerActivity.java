package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Full-screen, remote-friendly gallery of the two built-in backgrounds (Ninja and Assassin's Creed storm). */
public final class DesignPickerActivity extends Activity {
    private LinearLayout designRow;
    private final List<Bitmap> previews = new ArrayList<>();

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_design_picker);
        designRow = findViewById(R.id.designRow);
        if (getResources().getBoolean(R.bool.rtl_menu_bar))
            findViewById(android.R.id.content).setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LauncherBackground selected = LauncherBackground.load(
                getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE));
        View focus = null;
        View previous = null;
        for (LauncherBackground background : LauncherBackground.values()) {
            View card = addCard(background, background == selected);
            if (previous != null) linkFocus(previous, card);
            previous = card;
            if (background == selected) focus = card;
        }
        if (focus == null) focus = designRow.getChildAt(0);
        if (focus != null) focus.requestFocus();
    }

    private View addCard(final LauncherBackground background, boolean selected) {
        View card = getLayoutInflater().inflate(R.layout.item_design_card, designRow, false);
        card.setId(View.generateViewId());
        ImageView preview = card.findViewById(R.id.designImage);
        DesignPreviews.roundCorners(preview);
        // Cap gallery thumbnails to ~960x540 so the 4K storm art is decoded at 1/4 size.
        Bitmap thumb = DesignPreviews.decode(getResources(), background, 960, 540);
        if (thumb != null) {
            previews.add(thumb);
            preview.setImageBitmap(thumb);
        }
        ((TextView) card.findViewById(R.id.designTitle)).setText(background.labelRes());
        ((TextView) card.findViewById(R.id.designDescription)).setText(background.descriptionRes());
        card.findViewById(R.id.designBadge).setVisibility(selected ? View.VISIBLE : View.GONE);
        card.setSelected(selected);
        card.setContentDescription(getString(background.labelRes())
                + (selected ? ", " + getString(R.string.design_selected) : ""));
        card.setOnFocusChangeListener((view, focused) ->
                view.animate().scaleX(focused ? 1.035f : 1f).scaleY(focused ? 1.035f : 1f)
                        .setDuration(150).start());
        card.setOnClickListener(v -> choose(background));
        designRow.addView(card);
        return card;
    }

    @Override
    protected void onDestroy() {
        if (designRow != null) designRow.removeAllViews();
        for (Bitmap b : previews) b.recycle();
        previews.clear();
        super.onDestroy();
    }

    private static void linkFocus(View left, View right) {
        left.setNextFocusRightId(right.getId());
        right.setNextFocusLeftId(left.getId());
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && designRow != null
                && (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT
                || event.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT)) {
            View focused = getCurrentFocus();
            boolean rtl = designRow.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            boolean forward = (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT) != rtl;
            for (int i = 0; i < designRow.getChildCount(); i++) {
                if (designRow.getChildAt(i) != focused) continue;
                int next = i + (forward ? 1 : -1);
                if (next >= 0 && next < designRow.getChildCount()) {
                    designRow.getChildAt(next).requestFocus();
                    return true;
                }
                break;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void choose(LauncherBackground background) {
        SharedPreferences preferences = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        if (LauncherBackground.load(preferences) != background) {
            LauncherBackground.save(preferences, background);
            preferences.edit().putLong(Config.SETTINGS_REVISION_KEY,
                    preferences.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
            setResult(RESULT_OK);
        }
        finish();
    }
}
