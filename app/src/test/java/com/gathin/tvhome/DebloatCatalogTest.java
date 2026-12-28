package com.gathin.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public final class DebloatCatalogTest {
    private static final String OWN_PKG = "dev.nextechquantum.ninjatvhome";

    @Test
    public void identifiesKnownBloatware() {
        assertTrue(DebloatCatalog.isKnownBloatware("com.google.android.tvlauncher", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.google.android.tvrecommendations", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.braviasyncservice", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.sonyshelf", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.livingdecor", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.promos", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.scrums", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.sony.dtv.tvx.search", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.google.android.videos", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.android.dreams.basic", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.google.android.marvin.talkback", OWN_PKG));
        assertTrue(DebloatCatalog.isKnownBloatware("com.android.printspooler", OWN_PKG));

        assertFalse(DebloatCatalog.isKnownBloatware(OWN_PKG, OWN_PKG));
        assertFalse(DebloatCatalog.isKnownBloatware("com.netflix.ninja", OWN_PKG));
        assertFalse(DebloatCatalog.isKnownBloatware(null, OWN_PKG));
    }

    @Test
    public void protectsBrickCriticalPackagesAndAllowsBloatware() {
        String[] critical = {
            OWN_PKG,
            "com.example.customown",
            "android",
            "com.android.systemui",
            "com.android.tv.settings",
            "com.android.settings",
            "com.android.providers.settings",
            "com.android.shell",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.keychain",
            "com.android.inputmethod.latin",
            "com.google.android.inputmethod.latin",
            "",
            null
        };
        for (String pkg : critical) {
            assertTrue("Expected critical protection for " + pkg,
                    DebloatCatalog.isProtectedCriticalPackage(pkg, "com.example.customown"));
        }

        // Print spooler & regular bloatware must NOT be blocked
        assertFalse(DebloatCatalog.isProtectedCriticalPackage("com.android.printspooler", OWN_PKG));
        assertFalse(DebloatCatalog.isProtectedCriticalPackage("com.sony.dtv.promos", OWN_PKG));
        assertFalse(DebloatCatalog.isProtectedCriticalPackage("com.google.android.videos", OWN_PKG));
    }

    @Test
    public void buildsValidAdbCommandsAndRejectsProtectedOrInjectedPackages() {
        assertEquals(
                "pm disable-user --user 0 com.android.printspooler",
                DebloatCatalog.buildDisableCommand("com.android.printspooler", OWN_PKG));
        assertEquals(
                "pm enable com.android.printspooler",
                DebloatCatalog.buildEnableCommand("com.android.printspooler"));

        String[] forbiddenDisable = {
            OWN_PKG,
            "com.example.customown",
            "android",
            "com.android.systemui",
            "com.android.tv.settings",
            "com.android.settings",
            "com.android.providers.settings",
            "com.android.shell",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller"
        };
        for (String pkg : forbiddenDisable) {
            try {
                DebloatCatalog.buildDisableCommand(pkg, "com.example.customown");
                fail("Expected refusal to disable " + pkg);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }

        String[] invalidNames = {
            null,
            "",
            "com.android.printspooler; reboot",
            "com.android.printspooler && id",
            "com.android.printspooler\nreboot",
            "$(reboot)",
            "pkg with spaces"
        };
        for (String bad : invalidNames) {
            assertFalse("Should be invalid: " + bad, DebloatCatalog.isValidPackageName(bad));
            try {
                DebloatCatalog.buildDisableCommand(bad, OWN_PKG);
                fail("Expected IllegalArgumentException for disable " + bad);
            } catch (IllegalArgumentException expected) {
                // ok
            }
            try {
                DebloatCatalog.buildEnableCommand(bad);
                fail("Expected IllegalArgumentException for enable " + bad);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
    }

    @Test
    public void parsesPmOutputsAccurately() {
        assertTrue(DebloatCatalog.isPmOutputSuccess(
                "Package com.android.printspooler new state: disabled-user\n", true));
        assertTrue(DebloatCatalog.isPmOutputSuccess(
                "Package com.android.printspooler new state: enabled\n", false));
        assertFalse(DebloatCatalog.isPmOutputSuccess(
                "SecurityException: Shell cannot change component state", true));
        assertFalse(DebloatCatalog.isPmOutputSuccess(
                "Error: Unknown package: com.android.printspooler", false));
    }

    @Test
    public void detectsDisabledStates() {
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
        DebloatCatalog.Mode known = DebloatCatalog.Mode.KNOWN;
        assertTrue(DebloatCatalog.includeInMode("com.sony.dtv.promos", true, false, OWN_PKG, known, null, DebloatCatalog.recommendationFor("com.sony.dtv.promos", OWN_PKG)));
        assertTrue(DebloatCatalog.includeInMode("com.android.printspooler", true, true, OWN_PKG, known, null, DebloatCatalog.recommendationFor("com.android.printspooler", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.vendor.random.systemapp", true, false, OWN_PKG, known, null, DebloatCatalog.recommendationFor("com.vendor.random.systemapp", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.android.systemui", true, false, OWN_PKG, known, null, DebloatCatalog.recommendationFor("com.android.systemui", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.android.shell", true, false, OWN_PKG, known, null, DebloatCatalog.recommendationFor("com.android.shell", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode(OWN_PKG, true, false, OWN_PKG, known, null, DebloatCatalog.recommendationFor(OWN_PKG, OWN_PKG)));

        // All system apps mode: any non-protected system app, excluding user apps & protected core
        DebloatCatalog.Mode all = DebloatCatalog.Mode.ALL_SYSTEM;
        assertTrue(DebloatCatalog.includeInMode("com.vendor.random.systemapp", true, false, OWN_PKG, all, null, DebloatCatalog.recommendationFor("com.vendor.random.systemapp", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.user.installed.app", false, false, OWN_PKG, all, null, DebloatCatalog.recommendationFor("com.user.installed.app", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.android.tv.settings", true, false, OWN_PKG, all, null, DebloatCatalog.recommendationFor("com.android.tv.settings", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.android.shell", true, false, OWN_PKG, all, null, DebloatCatalog.recommendationFor("com.android.shell", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode(OWN_PKG, true, false, OWN_PKG, all, null, DebloatCatalog.recommendationFor(OWN_PKG, OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.android.vending", true, false, OWN_PKG, all, null, DebloatCatalog.recommendationFor("com.android.vending", OWN_PKG)));
    }

    @Test
    public void sortsEntriesAlphabeticallyCaseInsensitive() {
        List<DebloatCatalog.Entry> list = Arrays.asList(
                new DebloatCatalog.Entry("com.z", "Zebra", false, null),
                new DebloatCatalog.Entry("com.a", "alpha", true, null),
                new DebloatCatalog.Entry("com.b", "Beta", false, null)
        );
        DebloatCatalog.sortEntries(list);
        assertEquals("alpha", list.get(0).label);
        assertEquals("Beta", list.get(1).label);
        assertEquals("Zebra", list.get(2).label);
    }

    @Test
    public void detectsAirPlayAndHomeKitIncludingPatternVariants() {
        for (String pkg : new String[] {
                "com.sony.dtv.airplay", "com.sony.dtv.airplayservice", "com.apple.airplay",
                "com.vendor.AirPlayReceiver", "com.sony.dtv.homekit", "com.example.homekit.bridge"}) {
            DebloatCatalog.Recommendation rec = DebloatCatalog.recommendationFor(pkg, OWN_PKG);
            assertTrue("Expected recommendation for " + pkg, rec != null);
            assertEquals(pkg, DebloatCatalog.Tier.SAFE, rec.tier);
            assertTrue(rec.descriptionRes != 0);
        }
        assertEquals(R.string.debloat_desc_airplay,
                DebloatCatalog.recommendationFor("com.sony.dtv.airplay", OWN_PKG).descriptionRes);
        assertEquals(R.string.debloat_desc_homekit,
                DebloatCatalog.recommendationFor("com.sony.dtv.homekit", OWN_PKG).descriptionRes);
    }

    @Test
    public void assignsSafeAndOptionalTiers() {
        assertEquals(DebloatCatalog.Tier.SAFE,
                DebloatCatalog.recommendationFor("com.android.printspooler", OWN_PKG).tier);
        assertEquals(DebloatCatalog.Tier.SAFE,
                DebloatCatalog.recommendationFor("com.miui.analytics", OWN_PKG).tier);
        assertEquals(DebloatCatalog.Tier.OPTIONAL,
                DebloatCatalog.recommendationFor("com.sony.dtv.braviasyncservice", OWN_PKG).tier);
        assertEquals(DebloatCatalog.Tier.OPTIONAL,
                DebloatCatalog.recommendationFor("com.google.android.katniss", OWN_PKG).tier);
        assertEquals(DebloatCatalog.Tier.OPTIONAL,
                DebloatCatalog.recommendationFor("com.google.android.apps.mediashell", OWN_PKG).tier);
        assertEquals(DebloatCatalog.Tier.OPTIONAL,
                DebloatCatalog.recommendationFor("com.sony.dtv.youview.channel", OWN_PKG).tier);
        // Streaming apps the user may watch are never "safe"
        assertEquals(DebloatCatalog.Tier.OPTIONAL,
                DebloatCatalog.recommendationFor("com.amazon.amazonvideo.livingroom", OWN_PKG).tier);
        assertTrue(DebloatCatalog.recommendationFor("com.netflix.ninja", OWN_PKG) == null);
        assertTrue(DebloatCatalog.recommendationFor("com.google.android.youtube.tv", OWN_PKG) == null);
        assertTrue(DebloatCatalog.recommendationFor("com.vendor.random.systemapp", OWN_PKG) == null);
    }

    @Test
    public void protectedCoreOverridesPatternRulesAndCatalog() {
        String[] added = {
            "com.android.vending", "com.google.android.gms", "com.google.android.gsf",
            "com.android.bluetooth", "com.android.providers.tv", "com.android.tv",
            "com.android.providers.media", "com.android.providers.downloads",
            "com.google.android.leanback.ime"
        };
        for (String pkg : added) {
            assertTrue(pkg, DebloatCatalog.isProtectedCriticalPackage(pkg, OWN_PKG));
            assertFalse(pkg, DebloatCatalog.includeInMode(pkg, true, false, OWN_PKG, DebloatCatalog.Mode.ALL_SYSTEM, null, DebloatCatalog.recommendationFor(pkg, OWN_PKG)));
            try {
                DebloatCatalog.buildDisableCommand(pkg, OWN_PKG);
                fail("Expected refusal to disable " + pkg);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
        // Pattern words inside protected packages must never produce a recommendation.
        // A protected package whose name matches a pattern rule (airplay) still gets no recommendation.
        assertTrue(DebloatCatalog.recommendationFor("com.vendor.airplay", "com.vendor.airplay") == null);
        assertTrue(DebloatCatalog.recommendationFor("com.vendor.airplay", OWN_PKG) != null);
        assertTrue(DebloatCatalog.recommendationFor("com.android.vending", OWN_PKG) == null);
        assertTrue(DebloatCatalog.recommendationFor(OWN_PKG, OWN_PKG) == null);
        // Every curated package must be outside the protected core.
        for (String pkg : DebloatCatalog.curatedPackages()) {
            assertFalse("Curated package is protected: " + pkg,
                    DebloatCatalog.isProtectedCriticalPackage(pkg, OWN_PKG));
            assertTrue(DebloatCatalog.isValidPackageName(pkg));
        }
    }

    @Test
    public void scanModeShowsOnlyActiveSystemRecommendationsUnlessKept() {
        DebloatCatalog.Mode scan = DebloatCatalog.Mode.SCAN;
        assertTrue(DebloatCatalog.includeInMode("com.sony.dtv.airplay", true, false, OWN_PKG, scan, null, DebloatCatalog.recommendationFor("com.sony.dtv.airplay", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.sony.dtv.airplay", true, true, OWN_PKG, scan, null, DebloatCatalog.recommendationFor("com.sony.dtv.airplay", OWN_PKG)));
        Set<String> kept = new HashSet<>(Arrays.asList("com.sony.dtv.airplay"));
        assertTrue(DebloatCatalog.includeInMode("com.sony.dtv.airplay", true, true, OWN_PKG, scan, kept, DebloatCatalog.recommendationFor("com.sony.dtv.airplay", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.sony.dtv.homekit", true, true, OWN_PKG, scan, kept, DebloatCatalog.recommendationFor("com.sony.dtv.homekit", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.sony.dtv.airplay", false, false, OWN_PKG, scan, null, DebloatCatalog.recommendationFor("com.sony.dtv.airplay", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.vendor.random.systemapp", true, false, OWN_PKG, scan, null, DebloatCatalog.recommendationFor("com.vendor.random.systemapp", OWN_PKG)));
        assertFalse(DebloatCatalog.includeInMode("com.android.vending", true, false, OWN_PKG, scan, null, DebloatCatalog.recommendationFor("com.android.vending", OWN_PKG)));
    }

    @Test
    public void sortsSafeBeforeOptionalThenAlphabeticallyAndCountsActive() {
        DebloatCatalog.Recommendation safe = DebloatCatalog.recommendationFor("com.sony.dtv.airplay", OWN_PKG);
        DebloatCatalog.Recommendation optional = DebloatCatalog.recommendationFor("com.google.android.katniss", OWN_PKG);
        List<DebloatCatalog.Entry> list = new ArrayList<>(Arrays.asList(
                new DebloatCatalog.Entry("o1", "Assistant", false, optional),
                new DebloatCatalog.Entry("s2", "zebra safe", false, safe),
                new DebloatCatalog.Entry("o2", "Alpha optional", true, optional),
                new DebloatCatalog.Entry("s1", "AirPlay", false, safe),
                new DebloatCatalog.Entry("u1", "Unknown", false, null)
        ));
        DebloatCatalog.sortByTierThenLabel(list);
        assertEquals("AirPlay", list.get(0).label);
        assertEquals("zebra safe", list.get(1).label);
        assertEquals("Alpha optional", list.get(2).label);
        assertEquals("Assistant", list.get(3).label);
        assertEquals("Unknown", list.get(4).label);

        int[] counts = DebloatCatalog.countActiveByTier(list);
        assertEquals(2, counts[0]);
        assertEquals(1, counts[1]);
        list.set(0, list.get(0).withDisabled(true));
        counts = DebloatCatalog.countActiveByTier(list);
        assertEquals(1, counts[0]);
        assertEquals(1, counts[1]);
        assertEquals(safe, list.get(0).recommendation);
    }

    @Test
    public void cyclesModesAndFormatsDeviceLabel() {
        assertEquals(DebloatCatalog.Mode.KNOWN, DebloatCatalog.nextMode(DebloatCatalog.Mode.SCAN));
        assertEquals(DebloatCatalog.Mode.ALL_SYSTEM, DebloatCatalog.nextMode(DebloatCatalog.Mode.KNOWN));
        assertEquals(DebloatCatalog.Mode.SCAN, DebloatCatalog.nextMode(DebloatCatalog.Mode.ALL_SYSTEM));
        assertEquals("Sony BRAVIA 4K UR3", DebloatCatalog.deviceLabel("Sony", "BRAVIA 4K UR3"));
        assertEquals("Xiaomi Mi Box", DebloatCatalog.deviceLabel("Xiaomi", "Mi Box"));
        assertEquals("Sony X", DebloatCatalog.deviceLabel("sony", "Sony X"));
        assertEquals("TV", DebloatCatalog.deviceLabel(null, ""));
    }

    @Test
    public void catalogHasBroadCoverage() {
        assertTrue("curated=" + DebloatCatalog.curatedPackageCount(), DebloatCatalog.curatedPackageCount() >= 80);
        assertEquals(8, DebloatCatalog.patternRuleCount());
    }
}
