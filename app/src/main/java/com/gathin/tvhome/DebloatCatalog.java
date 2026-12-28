package com.gathin.tvhome;

import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-JVM catalog, safety guardrails, and Localhost-ADB command builders for the In-App Debloating Assistant.
 * The curated catalog maps known non-essential packages to a safety tier ({@link Tier}) and a one-line
 * explanation (string resource, localized DE/EN). Conservative pattern rules catch unmistakable variants
 * (AirPlay/HomeKit, demo/retail modes, Alexa) and are only evaluated after the protected-core check.
 */
final class DebloatCatalog {

    // Mirrors PackageManager.COMPONENT_ENABLED_STATE_DISABLED / DISABLED_USER / DISABLED_UNTIL_USED
    static final int STATE_DISABLED = 2;
    static final int STATE_DISABLED_USER = 3;
    static final int STATE_DISABLED_UNTIL_USED = 4;

    /** List modes of the assistant, cycled by the mode button. */
    enum Mode { SCAN, KNOWN, ALL_SYSTEM }

    /** Safety tier of a recommendation. */
    enum Tier { SAFE, OPTIONAL }

    /** One curated recommendation: tier + one-line explanation. */
    static final class Recommendation {
        final Tier tier;
        final int descriptionRes;

        Recommendation(Tier tier, int descriptionRes) {
            this.tier = tier;
            this.descriptionRes = descriptionRes;
        }
    }

    private static final Map<String, Recommendation> CATALOG;

