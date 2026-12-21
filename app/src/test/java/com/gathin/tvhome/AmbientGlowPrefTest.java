package com.gathin.tvhome;

import android.content.SharedPreferences;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class AmbientGlowPrefTest {

    @Test
    public void defaultsToFalseAndNullSafe() {
        assertFalse(Config.isAmbientGlowEnabled(null));
        Config.setAmbientGlowEnabled(null, true); // must not throw

        FakePrefs prefs = new FakePrefs();
        assertFalse(Config.isAmbientGlowEnabled(prefs));
    }

    @Test
    public void togglesTrueAndFalsePersistedUnderAmbientGlowKey() {
        FakePrefs prefs = new FakePrefs();
        Config.setAmbientGlowEnabled(prefs, true);
        assertTrue(Config.isAmbientGlowEnabled(prefs));
        assertTrue(Boolean.TRUE.equals(prefs.values.get(Config.AMBIENT_GLOW_KEY)));

        Config.setAmbientGlowEnabled(prefs, false);
        assertFalse(Config.isAmbientGlowEnabled(prefs));
        assertTrue(Boolean.FALSE.equals(prefs.values.get(Config.AMBIENT_GLOW_KEY)));
    }

    private static final class FakePrefs implements SharedPreferences {
        final Map<String, Object> values = new HashMap<>();

        @Override public Map<String, ?> getAll() { return values; }
        @Override public String getString(String key, String defValue) {
            Object v = values.get(key);
            return v instanceof String ? (String) v : defValue;
        }
        @Override public Set<String> getStringSet(String key, Set<String> defValues) { return defValues; }
        @Override public int getInt(String key, int defValue) { return defValue; }
        @Override public long getLong(String key, long defValue) { return defValue; }
        @Override public float getFloat(String key, float defValue) { return defValue; }
        @Override public boolean getBoolean(String key, boolean defValue) {
            Object v = values.get(key);
            return v instanceof Boolean ? (Boolean) v : defValue;
        }
        @Override public boolean contains(String key) { return values.containsKey(key); }
        @Override public Editor edit() {
            return new Editor() {
                private final Map<String, Object> staged = new HashMap<>();
                @Override public Editor putString(String k, String v) { staged.put(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { staged.put(k, v); return this; }
                @Override public Editor putInt(String k, int v) { staged.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { staged.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { staged.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { staged.put(k, v); return this; }
                @Override public Editor remove(String k) { staged.remove(k); values.remove(k); return this; }
                @Override public Editor clear() { staged.clear(); values.clear(); return this; }
                @Override public boolean commit() { values.putAll(staged); return true; }
                @Override public void apply() { values.putAll(staged); }
            };
        }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    }
}
