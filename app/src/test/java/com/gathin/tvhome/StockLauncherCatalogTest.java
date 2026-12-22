package com.gathin.tvhome;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class StockLauncherCatalogTest {

    @Test
    public void detectsKnownStockLaunchersAndExcludesOwnAndUnknown() {
        Map<String, Boolean> installed = new LinkedHashMap<>();
        installed.put("com.google.android.tvlauncher", true);
        installed.put("dev.nextechquantum.ninjatvhome", true);
        installed.put("com.android.tv.settings", true);
        installed.put("com.netflix.ninja", true);
        installed.put("com.google.android.apps.tv.launcherx", false);

        List<StockLauncherCatalog.Entry> found =
                StockLauncherCatalog.filterKnownLaunchers(installed, "dev.nextechquantum.ninjatvhome");

        assertEquals(2, found.size());
        assertEquals("com.google.android.tvlauncher", found.get(0).packageName);
        assertTrue(found.get(0).enabled);
        assertEquals("com.google.android.apps.tv.launcherx", found.get(1).packageName);
        assertFalse(found.get(1).enabled);
    }

    @Test
    public void buildsExpectedPmCommands() {
        assertEquals(
                "pm disable-user --user 0 com.google.android.tvlauncher",
                StockLauncherCatalog.buildDisableCommand("com.google.android.tvlauncher", "dev.nextechquantum.ninjatvhome"));
        assertEquals(
                "pm enable com.google.android.tvlauncher",
                StockLauncherCatalog.buildEnableCommand("com.google.android.tvlauncher"));
    }

    @Test
    public void refusesProtectedAndOwnPackages() {
        String[] forbidden = {
            "dev.nextechquantum.ninjatvhome",
            "com.android.tv.settings",
            "com.android.settings",
            "com.example.customown"
        };
        for (String pkg : forbidden) {
            try {
                StockLauncherCatalog.buildDisableCommand(pkg, "com.example.customown");
                fail("Expected refusal for " + pkg);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
    }

    @Test
    public void rejectsShellInjectionInPackageNames() {
        String[] invalid = {
            null,
            "",
            "com.google.android.tvlauncher; reboot",
            "com.google.android.tvlauncher && id",
            "com.google.android.tvlauncher\nreboot",
            "$(reboot)",
            "pkg with spaces"
        };
        for (String bad : invalid) {
            assertFalse("Should be invalid: " + bad, StockLauncherCatalog.isValidPackageName(bad));
            try {
                StockLauncherCatalog.buildEnableCommand(bad);
                fail("Expected IllegalArgumentException for " + bad);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
    }

    @Test
    public void parsesPmOutputsAccurately() {
        assertTrue(StockLauncherCatalog.isPmOutputSuccess(
                "Package com.google.android.tvlauncher new state: disabled-user\n", true));
        assertTrue(StockLauncherCatalog.isPmOutputSuccess(
                "Package com.google.android.tvlauncher new state: enabled\n", false));
        assertFalse(StockLauncherCatalog.isPmOutputSuccess(
                "SecurityException: Shell cannot change component state", true));
        assertFalse(StockLauncherCatalog.isPmOutputSuccess(
                "Error: Unknown package: com.google.android.tvlauncher", false));
        assertFalse(StockLauncherCatalog.isPmOutputSuccess("", true));
    }
}