    static {
        Map<String, Recommendation> m = new HashMap<>();
        // ---- Apple AirPlay / HomeKit (only useful with Apple devices) ----
        safe(m, R.string.debloat_desc_airplay,
                "com.sony.dtv.airplay", "com.sony.dtv.airplayservice", "com.apple.airplay");
        safe(m, R.string.debloat_desc_homekit, "com.sony.dtv.homekit");

        // ---- Sony BRAVIA promos, demo, help, telemetry & unused services ----
        safe(m, R.string.debloat_desc_sony_shelf, "com.sony.dtv.sonyshelf");
        safe(m, R.string.debloat_desc_sony_decor, "com.sony.dtv.livingdecor");
        safe(m, R.string.debloat_desc_sony_promos, "com.sony.dtv.promos", "com.sony.dtv.scrums");
        safe(m, R.string.debloat_desc_sony_search, "com.sony.dtv.tvx.search");
        safe(m, R.string.debloat_desc_sony_recommend, "com.sony.dtv.recommendationservice");
        safe(m, R.string.debloat_desc_demo,
                "com.sony.dtv.braviaretailmode", "com.sony.dtv.demo", "com.sony.dtv.shopdemo",
                "com.tcl.exhibit", "com.hisense.storemode");
        safe(m, R.string.debloat_desc_sony_help,
                "com.sony.dtv.smarthelp", "com.sony.dtv.braviatutorial", "com.sony.dtv.helpguide",
                "com.sony.dtv.customersupport");
        safe(m, R.string.debloat_desc_sony_notifications, "com.sony.dtv.notificationcenter");
        safe(m, R.string.debloat_desc_sony_select, "com.sony.dtv.sonyselect");
        safe(m, R.string.debloat_desc_sony_hotel, "com.sony.dtv.b2b.hotelmode", "com.hisense.hotel");
        safe(m, R.string.debloat_desc_sony_pro, "com.sony.dtv.b2b.prosettings");
        safe(m, R.string.debloat_desc_sony_irblaster, "com.sony.dtv.irblaster");
        safe(m, R.string.debloat_desc_sony_samba, "com.sony.dtv.sambaservice");
        safe(m, R.string.debloat_desc_sony_multiscreen,
                "com.sony.dtv.multiscreendemo", "com.sony.dtv.networkapp.wifidirect");
        optional(m, R.string.debloat_desc_sony_hbbtv, "com.sony.dtv.interactivetv");
        optional(m, R.string.debloat_desc_sony_cec, "com.sony.dtv.braviasyncservice");
        optional(m, R.string.debloat_desc_sony_youview, "com.sony.dtv.youview", "com.sony.dtv.youview.tvapp");
        optional(m, R.string.debloat_desc_sony_media,
                "com.sony.dtv.osat.music", "com.sony.dtv.osat.video", "com.sony.dtv.dlna");
        safe(m, R.string.debloat_desc_alexa,
                "com.sony.dtv.alexa", "com.sony.dtv.amazonalexa", "com.amazon.alexa.tv");

        // ---- Google / Android TV ----
        safe(m, R.string.debloat_desc_print,
                "com.android.printspooler", "com.google.android.printservice.recommendation", "com.android.bips");
        safe(m, R.string.debloat_desc_feedback, "com.google.android.feedback", "com.google.android.tv.bugreportsender");
        safe(m, R.string.debloat_desc_partnersetup, "com.google.android.partnersetup");
        safe(m, R.string.debloat_desc_screensaver,
                "com.android.dreams.basic", "com.android.dreams.phototable", "com.google.android.backdrop");
        safe(m, R.string.debloat_desc_talkback, "com.google.android.marvin.talkback");
        safe(m, R.string.debloat_desc_play_movies, "com.google.android.videos");
        safe(m, R.string.debloat_desc_play_music, "com.google.android.music", "com.google.android.apps.youtube.music");
        safe(m, R.string.debloat_desc_play_games, "com.google.android.play.games");
        safe(m, R.string.debloat_desc_tv_recommendations, "com.google.android.tvrecommendations");
        safe(m, R.string.debloat_desc_setupwraith, "com.google.android.tungsten.setupwraith");
        safe(m, R.string.debloat_desc_statementservice, "com.android.statementservice");
        safe(m, R.string.debloat_desc_onetimeinitializer, "com.google.android.onetimeinitializer");
        safe(m, R.string.debloat_desc_meet, "com.google.android.apps.tachyon");
        safe(m, R.string.debloat_desc_bookmark, "com.android.bookmarkprovider");
        optional(m, R.string.debloat_desc_tts, "com.google.android.tts", "com.svox.pico");
        optional(m, R.string.debloat_desc_assistant, "com.google.android.katniss");
        optional(m, R.string.debloat_desc_chromecast, "com.google.android.apps.mediashell");
        optional(m, R.string.debloat_desc_stock_launcher,
                "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx",
                "com.mitv.tvhome", "com.tcl.tv.launcher", "com.hisense.tv.launcher",
                "com.amazon.tv.launcher", "com.android.tv.launcher");

        // ---- Streaming apps the user may use: never SAFE ----
        optional(m, R.string.debloat_desc_streaming_optional, "com.amazon.amazonvideo.livingroom");

        // ---- Xiaomi / MIUI TV ----
        optional(m, R.string.debloat_desc_xiaomi_player, "com.xiaomi.mitv.tvplayer");
        safe(m, R.string.debloat_desc_ads, "com.miui.systemAdSolution", "com.xiaomi.mitv.advertise");
        safe(m, R.string.debloat_desc_telemetry,
                "com.miui.analytics", "com.miui.tv.analytics", "com.tcl.bi", "com.tcl.statistic",
                "com.hisense.hitv.hicloudui");
        safe(m, R.string.debloat_desc_xiaomi_joyose, "com.xiaomi.joyose");

        // ---- TCL ----
        safe(m, R.string.debloat_desc_tcl_partner, "com.tcl.partnercustomizer");
        optional(m, R.string.debloat_desc_browser, "com.tcl.browser", "com.android.browser");
        safe(m, R.string.debloat_desc_tcl_guard, "com.tcl.guard", "com.tcl.tvweishi");

        // ---- Philips (TP Vision) ----
        safe(m, R.string.debloat_desc_philips_market, "org.droidtv.nettvmarket");
        optional(m, R.string.debloat_desc_philips_channels, "org.droidtv.channels");
        safe(m, R.string.debloat_desc_demo, "org.droidtv.demome", "com.tpv.demome");

        // ---- Hisense ----
        safe(m, R.string.debloat_desc_store, "com.hisense.store", "com.xiaomi.mitv.shop");

        CATALOG = Collections.unmodifiableMap(m);
    }

