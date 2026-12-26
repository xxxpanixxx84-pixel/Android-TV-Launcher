package com.gathin.tvhome;

import android.content.SharedPreferences;

/**
 * Built-in animated launcher backgrounds selectable from LauncherSettingsActivity.
 * Extensible: append new entries here and wire their view + label in MainActivity/LauncherSettingsActivity.
 */
enum LauncherBackground {
    NINJA("ninja", R.string.background_ninja, R.string.background_ninja_description),
    STORM("storm_heavy", R.string.background_storm, R.string.background_storm_description);

    static final String PREFS_KEY = "launcher_background";

    private final String id;
    private final int labelRes;
    private final int descriptionRes;

    LauncherBackground(String id, int labelRes, int descriptionRes) {
        this.id = id;
        this.labelRes = labelRes;
        this.descriptionRes = descriptionRes;
    }

    String id() {
        return id;
    }

    int labelRes() {
        return labelRes;
    }

    int descriptionRes() {
        return descriptionRes;
    }

    boolean isStorm() {
        return this == STORM;
    }

    static LauncherBackground fromId(String id) {
        if (id != null) {
            if ("storm".equals(id) || "storm_heavy".equals(id)) {
                return STORM;
            }
            for (LauncherBackground bg : values()) {
                if (bg.id.equals(id)) return bg;
            }
        }
        return NINJA;
    }

    static LauncherBackground load(SharedPreferences prefs) {
        if (prefs == null) return NINJA;
        return fromId(prefs.getString(PREFS_KEY, NINJA.id));
    }

    static void save(SharedPreferences prefs, LauncherBackground background) {
        if (prefs == null) return;
        LauncherBackground resolved = background != null ? background : NINJA;
        prefs.edit().putString(PREFS_KEY, resolved.id).apply();
    }
}
