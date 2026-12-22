package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Pure-JVM simulation engine for the 4K Assassin's Creed heavy-storm wallpaper:
 * - Pure red sheet lightning ABOVE/BEHIND the cloud deck: no visible lightning bolt lines at all.
 *   Each remote input lights up 1-2 localized cloud patches (CloudFlash) in fiery crimson, using the
 *   real cloud structure of storm_clouds_red_glow.webp, drawn behind storm_skyline_fg.webp.
 * - Zero red glow at rest; summoned only on remote control input.
 * - 1,040 dense thunderstorm drops (560 far + 440 mid + 40 fg), 14 drifting diagonal far rain
 *   curtains, and 118 animated suit/ground rain splashes (54 suit + 64 ground).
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

    // 4K Heavy Storm rain & splash constants.
    static final int RAIN_FAR_COUNT = 560;
    static final int RAIN_MID_COUNT = 440;
    static final int RAIN_FG_COUNT = 40;
    static final int RAIN_COUNT = RAIN_FAR_COUNT + RAIN_MID_COUNT + RAIN_FG_COUNT;
    static final float SLANT_FAR = 0.18f;
    static final float SLANT_MID = 0.23f;
    static final float SLANT_FG = 0.26f;

    static final int CURTAIN_COUNT = 14;
    static final int SUIT_SPLASH_COUNT = 54;
    static final int GROUND_SPLASH_COUNT = 64;
    static final int SPLASH_COUNT = SUIT_SPLASH_COUNT + GROUND_SPLASH_COUNT;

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
                    return 0.55f + 0.45f * u;
                }
                if (t < 0.15f) {
                    float u = (t - 0.06f) / 0.09f;
                    return 1.0f - 0.52f * u;
                }
                if (t < 0.26f) {
                    float u = (t - 0.15f) / 0.11f;
                    return 0.48f + 0.50f * (float) Math.sin(u * Math.PI);
                }
                if (t < 0.36f) {
                    float u = (t - 0.26f) / 0.10f;
                    return 0.48f + 0.38f * (float) Math.sin(u * Math.PI);
                }
                float u = (t - 0.36f) / 0.64f;
                float remain = 1f - u;
                return 0.50f * remain * remain;
            }
            if (t < 0.12f) {
                float u = t / 0.12f;
                return 0.35f + 0.60f * (float) Math.sin(u * Math.PI * 0.5);
            }
            if (t < 0.34f) {
                float u = (t - 0.12f) / 0.22f;
                return 0.95f - 0.25f * u;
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
        final int layer; // 0 = far distant mist, 1 = mid city (behind Assassin), 2 = foreground

        RainDrop(float x, float y, float length, float speedY, int layer) {
            this.x = x;
            this.y = y;
            this.length = length;
            this.speedY = speedY;
            this.layer = layer;
        }
    }

    /** Soft diagonal thunderstorm rain curtain drifting behind the skyline. */
    static final class RainCurtain {
        float x;
        final float width;
        final float speedX;
        final int alpha;

        RainCurtain(float x, float width, float speedX, int alpha) {
            this.x = x;
            this.width = width;
            this.speedX = speedX;
            this.alpha = alpha;
        }
    }

    /** Reusable rain-impact splash/beading particle on the suit or stone rooftop/parapet. */
    static final class RainSplash {
        final boolean ground;
        float x;
        float y;
        float age;
        float duration;
        float scale;
        int rayCount;
        float dx1;
        float dy1;
        float dx2;
        float dy2;
        float dx3;
        float dy3;
        float beadDx;
        float beadDy;

        RainSplash(boolean ground) {
            this.ground = ground;
        }

        float phase() {
            return duration > 0f ? Math.min(1f, Math.max(0f, age / duration)) : 0f;
        }
    }

    private final Random rng;
    private final List<FlashEvent> activeEvents = new ArrayList<>();
    private final List<FlashEvent> activeEventsView = Collections.unmodifiableList(activeEvents);
    private final RainDrop[] rainDrops = new RainDrop[RAIN_COUNT];
    private final RainCurtain[] rainCurtains = new RainCurtain[CURTAIN_COUNT];
    private final RainSplash[] splashes = new RainSplash[SPLASH_COUNT];
    private long lastTriggerMs = Long.MIN_VALUE;

    StormLightningEngine() {
        this(new Random());
    }

    StormLightningEngine(Random rng) {
        this.rng = rng;
        initStormParticles();
    }

    private void initStormParticles() {
        for (int i = 0; i < RAIN_COUNT; i++) {
            final int layer;
            final float length;
            final float speedY;
            if (i < RAIN_FAR_COUNT) {
                layer = 0;
                length = range(0.015f, 0.034f);
                speedY = range(0.58f, 0.85f);
            } else if (i < RAIN_FAR_COUNT + RAIN_MID_COUNT) {
                layer = 1;
                length = range(0.034f, 0.068f);
                speedY = range(1.05f, 1.50f);
            } else {
                layer = 2;
                length = range(0.052f, 0.090f);
                speedY = range(1.55f, 2.05f);
            }
            rainDrops[i] = new RainDrop(
                    range(-0.16f, 1.08f),
                    range(-0.12f, 1.06f),
                    length,
                    speedY,
                    layer
            );
        }

        for (int i = 0; i < CURTAIN_COUNT; i++) {
            rainCurtains[i] = new RainCurtain(
                    range(-0.15f, 1.05f),
                    range(0.05f, 0.14f),
                    range(0.018f, 0.042f),
                    10 + rng.nextInt(11)
            );
        }

        for (int i = 0; i < SPLASH_COUNT; i++) {
            boolean isGround = i >= SUIT_SPLASH_COUNT;
            RainSplash s = new RainSplash(isGround);
            respawnSplash(s);
            // Stagger initial phases so impacts do not pulse in lockstep.
            s.age = rng.nextFloat() * s.duration;
            splashes[i] = s;
        }
    }

    private void respawnSplash(RainSplash s) {
        float[] table = s.ground ? StormSplashAnchors.GROUND : StormSplashAnchors.SUIT;
        int count = s.ground ? StormSplashAnchors.GROUND_COUNT : StormSplashAnchors.SUIT_COUNT;
        int baseIdx = rng.nextInt(count) * StormSplashAnchors.STRIDE;
        s.x = table[baseIdx] + range(-0.0014f, 0.0014f);
        s.y = table[baseIdx + 1] + range(-0.0011f, 0.0011f);
        float nx = table[baseIdx + 2];
        float ny = table[baseIdx + 3];

        s.age = 0f;
        s.duration = range(0.18f, 0.32f);
        s.scale = s.ground ? range(0.85f, 1.30f) : range(0.70f, 1.12f);

        float baseAngle = (float) Math.atan2(ny, nx) + 0.14f; // slight wind push to the right
        float spread = s.ground ? 0.68f : 0.56f;
        s.rayCount = (s.ground && rng.nextFloat() < 0.65f) ? 3 : 2;
        if (s.rayCount == 2) {
            float a1 = baseAngle - spread * range(0.72f, 1.22f);
            float a2 = baseAngle + spread * range(0.72f, 1.22f);
            s.dx1 = (float) Math.cos(a1);
            s.dy1 = (float) Math.sin(a1);
            s.dx2 = (float) Math.cos(a2);
            s.dy2 = (float) Math.sin(a2);
            s.dx3 = 0f;
            s.dy3 = 0f;
        } else {
            float a1 = baseAngle - spread * range(0.75f, 1.20f);
            float a2 = baseAngle + range(-0.18f, 0.18f);
            float a3 = baseAngle + spread * range(0.75f, 1.20f);
            s.dx1 = (float) Math.cos(a1);
            s.dy1 = (float) Math.sin(a1);
            s.dx2 = (float) Math.cos(a2);
            s.dy2 = (float) Math.sin(a2);
            s.dx3 = (float) Math.cos(a3);
            s.dy3 = (float) Math.sin(a3);
        }

        float beadAngle = baseAngle + range(-0.92f, 1.02f);
        float beadMult = s.ground ? range(1.1f, 1.65f) : range(0.95f, 1.45f);
        s.beadDx = (float) Math.cos(beadAngle) * beadMult;
        s.beadDy = (float) Math.sin(beadAngle) * beadMult;
    }

    RainDrop[] rainDrops() {
        return rainDrops;
    }

    RainCurtain[] rainCurtains() {
        return rainCurtains;
    }

    RainSplash[] splashes() {
        return splashes;
    }

    List<FlashEvent> activeEvents() {
        return activeEventsView;
    }

    void clearFlashes() {
        activeEvents.clear();
    }

    /** Advance continuous heavy slanted rain, drifting curtains, and suit/ground splashes by dt seconds. */
    void advanceRain(float dtSec) {
        if (dtSec <= 0f) return;
        float clampedDt = Math.min(dtSec, 0.08f);

        for (int i = 0; i < rainDrops.length; i++) {
            RainDrop d = rainDrops[i];
            float dy = d.speedY * clampedDt;
            float slant = d.layer == 0 ? SLANT_FAR
                    : (d.layer == 1 ? SLANT_MID : SLANT_FG);
            d.y += dy;
            d.x += dy * slant;
            if (d.y > 1.08f || d.x > 1.18f) {
                d.y = -d.length - rng.nextFloat() * 0.16f;
                d.x = range(-0.22f, 1.04f);
            }
        }

        for (int i = 0; i < rainCurtains.length; i++) {
            RainCurtain c = rainCurtains[i];
            c.x += c.speedX * clampedDt;
            if (c.x > 1.18f) {
                c.x = -c.width - range(0.05f, 0.25f);
            }
        }

        for (int i = 0; i < splashes.length; i++) {
            RainSplash s = splashes[i];
            s.age += clampedDt;
            if (s.age >= s.duration) {
                respawnSplash(s);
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
