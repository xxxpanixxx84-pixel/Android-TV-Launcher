package com.gathin.tvhome;

import org.junit.Test;
import java.text.Collator;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import static org.junit.Assert.*;

public class HomeAddCandidatesTest {
    private static HomeAddCandidates.App app(String pkg, String label) {
        return new HomeAddCandidates.App(pkg, label);
    }

    private static List<String> pkgs(List<HomeAddCandidates.App> apps) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (HomeAddCandidates.App a : apps) out.add(a.pkg);
        return out;
    }

    @Test public void onlyAppsNotOnHomeAreOfferedSortedByLabel() {
        List<HomeAddCandidates.App> installed = Arrays.asList(
                app("z.player", "Zattoo"), app("a.removed", "Arte"), app("m.phone", "Musik"), app("h.home", "Home"));
        Set<String> onHome = new HashSet<>(Arrays.asList("z.player", "h.home"));
        List<HomeAddCandidates.App> out = HomeAddCandidates.missing(installed, onHome, "self",
                Collections.emptySet(), Collator.getInstance(Locale.GERMAN));
        assertEquals(Arrays.asList("a.removed", "m.phone"), pkgs(out));
    }

    @Test public void nothingOfferedWhenEveryInstalledAppIsOnHome() {
        List<HomeAddCandidates.App> installed = Arrays.asList(app("a", "A"), app("b", "B"));
        Set<String> onHome = new HashSet<>(Arrays.asList("a", "b"));
        assertTrue(HomeAddCandidates.missing(installed, onHome, "self", Collections.emptySet(),
                Collator.getInstance(Locale.GERMAN)).isEmpty());
    }

    @Test public void theLauncherExcludedAppsAndDuplicatesAreLeftOut() {
        List<HomeAddCandidates.App> installed = Arrays.asList(
                app("self", "Ninja TV Home"), app("x.hidden", "X"), app("p", "Phone"), app("p", "Phone again"));
        List<HomeAddCandidates.App> out = HomeAddCandidates.missing(installed, Collections.emptySet(), "self",
                new HashSet<>(Collections.singletonList("x.hidden")), Collator.getInstance(Locale.GERMAN));
        assertEquals(Collections.singletonList("p"), pkgs(out));
    }

    @Test public void labelsSortWithoutRegardToCase() {
        List<HomeAddCandidates.App> installed = Arrays.asList(app("b", "beta"), app("a", "Alpha"), app("c", "Ärger"));
        List<HomeAddCandidates.App> out = HomeAddCandidates.missing(installed, Collections.emptySet(), "self",
                Collections.emptySet(), Collator.getInstance(Locale.GERMAN));
        assertEquals(Arrays.asList("a", "c", "b"), pkgs(out));
    }
}