    /** Conservative substring rules, evaluated only after the protected-core check and exact lookup. */
    private static final String[][] PATTERN_RULES = {
            {"airplay", "airplay"},
            {"homekit", "homekit"},
            {"shopdemo", "demo"},
            {"retaildemo", "demo"},
            {"retailmode", "demo"},
            {"braviademo", "demo"},
            {"alexa", "alexa"},
    };
    private static final String YOUVIEW_PREFIX = "com.sony.dtv.youview";

    private static final Recommendation PATTERN_AIRPLAY =
            new Recommendation(Tier.SAFE, R.string.debloat_desc_airplay);
    private static final Recommendation PATTERN_HOMEKIT =
            new Recommendation(Tier.SAFE, R.string.debloat_desc_homekit);
    private static final Recommendation PATTERN_DEMO =
            new Recommendation(Tier.SAFE, R.string.debloat_desc_demo);
    private static final Recommendation PATTERN_ALEXA =
            new Recommendation(Tier.SAFE, R.string.debloat_desc_alexa);
    private static final Recommendation PATTERN_YOUVIEW =
            new Recommendation(Tier.OPTIONAL, R.string.debloat_desc_sony_youview);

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
            "com.google.android.inputmethod.latin",
            // Added in v3.8.13: store, Google services, connectivity, TV & media providers
            "com.android.vending",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.android.bluetooth",
            "com.android.providers.tv",
            "com.android.tv",
            "com.android.providers.media",
            "com.android.providers.media.module",
            "com.android.providers.downloads",
            "com.android.providers.downloads.ui",
            "com.google.android.webview",
            "com.android.webview",
            "com.android.networkstack",
            "com.google.android.networkstack",
            "com.android.networkstack.tethering",
            "com.google.android.tv.remote.service",
            "com.google.android.tv.remote.service.support",
            "com.android.location.fused",
            "com.google.android.ext.services",
            "com.google.android.ext.shared",
            "com.android.externalstorage",
            "com.android.se",
            "com.android.certinstaller",
            "com.google.android.overlay.modules.permissioncontroller",
            "com.google.android.leanback.ime"
    )));

    static final class Entry {
        final String pkg;
        final String label;
        final boolean disabled;
        /** Curated recommendation, or {@code null} for unknown apps in "All system apps". */
        final Recommendation recommendation;

        Entry(String pkg, String label, boolean disabled, Recommendation recommendation) {
            this.pkg = pkg;
            this.label = label;
            this.disabled = disabled;
            this.recommendation = recommendation;
        }

        Entry withDisabled(boolean newDisabled) {
            return new Entry(pkg, label, newDisabled, recommendation);
        }
    }

    private DebloatCatalog() {}

    private static void safe(Map<String, Recommendation> m, int desc, String... pkgs) {
        put(m, new Recommendation(Tier.SAFE, desc), pkgs);
    }

    private static void optional(Map<String, Recommendation> m, int desc, String... pkgs) {
        put(m, new Recommendation(Tier.OPTIONAL, desc), pkgs);
    }

    private static void put(Map<String, Recommendation> m, Recommendation rec, String... pkgs) {
        for (String p : pkgs) {
            if (m.put(p, rec) != null) throw new IllegalStateException("Duplicate catalog entry: " + p);
        }
    }

    static int curatedPackageCount() {
        return CATALOG.size();
    }

    static int patternRuleCount() {
        return PATTERN_RULES.length + 1; // + YouView prefix rule
    }

    static Set<String> curatedPackages() {
        return CATALOG.keySet();
    }

    /**
     * Returns the curated or pattern-based recommendation for {@code pkg}, or {@code null} if unknown.
     * Protected core packages never get a recommendation.
     */
    static Recommendation recommendationFor(String pkg, String ownPkg) {
        if (pkg == null || pkg.isEmpty()) return null;
        if (isProtectedCriticalPackage(pkg, ownPkg)) return null;
        Recommendation exact = CATALOG.get(pkg);
        if (exact != null) return exact;
        String lower = pkg.toLowerCase(Locale.ROOT);
        if (lower.startsWith(YOUVIEW_PREFIX)) return PATTERN_YOUVIEW;
        for (String[] rule : PATTERN_RULES) {
            if (lower.contains(rule[0])) {
                switch (rule[1]) {
                    case "airplay": return PATTERN_AIRPLAY;
                    case "homekit": return PATTERN_HOMEKIT;
                    case "alexa": return PATTERN_ALEXA;
                    default: return PATTERN_DEMO;
                }
            }
        }
        return null;
    }

    static boolean isKnownBloatware(String pkg, String ownPkg) {
        return recommendationFor(pkg, ownPkg) != null;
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

    /**
     * Mode filter.
     * <ul>
     *   <li>SCAN: only system apps with a recommendation that are active (or were disabled during this scan,
     *       {@code keptAfterDisable}, so the user sees the confirmation and can undo).</li>
     *   <li>KNOWN: every recommended package, active or already disabled.</li>
     *   <li>ALL_SYSTEM: every system app except the protected core.</li>
     * </ul>
     */
    /**
     * Mode filter. {@code recommendation} is {@link #recommendationFor} of {@code pkg} (computed once per app).
     * <ul>
     *   <li>SCAN: only system apps with a recommendation that are active (or were disabled during this scan,
     *       {@code keptAfterDisable}, so the user sees the confirmation and can undo).</li>
     *   <li>KNOWN: every recommended package, active or already disabled.</li>
     *   <li>ALL_SYSTEM: every system app except the protected core.</li>
     * </ul>
     */
    static boolean includeInMode(String pkg, boolean isSystemApp, boolean disabled, String ownPkg,
                                 Mode mode, Set<String> keptAfterDisable, Recommendation recommendation) {
        if (!isCandidateForMode(pkg, isSystemApp, ownPkg, mode, recommendation)) return false;
        if (mode != Mode.SCAN) return true;
        return !disabled || (keptAfterDisable != null && keptAfterDisable.contains(pkg));
    }

    /**
     * Cheap pre-filter that ignores the enabled state, so the caller can skip the per-app
     * enabled-state Binder call for apps that can never appear in {@code mode}.
     */
    static boolean isCandidateForMode(String pkg, boolean isSystemApp, String ownPkg,
                                      Mode mode, Recommendation recommendation) {
        if (isProtectedCriticalPackage(pkg, ownPkg)) return false;
        if (mode == Mode.ALL_SYSTEM) return isSystemApp;
        if (recommendation == null) return false;
        return mode != Mode.SCAN || isSystemApp;
    }

    private static final Comparator<Entry> BY_LABEL = Comparator
            .comparing((Entry e) -> e.label, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(e -> e.pkg);

    /** Alphabetical (case-insensitive) by label. */
    static void sortEntries(List<Entry> entries) {
        entries.sort(BY_LABEL);
    }

    /** "Sicher" first, then "Optional", then unknown apps; alphabetical within each group. */
    static void sortByTierThenLabel(List<Entry> entries) {
        entries.sort(Comparator.comparingInt(DebloatCatalog::tierRank).thenComparing(BY_LABEL));
    }

    private static int tierRank(Entry e) {
        if (e.recommendation == null) return 2;
        return e.recommendation.tier == Tier.SAFE ? 0 : 1;
    }

    /** Counts currently active recommendations: {@code [safe, optional]}. */
    static int[] countActiveByTier(List<Entry> entries) {
        int safe = 0;
        int optional = 0;
        for (Entry e : entries) {
            if (e.disabled || e.recommendation == null) continue;
            if (e.recommendation.tier == Tier.SAFE) safe++;
            else optional++;
        }
        return new int[] {safe, optional};
    }

    /** "Sony BRAVIA 4K UR3"-style device name from {@code Build.MANUFACTURER} + {@code Build.MODEL}. */
    static String deviceLabel(String manufacturer, String model) {
        String man = manufacturer == null ? "" : manufacturer.trim();
        String mod = model == null ? "" : model.trim();
        if (!man.isEmpty()) {
            man = man.substring(0, 1).toUpperCase(Locale.ROOT) + man.substring(1);
        }
        if (mod.isEmpty()) return man.isEmpty() ? "TV" : man;
        if (man.isEmpty() || mod.toLowerCase(Locale.ROOT).startsWith(man.toLowerCase(Locale.ROOT))) return mod;
        return man + " " + mod;
    }

    static Mode nextMode(Mode mode) {
        switch (mode) {
            case SCAN: return Mode.KNOWN;
            case KNOWN: return Mode.ALL_SYSTEM;
            default: return Mode.SCAN;
        }
    }

}
