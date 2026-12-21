package com.gathin.tvhome;

import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StormLightningEngineTest {

    @Test
    public void noRedGlowAtRest() {
        StormLightningEngine engine = new StormLightningEngine(new Random(42L));
        assertTrue(engine.activeEvents().isEmpty());
        engine.advanceRain(0.05f);
        engine.pruneFlashes(10_000L);
        assertTrue("idle sky stays calm without any red sheet lightning", engine.activeEvents().isEmpty());
    }

    @Test
    public void cooldownAndMaxActiveEventsAreRespected() {
        StormLightningEngine engine = new StormLightningEngine(new Random(7L));
        long t = 1000L;
        assertTrue(engine.triggerFlash(t));
        assertFalse("cooldown blocks immediate re-trigger",
                engine.triggerFlash(t + StormLightningEngine.MIN_TRIGGER_INTERVAL_MS - 1));
        for (int i = 0; i < 10; i++) {
            t += StormLightningEngine.MIN_TRIGGER_INTERVAL_MS;
            engine.triggerFlash(t);
        }
        assertTrue(engine.activeEvents().size() <= StormLightningEngine.MAX_ACTIVE_EVENTS);
    }

    @Test
    public void eachInputSpawnsOneOrTwoLocalizedCloudPatchesRightOfAssassin() {
        StormLightningEngine engine = new StormLightningEngine(new Random(99L));
        long t = 5000L;
        boolean sawOne = false;
        boolean sawTwo = false;
        boolean sawSingle = false;
        boolean sawDouble = false;
        for (int i = 0; i < 60; i++) {
            t += 250L;
            assertTrue(engine.triggerFlash(t));
            StormLightningEngine.FlashEvent ev = engine.activeEvents().get(engine.activeEvents().size() - 1);
            int count = ev.patches.size();
            assertTrue("1..2 patches per event", count >= 1 && count <= 2);
            if (count == 1) sawOne = true;
            if (count == 2) sawTwo = true;
            assertTrue("duration 650..1000 ms",
                    ev.durationMs >= StormLightningEngine.MIN_DURATION_MS
                            && ev.durationMs <= StormLightningEngine.MAX_DURATION_MS);
            for (StormLightningEngine.CloudFlash p : ev.patches) {
                if (p.doubleFlicker) sawDouble = true; else sawSingle = true;
                assertTrue("patch x in 0.36..0.95",
                        p.centerX >= StormLightningEngine.PATCH_MIN_X
                                && p.centerX <= StormLightningEngine.PATCH_MAX_X);
                assertTrue("patch right of Assassin", p.centerX >= StormLightningEngine.CHARACTER_SAFE_MIN_X);
                assertTrue("patch y in 0.06..0.44",
                        p.centerY >= StormLightningEngine.PATCH_MIN_Y
                                && p.centerY <= StormLightningEngine.PATCH_MAX_Y);
                assertTrue("radius 0.20..0.42",
                        p.radiusX >= StormLightningEngine.PATCH_MIN_RADIUS
                                && p.radiusX <= StormLightningEngine.PATCH_MAX_RADIUS);
                assertTrue("elliptical cloud-bank proportions", p.radiusY < p.radiusX);
                assertTrue("strength in (0..1]", p.strength > 0f && p.strength <= 1f);
                assertEquals("no glow before start", 0f, p.glowAt(ev, t), 0.0001f);
                assertEquals("patch expires with event", 0f, p.glowAt(ev, t + ev.durationMs), 0.0001f);
            }
        }
        assertTrue("should spawn 1-patch events", sawOne);
        assertTrue("should spawn 2-patch events", sawTwo);
        assertTrue("should use rolling glow", sawSingle);
        assertTrue("should use double-flicker", sawDouble);
    }

    @Test
    public void sheetLightningFlickersAndLeavesCrimsonAfterglowUntilExpiry() {
        for (boolean dbl : new boolean[]{false, true}) {
            float peak = 0f;
            int localMaxima = 0;
            float prev = StormLightningEngine.CloudFlash.envelope(0.001f, dbl);
            float prevSlope = 0f;
            for (int i = 2; i <= 1000; i++) {
                float v = StormLightningEngine.CloudFlash.envelope(i / 1000f, dbl);
                assertTrue("envelope bounded", v >= 0f && v <= 1.0001f);
                peak = Math.max(peak, v);
                float slope = v - prev;
                if (prevSlope > 0f && slope < 0f) localMaxima++;
                if (slope != 0f) prevSlope = slope;
                prev = v;
            }
            assertTrue("reaches bright peak", peak > 0.9f);
            if (dbl) assertTrue("double flicker has multiple pulses", localMaxima >= 2);
            float late = StormLightningEngine.CloudFlash.envelope(0.80f, dbl);
            assertTrue("afterglow still visible late", late > 0.005f);
            assertTrue("afterglow dimmer than peak", late < peak * 0.5f);
        }
        assertEquals(0f, StormLightningEngine.CloudFlash.envelope(1f, true), 0f);
        assertEquals(0f, StormLightningEngine.CloudFlash.envelope(0f, false), 0f);
    }

    @Test
    public void eventsArePrunedAfterExpiryAndClearedOnPause() {
        StormLightningEngine engine = new StormLightningEngine(new Random(21L));
        assertTrue(engine.triggerFlash(2000L));
        StormLightningEngine.FlashEvent ev = engine.activeEvents().get(0);
        StormLightningEngine.CloudFlash p = ev.patches.get(0);
        assertTrue("bright early flash", p.glowAt(ev, 2000L + (long) (ev.durationMs * 0.1f)) > 0.6f);
        engine.pruneFlashes(2000L + ev.durationMs);
        assertTrue(engine.activeEvents().isEmpty());

        engine.triggerFlash(9000L);
        engine.clearFlashes();
        assertTrue("pause clears flashes", engine.activeEvents().isEmpty());
    }

    @Test
    public void rainHasThreeFineDepthLayersAndWrapsContinuously() {
        StormLightningEngine engine = new StormLightningEngine(new Random(55L));
        StormLightningEngine.RainDrop[] drops = engine.rainDrops();
        assertEquals(StormLightningEngine.RAIN_COUNT, drops.length);

        int[] layerCounts = new int[3];
        for (StormLightningEngine.RainDrop d : drops) {
            assertTrue("valid layer index", d.layer >= 0 && d.layer <= 2);
            assertTrue("fine stroke width <= 1dp", d.widthDp <= 1.0f);
            assertTrue("subtle atmospheric alpha <= 0.16", d.alpha <= 0.16f);
            layerCounts[d.layer]++;
        }
        assertEquals(StormLightningEngine.RAIN_FAR_COUNT, layerCounts[0]);
        assertEquals(StormLightningEngine.RAIN_MID_COUNT, layerCounts[1]);
        assertEquals(StormLightningEngine.RAIN_FG_COUNT, layerCounts[2]);

        for (int i = 0; i < 600; i++) engine.advanceRain(0.03f);
        for (StormLightningEngine.RainDrop d : drops) {
            assertTrue("y stays finite and bounded", d.y > -0.5f && d.y < 1.5f);
        }
    }

    @Test
    public void activeEventsReturnsCachedUnmodifiableViewAndPrunesCleanly() {
        StormLightningEngine engine = new StormLightningEngine(new java.util.Random(42L));
        // Pruning when empty must be a safe no-op
        engine.pruneFlashes(1000L);
        java.util.List<StormLightningEngine.FlashEvent> view1 = engine.activeEvents();
        java.util.List<StormLightningEngine.FlashEvent> view2 = engine.activeEvents();
        assertTrue("cached unmodifiable view avoids per-frame wrapper allocation", view1 == view2);
        assertTrue(view1.isEmpty());

        assertTrue(engine.triggerFlash(1000L));
        assertEquals(1, view1.size());
        engine.pruneFlashes(5000L);
        assertTrue(view1.isEmpty());
    }
}
