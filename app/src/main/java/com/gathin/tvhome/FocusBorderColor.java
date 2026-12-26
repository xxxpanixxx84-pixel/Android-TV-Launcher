package com.gathin.tvhome;

import android.content.SharedPreferences;

/**
 * Selectable focus border colours for app tiles (Dock, Grid and "+" tile).
 * Extensible: append new entries here and add their string labels to strings.xml.
 */
enum FocusBorderColor {
    WHITE("white", R.string.border_color_white, 0xFFFFFFFF),
    RED("red", R.string.border_color_red, 0xFFFF3B30),
    BLUE("blue", R.string.border_color_blue, 0xFF2979FF),
    YELLOW("yellow", R.string.border_color_yellow, 0xFFFFD600),
    PURPLE("purple", R.string.border_color_purple, 0xFFAA47FF),
    GREEN("green", R.string.border_color_green, 0xFF00E676);

    static final String PREFS_KEY = "focus_border_color";

    private final String id;
    private final int labelRes;
    private final int argb;

    FocusBorderColor(String id, int labelRes, int argb) {
        this.id = id;
        this.labelRes = labelRes;
        this.argb = argb;
    }

    String id() {
        return id;
    }

    int labelRes() {
        return labelRes;
    }

    int argb() {
        return argb;
    }

    int rgb() {
        return argb & 0xFFFFFF;
    }

    boolean isDefaultWhite() {
        return this == WHITE;
    }

    /** Whether the milky glass veil (fill + top sheen) should be drawn over the focused tile. */
    static boolean shouldDrawVeil(String glassStyle, boolean animationsEnabled) {
        if (!animationsEnabled) return false;
        return !Config.GLASS_RIM.equals(glassStyle) && !Config.GLASS_HALO.equals(glassStyle);
    }

    /** Whether the outer focus glow rings should be drawn around the focused tile. */
    static boolean shouldDrawGlow(String glassStyle, boolean animationsEnabled) {
        if (!animationsEnabled) return false;
        return shouldDrawVeil(glassStyle, true) || Config.GLASS_HALO.equals(glassStyle);
    }

    /** Effective rim ARGB colour when no temporary accent (such as reorder mode) overrides it. */
    int effectiveRimColor(boolean drawVeil) {
        if (!isDefaultWhite()) return argb;
        return drawVeil ? 0xCCFFFFFF : 0xE6FFFFFF;
    }

    /** Effective rim stroke width in dp. */
    float effectiveRimStrokeDp(boolean drawVeil) {
        if (!isDefaultWhite()) return 2.5f;
        return drawVeil ? 1.5f : 2.0f;
    }

    static FocusBorderColor fromId(String id) {
        if (id != null) {
            String trimmed = id.trim();
            for (FocusBorderColor color : values()) {
                if (color.id.equalsIgnoreCase(trimmed)) return color;
            }
        }
        return WHITE;
    }

    static FocusBorderColor load(SharedPreferences prefs) {
        if (prefs == null) return WHITE;
        return fromId(prefs.getString(PREFS_KEY, WHITE.id));
    }

    static void save(SharedPreferences prefs, FocusBorderColor color) {
        if (prefs == null) return;
        FocusBorderColor resolved = color != null ? color : WHITE;
        prefs.edit().putString(PREFS_KEY, resolved.id).apply();
    }
}
