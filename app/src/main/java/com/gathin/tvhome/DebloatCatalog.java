package com.gathin.tvhome;

import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure-JVM catalog, safety guardrails, and Localhost-ADB command builders for the In-App Debloating Assistant.
 */
final class DebloatCatalog {

    // Mirrors PackageManager.COMPONENT_ENABLED_STATE_DISABLED / DISABLED_USER / DISABLED_UNTIL_USED
    static final int STATE_DISABLED = 2;
    static final int STATE_DISABLED_USER = 3;
    static final int STATE_DISABLED_UNTIL_USED = 4;

    /** Curated Android TV / Sony BRAVIA / Google / Xiaomi / Philips / TCL bloatware packages. */
    static final Set<String> KNOWN_BLOATWARE = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            // Android TV / Google TV stock launcher & recommendations
            "com.google.android.tvlauncher",
            "com.google.android.tvrecommendations",
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tungsten.setupwraith",
            // Sony BRAVIA (UR3 & general Sony Android TV)
            "com.sony.dtv.braviasyncservice",
            "com.sony.dtv.sonyshelf",
            "com.sony.dtv.livingdecor",
            "com.sony.dtv.promos",
            "com.sony.dtv.scrums",
            "com.sony.dtv.tvx.search",
            "com.sony.dtv.recommendationservice",
            "com.sony.dtv.braviaretailmode",
            "com.sony.dtv.demo",
            "com.sony.dtv.shopdemo",
            "com.sony.dtv.interactivetv",
            "com.sony.dtv.notificationcenter",
            "com.sony.dtv.smarthelp",
            // Google / Android optional preinstalled apps
            "com.google.android.videos",
            "com.google.android.music",
            "com.google.android.apps.youtube.music",
            "com.google.android.play.games",
            "com.android.dreams.basic",
            "com.google.android.marvin.talkback",
            "com.google.android.feedback",
            "com.google.android.partnersetup",
            "com.google.android.printservice.recommendation",
            "com.android.printspooler",
            // Xiaomi / TCL / Philips / Hisense common bloatware
            "com.mitv.tvhome",
            "com.xiaomi.mitv.tvplayer",
            "com.miui.systemAdSolution",
            "com.miui.analytics",
            "com.tcl.tv.launcher",
            "com.tcl.partnercustomizer",
            "org.droidtv.nettvmarket",
            "org.droidtv.channels",
            "com.hisense.tv.launcher"
    )));

    /** Brick-critical system packages that must never be disabled via Localhost-ADB. */
    static final Set<String> PROTECTED_CORE = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            StockLauncherCatalog.OWN_DEFAULT_PACKAGE,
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
            "com.google.android.inputmethod.latin"
    )));

    static final class Entry {
        final String pkg;
        final String label;
        final boolean disabled;

        Entry(String pkg, String label, boolean disabled) {
            this.pkg = pkg;
            this.label = label;
            this.disabled = disabled;
        }
    }

    private DebloatCatalog() {}

    static boolean isKnownBloatware(String pkg) {
        return pkg != null && KNOWN_BLOATWARE.contains(pkg);
    }

    /**
     * Returns {@code true} if {@code pkg} is brick-critical or our own launcher and must never be disabled.
     */
    static boolean isProtectedCriticalPackage(String pkg, String ownPkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        if (pkg.equals(ownPkg)) return true;
        return PROTECTED_CORE.contains(pkg);
    }

    static boolean isValidPackageName(String pkg) {
        return StockLauncherCatalog.isValidPackageName(pkg);
    }

    static String buildDisableCommand(String pkg, String ownPkg) {
        if (!isValidPackageName(pkg)) {
            throw new IllegalArgumentException("Invalid package name: " + pkg);
        }
        if (isProtectedCriticalPackage(pkg, ownPkg)) {
            throw new IllegalArgumentException("Refusing to disable protected critical package: " + pkg);
        }
        return "pm disable-user --user 0 " + pkg;
    }

    static String buildEnableCommand(String pkg) {
        return StockLauncherCatalog.buildEnableCommand(pkg);
    }

    static boolean isPmOutputSuccess(String output, boolean disabling) {
        return StockLauncherCatalog.isPmOutputSuccess(output, disabling);
    }

    static boolean isDisabled(int enabledSetting, boolean appEnabled) {
        return enabledSetting == STATE_DISABLED
                || enabledSetting == STATE_DISABLED_USER
                || enabledSetting == STATE_DISABLED_UNTIL_USED
                || !appEnabled;
    }

    static boolean includeInMode(String pkg, boolean isSystemApp, String ownPkg, boolean showAllSystemApps) {
        if (isProtectedCriticalPackage(pkg, ownPkg)) return false;
        return showAllSystemApps ? isSystemApp : isKnownBloatware(pkg);
    }

    static void sortEntries(List<Entry> entries) {
        Collections.sort(entries, Comparator
                .comparing((Entry e) -> e.label, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(e -> e.pkg));
    }
}
