package com.gathin.tvhome;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public final class DebloatCatalogTest {
    private static final String OWN_PKG = "dev.nextechquantum.ninjatvhome";

    @Test
    public void identifiesKnownBloatware() {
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
        assertTrue(DebloatCatalog.isKnownBloatware("com.android.printspooler"));

        assertFalse(DebloatCatalog.isKnownBloatware(OWN_PKG));
        assertFalse(DebloatCatalog.isKnownBloatware("com.netflix.ninja"));
        assertFalse(DebloatCatalog.isKnownBloatware(null));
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
        assertTrue(DebloatCatalog.includeInMode("com.sony.dtv.promos", true, OWN_PKG, false));
        assertTrue(DebloatCatalog.includeInMode("com.android.printspooler", true, OWN_PKG, false));
        assertFalse(DebloatCatalog.includeInMode("com.vendor.random.systemapp", true, OWN_PKG, false));
        assertFalse(DebloatCatalog.includeInMode("com.android.systemui", true, OWN_PKG, false));
        assertFalse(DebloatCatalog.includeInMode("com.android.shell", true, OWN_PKG, false));
        assertFalse(DebloatCatalog.includeInMode(OWN_PKG, true, OWN_PKG, false));

        // All system apps mode: any non-protected system app, excluding user apps & protected core
        assertTrue(DebloatCatalog.includeInMode("com.vendor.random.systemapp", true, OWN_PKG, true));
        assertFalse(DebloatCatalog.includeInMode("com.user.installed.app", false, OWN_PKG, true));
        assertFalse(DebloatCatalog.includeInMode("com.android.tv.settings", true, OWN_PKG, true));
        assertFalse(DebloatCatalog.includeInMode("com.android.shell", true, OWN_PKG, true));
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
