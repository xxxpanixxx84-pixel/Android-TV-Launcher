package com.gathin.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class DebloatCatalogTest {

    private static final String OWN_PKG = "com.gathin.tvhome";

    @Test
    public void recognizesCuratedSonyAndAndroidTvBloatware() {
        assertTrue(DebloatCatalog.isKnownBloatware("com.google.android.tvlauncher"));
        assertTrue(DebloatCatalog.isKnownBloatware("com.google.android.tvrecommendations"));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.braviasyncservice"));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.sonyshelf"));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.livingdecor"));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.promos"));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.scrums"));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.tvx.search"));
        assertTrue(DebloatCatalog.isKnownBloatware("com.google.android.videos"));
        assertTrue(DebloatCatalog.isKnownBloatware("com.android.dreams.basic"));
        assertTrue(DebloatCatalog.isKnownBloatware("com.google.android.marvin.talkback"));

        assertFalse(DebloatCatalog.isKnownBloatware(OWN_PKG));
        assertFalse(DebloatCatalog.isKnownBloatware("com.netflix.ninja"));
        assertFalse(DebloatCatalog.isKnownBloatware(null));
    }

    @Test
    public void protectsCriticalCoreAndOwnPackage() {
        assertTrue(DebloatCatalog.isProtectedCore("android", OWN_PKG));
        assertTrue(DebloatCatalog.isProtectedCore("com.android.systemui", OWN_PKG));
        assertTrue(DebloatCatalog.isProtectedCore("com.android.tv.settings", OWN_PKG));
        assertTrue(DebloatCatalog.isProtectedCore(OWN_PKG, OWN_PKG));
        assertTrue(DebloatCatalog.isProtectedCore("", OWN_PKG));
        assertTrue(DebloatCatalog.isProtectedCore(null, OWN_PKG));

        assertFalse(DebloatCatalog.isProtectedCore("com.sony.dtv.promos", OWN_PKG));
    }

    @Test
    public void classifiesEnabledAndDisabledStatesAccurately() {
        assertFalse(DebloatCatalog.isDisabled(0, true));  // DEFAULT + enabled
        assertFalse(DebloatCatalog.isDisabled(1, true));  // ENABLED + enabled
        assertTrue(DebloatCatalog.isDisabled(0, false));  // appEnabled == false
        assertTrue(DebloatCatalog.isDisabled(DebloatCatalog.STATE_DISABLED, true));
        assertTrue(DebloatCatalog.isDisabled(DebloatCatalog.STATE_DISABLED_USER, true));
        assertTrue(DebloatCatalog.isDisabled(DebloatCatalog.STATE_DISABLED_UNTIL_USED, true));
    }

    @Test
    public void filtersKnownVsAllSystemModesSafely() {
        // Known bloatware mode: only curated packages
        assertTrue(DebloatCatalog.includeInMode("com.sony.dtv.promos", true, OWN_PKG, false));
        assertFalse(DebloatCatalog.includeInMode("com.vendor.random.systemapp", true, OWN_PKG, false));
        assertFalse(DebloatCatalog.includeInMode("com.android.systemui", true, OWN_PKG, false));
        assertFalse(DebloatCatalog.includeInMode(OWN_PKG, true, OWN_PKG, false));

        // All system apps mode: any non-protected system app, excluding user apps & protected core
        assertTrue(DebloatCatalog.includeInMode("com.vendor.random.systemapp", true, OWN_PKG, true));
        assertFalse(DebloatCatalog.includeInMode("com.user.installed.app", false, OWN_PKG, true));
        assertFalse(DebloatCatalog.includeInMode("com.android.tv.settings", true, OWN_PKG, true));
        assertFalse(DebloatCatalog.includeInMode(OWN_PKG, true, OWN_PKG, true));
    }

    @Test
    public void sortsEntriesAlphabeticallyCaseInsensitive() {
        List<DebloatCatalog.Entry> list = Arrays.asList(
                new DebloatCatalog.Entry("com.z", "Zebra", false),
                new DebloatCatalog.Entry("com.a", "alpha", true),
                new DebloatCatalog.Entry("com.b", "Beta", false)
        );
        DebloatCatalog.sortEntries(list);
        assertEquals("alpha", list.get(0).label);
        assertEquals("Beta", list.get(1).label);
        assertEquals("Zebra", list.get(2).label);
    }
}
