package com.gathin.tvhome;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The "+" tile's picker: installed apps that are not on the Home screen right now (removed with "Remove",
 * or never shown there, such as phone apps), by label. Plain Java so it can be unit-tested.
 */
final class HomeAddCandidates {
    private HomeAddCandidates() { }

    /** One installed, launchable app. */
    static final class App {
        final String pkg;
        final String label;

        App(String pkg, String label) {
            this.pkg = pkg;
            this.label = label;
        }
    }

    /**
     * Apps from {@code installed} that are not on Home, one per package, sorted by label (then package).
     * The launcher itself and library_excluded_apps are never offered.
     */
    static List<App> missing(Collection<App> installed, Set<String> onHome, String self, Set<String> excluded,
                             Collator collator) {
        Map<String, App> unique = new LinkedHashMap<>();
        for (App app : installed) {
            if (app == null || app.pkg == null) continue;
            if (app.pkg.equals(self) || onHome.contains(app.pkg)) continue;
            if (excluded != null && LibraryApps.excludedFromCatalog(excluded, app.pkg)) continue;
            if (!unique.containsKey(app.pkg)) unique.put(app.pkg, app);
        }
        List<App> out = new ArrayList<>(unique.values());
        out.sort((a, b) -> {
            int byLabel = collator.compare(a.label, b.label);
            return byLabel != 0 ? byLabel : a.pkg.compareTo(b.pkg);
        });
        return out;
    }
}
