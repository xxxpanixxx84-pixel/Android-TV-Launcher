package com.gathin.tvhome;

import android.content.SharedPreferences;

import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Unit tests for {@link FocusBorderColor} persistence, lookup and veil/border helper logic. */
public class FocusBorderColorTest {

    @Test
    public void hasAllSixExpectedColors() {
        FocusBorderColor[] values = FocusBorderColor.values();
        assertEquals(6, values.length);
        assertEquals(FocusBorderColor.WHITE, FocusBorderColor.fromId("white"));
        assertEquals(FocusBorderColor.RED, FocusBorderColor.fromId("red"));
        assertEquals(FocusBorderColor.BLUE, FocusBorderColor.fromId("blue"));
        assertEquals(FocusBorderColor.YELLOW, FocusBorderColor.fromId("yellow"));
        assertEquals(FocusBorderColor.PURPLE, FocusBorderColor.fromId("purple"));
        assertEquals(FocusBorderColor.GREEN, FocusBorderColor.fromId("green"));
    }

    @Test
    public void lookupIsCaseInsensitiveAndFallsBackToWhite() {
        assertEquals(FocusBorderColor.RED, FocusBorderColor.fromId(" RED "));
        assertEquals(FocusBorderColor.PURPLE, FocusBorderColor.fromId("Purple"));
        assertEquals(FocusBorderColor.WHITE, FocusBorderColor.fromId(null));
        assertEquals(FocusBorderColor.WHITE, FocusBorderColor.fromId(""));
        assertEquals(FocusBorderColor.WHITE, FocusBorderColor.fromId("cyan"));
    }

    @Test
    public void prefsRoundTripAndNullSafety() {
        assertEquals(FocusBorderColor.WHITE, FocusBorderColor.load(null));
        FocusBorderColor.save(null, FocusBorderColor.RED);

        InMemoryPrefs prefs = new InMemoryPrefs();
        assertEquals(FocusBorderColor.WHITE, FocusBorderColor.load(prefs));

        for (FocusBorderColor color : FocusBorderColor.values()) {
            FocusBorderColor.save(prefs, color);
            assertEquals(color, FocusBorderColor.load(prefs));
        }

        FocusBorderColor.save(prefs, null);
        assertEquals(FocusBorderColor.WHITE, FocusBorderColor.load(prefs));
    }

    @Test
    public void veilAndGlowDisabledWhenAnimationsOff() {
        assertFalse(FocusBorderColor.shouldDrawVeil(Config.GLASS_DEFAULT, false));
        assertFalse(FocusBorderColor.shouldDrawVeil(Config.GLASS_RIM, false));
        assertFalse(FocusBorderColor.shouldDrawVeil(Config.GLASS_HALO, false));

        assertFalse(FocusBorderColor.shouldDrawGlow(Config.GLASS_DEFAULT, false));
        assertFalse(FocusBorderColor.shouldDrawGlow(Config.GLASS_RIM, false));
        assertFalse(FocusBorderColor.shouldDrawGlow(Config.GLASS_HALO, false));
    }

    @Test
    public void veilAndGlowRespectGlassStyleWhenAnimationsOn() {
        assertTrue(FocusBorderColor.shouldDrawVeil(Config.GLASS_DEFAULT, true));
        assertFalse(FocusBorderColor.shouldDrawVeil(Config.GLASS_RIM, true));
        assertFalse(FocusBorderColor.shouldDrawVeil(Config.GLASS_HALO, true));

        assertTrue(FocusBorderColor.shouldDrawGlow(Config.GLASS_DEFAULT, true));
        assertFalse(FocusBorderColor.shouldDrawGlow(Config.GLASS_RIM, true));
        assertTrue(FocusBorderColor.shouldDrawGlow(Config.GLASS_HALO, true));
    }

    @Test
    public void customColorsUseFullOpaqueRimAndCrispStroke() {
        assertEquals(0xCCFFFFFF, FocusBorderColor.WHITE.effectiveRimColor(true));
        assertEquals(0xE6FFFFFF, FocusBorderColor.WHITE.effectiveRimColor(false));
        assertEquals(1.5f, FocusBorderColor.WHITE.effectiveRimStrokeDp(true), 0.001f);
        assertEquals(2.0f, FocusBorderColor.WHITE.effectiveRimStrokeDp(false), 0.001f);

        for (FocusBorderColor color : FocusBorderColor.values()) {
            if (color == FocusBorderColor.WHITE) continue;
            assertEquals(color.argb(), color.effectiveRimColor(true));
            assertEquals(color.argb(), color.effectiveRimColor(false));
            assertEquals(0xFF000000, color.argb() & 0xFF000000);
            assertEquals(2.5f, color.effectiveRimStrokeDp(true), 0.001f);
            assertEquals(2.5f, color.effectiveRimStrokeDp(false), 0.001f);
        }
    }

    private static final class InMemoryPrefs implements SharedPreferences {
        private final Map<String, Object> map = new HashMap<>();

        @Override public Map<String, ?> getAll() { return new HashMap<>(map); }
        @Override public String getString(String key, String defValue) {
            Object v = map.get(key);
            return v instanceof String ? (String) v : defValue;
        }
        @Override public Set<String> getStringSet(String key, Set<String> defValues) { return defValues; }
        @Override public int getInt(String key, int defValue) { return defValue; }
        @Override public long getLong(String key, long defValue) { return defValue; }
        @Override public float getFloat(String key, float defValue) { return defValue; }
        @Override public boolean getBoolean(String key, boolean defValue) { return defValue; }
        @Override public boolean contains(String key) { return map.containsKey(key); }
        @Override public Editor edit() { return new MemEditor(); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

        private final class MemEditor implements Editor {
            private final Map<String, Object> pending = new HashMap<>();
            private final Set<String> removals = new HashSet<>();
            private boolean clear;

            @Override public Editor putString(String key, String value) { pending.put(key, value); return this; }
            @Override public Editor putStringSet(String key, Set<String> values) { return this; }
            @Override public Editor putInt(String key, int value) { pending.put(key, value); return this; }
            @Override public Editor putLong(String key, long value) { pending.put(key, value); return this; }
            @Override public Editor putFloat(String key, float value) { pending.put(key, value); return this; }
            @Override public Editor putBoolean(String key, boolean value) { pending.put(key, value); return this; }
            @Override public Editor remove(String key) { removals.add(key); return this; }
            @Override public Editor clear() { clear = true; return this; }
            @Override public boolean commit() { apply(); return true; }
            @Override public void apply() {
                if (clear) map.clear();
                for (String k : removals) map.remove(k);
                map.putAll(pending);
            }
        }
    }
}
