package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure-JVM catalog and command validator for known stock Android TV launchers.
 */
public final class StockLauncherCatalog {
    static final String OWN_DEFAULT_PACKAGE = "dev.nextechquantum.ninjatvhome";

    private static final Pattern VALID_PACKAGE_NAME = Pattern.compile("^[a-zA-Z0-9._]+$");

    private static final Map<String, String> KNOWN_LAUNCHERS;
    private static final Set<String> PROTECTED_PACKAGES;

    static {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("com.google.android.tvlauncher", "Android TV Home (Sony BRAVIA / Google)");
        map.put("com.google.android.apps.tv.launcherx", "Google TV Home");
        map.put("com.xiaomi.mitv.tvhome", "Xiaomi PatchWall");
        map.put("com.amazon.tv.launcher", "Amazon Fire TV Home");
        map.put("com.android.tv.launcher", "AOSP Android TV Launcher");
        KNOWN_LAUNCHERS = Collections.unmodifiableMap(map);

        Set<String> prot = new LinkedHashSet<>();
        prot.add(OWN_DEFAULT_PACKAGE);
        prot.add("com.android.tv.settings");
        prot.add("com.android.settings");
        PROTECTED_PACKAGES = Collections.unmodifiableSet(prot);
    }

    private StockLauncherCatalog() {}

    public static final class Entry {
        public final String packageName;
        public final String displayName;
        public final boolean enabled;

        public Entry(String packageName, String displayName, boolean enabled) {
            this.packageName = packageName;
            this.displayName = displayName;
            this.enabled = enabled;
        }
    }

    public static Map<String, String> knownLaunchers() {
        return KNOWN_LAUNCHERS;
    }

    public static boolean isValidPackageName(String packageName) {
        return packageName != null
                && !packageName.isEmpty()
                && VALID_PACKAGE_NAME.matcher(packageName).matches();
    }

    public static boolean isProtectedPackage(String packageName, String ownPackageName) {
        if (packageName == null) return true;
        if (PROTECTED_PACKAGES.contains(packageName)) return true;
        return ownPackageName != null && ownPackageName.equals(packageName);
    }

    /**
     * Filters installed packages down to known stock launchers in catalog order,
     * never including protected packages or the app itself.
     */
    public static List<Entry> filterKnownLaunchers(Map<String, Boolean> installedEnabledStates, String ownPackageName) {
        List<Entry> result = new ArrayList<>();
        if (installedEnabledStates == null) return result;
        for (Map.Entry<String, String> known : KNOWN_LAUNCHERS.entrySet()) {
            String pkg = known.getKey();
            if (isProtectedPackage(pkg, ownPackageName)) continue;
            Boolean enabled = installedEnabledStates.get(pkg);
            if (enabled != null) {
                result.add(new Entry(pkg, known.getValue(), enabled));
            }
        }
        return result;
    }

    public static String buildDisableCommand(String packageName, String ownPackageName) {
        if (!isValidPackageName(packageName)) {
            throw new IllegalArgumentException("Invalid package name: " + packageName);
        }
        if (isProtectedPackage(packageName, ownPackageName)) {
            throw new IllegalArgumentException("Refusing to disable protected package: " + packageName);
        }
        return "pm disable-user --user 0 " + packageName;
    }

    public static String buildEnableCommand(String packageName) {
        if (!isValidPackageName(packageName)) {
            throw new IllegalArgumentException("Invalid package name: " + packageName);
        }
        return "pm enable " + packageName;
    }

    /**
     * Interprets {@code pm disable-user} / {@code pm enable} shell output.
     */
    public static boolean isPmOutputSuccess(String output, boolean disabling) {
        if (output == null) return false;
        String lower = output.toLowerCase(Locale.ROOT);
        if (lower.contains("exception")
                || lower.contains("error:")
                || lower.contains("failure")
                || lower.contains("unknown package")) {
            return false;
        }
        return disabling
                ? lower.contains("new state: disabled")
                : lower.contains("new state: enabled");
    }
}
