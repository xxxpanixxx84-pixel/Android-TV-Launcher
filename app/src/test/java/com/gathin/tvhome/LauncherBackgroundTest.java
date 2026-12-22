package com.gathin.tvhome;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class LauncherBackgroundTest {

    @Test
    public void fromIdResolvesKnownMigratesLegacyStormAndFallsBackToNinja() {
        assertEquals(LauncherBackground.NINJA, LauncherBackground.fromId("ninja"));
        assertEquals(LauncherBackground.STORM, LauncherBackground.fromId("storm"));
        assertEquals(LauncherBackground.STORM, LauncherBackground.fromId("storm_heavy"));
        assertEquals(LauncherBackground.NINJA, LauncherBackground.fromId(null));
        assertEquals(LauncherBackground.NINJA, LauncherBackground.fromId(""));
        assertEquals(LauncherBackground.NINJA, LauncherBackground.fromId("unknown_theme"));
    }

    @Test
    public void isStormClassifiesAllBackgrounds() {
        assertFalse(LauncherBackground.NINJA.isStorm());
        assertTrue(LauncherBackground.STORM.isStorm());
    }

    @Test
    public void allBackgroundsHaveUniqueIdsAndRoundTrip() {
        Set<String> ids = new HashSet<>();
        for (LauncherBackground bg : LauncherBackground.values()) {
            assertFalse(bg.id().isEmpty());
            assertTrue("unique id: " + bg.id(), ids.add(bg.id()));
            assertEquals(bg, LauncherBackground.fromId(bg.id()));
        }
        assertEquals(2, ids.size());
    }
}
