package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Pure-JVM simulation engine for the Assassin's Creed storm wallpaper (v3.7.7 "Wetterleuchten"):
 * - Pure red sheet lightning ABOVE/BEHIND the cloud deck: no visible lightning bolt lines at all.
 *   Each remote input lights up 1-2 localized cloud patches (CloudFlash) in fiery crimson, using the
 *   real cloud structure of storm_clouds_red_glow.webp, drawn behind storm_skyline_fg.webp.
 * - Zero red glow at rest; summoned only on remote control input.
 * - 3D-layered continuous slanted rain:
 *     Layer 0 (180 drops): Far distant misty rain behind Assassin over sky & distant city
 *     Layer 1 ( 80 drops): Mid-ground atmospheric city rain behind Assassin
 *     Layer 2 ( 24 drops): Sparse, soft, low-contrast foreground rain in front of Assassin
 */
final class StormLightningEngine {
    static final int MAX_ACTIVE_EVENTS = 3;
    static final long MIN_TRIGGER_INTERVAL_MS = 160L;
    static final long MIN_DURATION_MS = 650L;
    static final long MAX_DURATION_MS = 1000L;

    /** Strict left boundary protecting the Assassin silhouette (x = 0.00..0.31). */
    static final float CHARACTER_SAFE_MIN_X = 0.34f;

    static final float PATCH_MIN_X = 0.36f;
    static final float PATCH_MAX_X = 0.95f;
    static final float PATCH_MIN_Y = 0.06f;
    static final float PATCH_MAX_Y = 0.44f;
    /** Horizontal radius as fraction of screen width. */
    static final float PATCH_MIN_RADIUS = 0.20f;
    static final float PATCH_MAX_RADIUS = 0.42f;
    /** Second patch of a two-patch event is slightly softer. */
    static final float SECONDARY_MIN_STRENGTH = 0.70f;
    static final float SECONDARY_MAX_STRENGTH = 0.86f;
    static final long SECONDARY_MAX_DELAY_MS = 120L;

    static final int RAIN_FAR_COUNT = 180;
    static final int RAIN_MID_COUNT = 80;
    static final int RAIN_FG_COUNT = 24;
    static final int RAIN_COUNT = RAIN_FAR_COUNT + RAIN_MID_COUNT + RAIN_FG_COUNT;
    static final float RAIN_SLANT = 0.20f; // ~11.3 deg subtle wind slant

    /** One localized red cloud illumination patch ("Wetterleuchten über den Wolken"). */
    static final class CloudFlash {
        final float centerX;
        final float centerY;
        final float radiusX;
        final float radiusY;
        final float strength;
        final long phaseDelayMs;
        /** true = double-flicker pulse, false = single rolling cloud glow. */
        final boolean doubleFlicker;

        CloudFlash(float centerX, float centerY, float radiusX, float radiusY,
                   float strength, long phaseDelayMs, boolean doubleFlicker) {
            this.centerX = centerX;
            this.centerY = centerY;
            this.radiusX = radiusX;
            this.radiusY = radiusY;
            this.strength = strength;
            this.phaseDelayMs = phaseDelayMs;
            this.doubleFlicker = doubleFlicker;
        }

        /** Elliptical normalized flicker envelope [0..1]. */
        static float envelope(float t, boolean doubleFlicker) {
            if (t <= 0f || t >= 1f) return 0f;
            if (doubleFlicker) {
                if (t < 0.06f) {
                    float u = t / 0.06f;
                    return 0.55f + 0.45f * u;          // soft-sharp surge up
                }
                if (t < 0.15f) {
                    float u = (t - 0.06f) / 0.09f;
                    return 1.0f - 0.52f * u;           // quick dip
                }
                if (t < 0.26f) {
                    float u = (t - 0.15f) / 0.11f;
                    return 0.48f + 0.50f * (float) Math.sin(u * Math.PI); // bright re-pulse
                }
                if (t < 0.36f) {
                    float u = (t - 0.26f) / 0.10f;
                    return 0.48f + 0.38f * (float) Math.sin(u * Math.PI); // second flicker
                }
                float u = (t - 0.36f) / 0.64f;
                float remain = 1f - u;
                return 0.50f * remain * remain;        // lingering deep-crimson afterglow
            }
            if (t < 0.12f) {
                float u = t / 0.12f;
                return 0.35f + 0.60f * (float) Math.sin(u * Math.PI * 0.5); // soft rolling swell
            }
            if (t < 0.34f) {
                float u = (t - 0.12f) / 0.22f;
                return 0.95f - 0.25f * u;              // slow rolling decay
            }
            float u = (t - 0.34f) / 0.66f;
            float remain = 1f - u;
            return 0.70f * remain * remain;
        }

        /** Phase-delayed glow intensity [0..strength]. */
        float glowAt(FlashEvent parent, long nowMs) {
            long age = nowMs - parent.createdAtMs - phaseDelayMs;
            if (age <= 0L) return 0f;
            long span = parent.durationMs - phaseDelayMs;
            if (span <= 0L || age >= span) return 0f;
            return envelope(age / (float) span, doubleFlicker) * strength;
        }
    }

    /** One remote-input sheet-lightning event containing 1-2 cloud patches. */
    static final class FlashEvent {
        final long createdAtMs;
        final long durationMs;
        final List<CloudFlash> patches;

        FlashEvent(long createdAtMs, long durationMs, List<CloudFlash> patches) {
            this.createdAtMs = createdAtMs;
            this.durationMs = durationMs;
            this.patches = Collections.unmodifiableList(patches);
        }

        boolean isExpired(long nowMs) {
            return nowMs - createdAtMs >= durationMs;
        }
    }

    static final class RainDrop {
        float x;
        float y;
        final float length;
        final float speedY;
        final float alpha;
        final float widthDp;
        final int layer; // 0 = far distant mist, 1 = mid city (behind Assassin), 2 = sparse foreground

        RainDrop(float x, float y, float length, float speedY,
                 float alpha, float widthDp, int layer) {
            this.x = x;
            this.y = y;
            this.length = length;
            this.speedY = speedY;
            this.alpha = alpha;
            this.widthDp = widthDp;
            this.layer = layer;
        }
    }

    private final Random rng;
    private final List<FlashEvent> activeEvents = new ArrayList<>();
    private final List<FlashEvent> activeEventsView = Collections.unmodifiableList(activeEvents);
    private final RainDrop[] rainDrops = new RainDrop[RAIN_COUNT];
    private long lastTriggerMs = Long.MIN_VALUE;

    StormLightningEngine() {
        this(new Random());
    }

    StormLightningEngine(Random rng) {
        this.rng = rng;
        initRain();
    }

    private void initRain() {
        for (int i = 0; i < RAIN_COUNT; i++) {
            final int layer;
            final float length;
            final float speedY;
            final float alpha;
            final float widthDp;
            if (i < RAIN_FAR_COUNT) {
                layer = 0;
                length = range(0.016f, 0.028f);
                speedY = range(0.36f, 0.52f);
                alpha = range(0.05f, 0.11f);
                widthDp = 0.50f;
            } else if (i < RAIN_FAR_COUNT + RAIN_MID_COUNT) {
                layer = 1;
                length = range(0.028f, 0.044f);
                speedY = range(0.62f, 0.88f);
                alpha = range(0.08f, 0.15f);
                widthDp = 0.72f;
            } else {
                layer = 2;
                length = range(0.048f, 0.074f);
                speedY = range(1.02f, 1.35f);
                alpha = range(0.06f, 0.12f);
                widthDp = 0.95f;
            }
            rainDrops[i] = new RainDrop(
                    range(-0.12f, 1.05f),
                    range(-0.10f, 1.05f),
                    length,
                    speedY,
                    alpha,
                    widthDp,
                    layer
            );
        }
    }

    RainDrop[] rainDrops() {
        return rainDrops;
    }

    List<FlashEvent> activeEvents() {
        return activeEventsView;
    }

    void clearFlashes() {
        activeEvents.clear();
    }

    /** Advance continuous slanted rain by dt seconds (clamped to prevent jumps after resume). */
    void advanceRain(float dtSec) {
        if (dtSec <= 0f) return;
        float clampedDt = Math.min(dtSec, 0.08f);
        for (int i = 0; i < rainDrops.length; i++) {
            RainDrop d = rainDrops[i];
            float dy = d.speedY * clampedDt;
            d.y += dy;
            d.x += dy * RAIN_SLANT;
            if (d.y > 1.08f || d.x > 1.15f) {
                d.y = -d.length - rng.nextFloat() * 0.16f;
                d.x = range(-0.18f, 1.02f);
            }
        }
    }

    /** Remove expired sheet-lightning events without allocating an Iterator. */
    void pruneFlashes(long nowMs) {
        if (activeEvents.isEmpty()) return;
        for (int i = activeEvents.size() - 1; i >= 0; i--) {
            if (activeEvents.get(i).isExpired(nowMs)) {
                activeEvents.remove(i);
            }
        }
    }

    /**
     * Trigger one red sheet-lightning event (1-2 localized cloud patches) on remote input.
     * Respects cooldown and keeps at most MAX_ACTIVE_EVENTS simultaneous events.
     */
    boolean triggerFlash(long nowMs) {
        pruneFlashes(nowMs);
        if (lastTriggerMs != Long.MIN_VALUE && nowMs - lastTriggerMs < MIN_TRIGGER_INTERVAL_MS) {
            return false;
        }
        lastTriggerMs = nowMs;
        if (activeEvents.size() >= MAX_ACTIVE_EVENTS) {
            activeEvents.remove(0);
        }
        activeEvents.add(spawnEvent(nowMs));
        return true;
    }

    private FlashEvent spawnEvent(long nowMs) {
        long duration = MIN_DURATION_MS + (long) (rng.nextFloat() * (MAX_DURATION_MS - MIN_DURATION_MS));
        List<CloudFlash> patches = new ArrayList<>();

        float rx1 = range(PATCH_MIN_RADIUS, PATCH_MAX_RADIUS);
        float x1 = range(PATCH_MIN_X, PATCH_MAX_X);
        float y1 = range(PATCH_MIN_Y, PATCH_MAX_Y);
        patches.add(new CloudFlash(x1, y1, rx1, rx1 * range(0.72f, 0.86f),
                1.0f, 0L, rng.nextBoolean()));

        if (rng.nextBoolean()) {
            float rx2 = range(PATCH_MIN_RADIUS, PATCH_MAX_RADIUS * 0.85f);
            // Place the second patch clearly apart from the first one.
            float x2 = x1;
            for (int attempt = 0; attempt < 8 && Math.abs(x2 - x1) < 0.18f; attempt++) {
                x2 = range(PATCH_MIN_X, PATCH_MAX_X);
            }
            float y2 = range(PATCH_MIN_Y, PATCH_MAX_Y);
            long delay = 30L + (long) (rng.nextFloat() * (SECONDARY_MAX_DELAY_MS - 30L));
            patches.add(new CloudFlash(x2, y2, rx2, rx2 * range(0.72f, 0.86f),
                    range(SECONDARY_MIN_STRENGTH, SECONDARY_MAX_STRENGTH), delay, rng.nextBoolean()));
        }
        return new FlashEvent(nowMs, duration, patches);
    }

    private float range(float min, float max) {
        return min + rng.nextFloat() * (max - min);
    }
}
