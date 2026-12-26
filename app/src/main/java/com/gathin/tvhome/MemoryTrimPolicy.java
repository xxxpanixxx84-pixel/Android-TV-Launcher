package com.gathin.tvhome;

import android.content.ComponentCallbacks2;

/**
 * Memory that affects the picture is released only when Home is not on screen. While Home is stopped, the ordinary
 * trip to another app (UI_HIDDEN) releases too, but only through MainActivity's delayed background release, so a quick
 * switch away and back keeps everything warm.
 */
final class MemoryTrimPolicy {
    private MemoryTrimPolicy() {
    }

    static boolean shouldRelease(int level, boolean homeStarted) {
        if (homeStarted) return false;
        return level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
                || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
                || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL;
    }

    /** Real memory pressure while Home is stopped: release at once instead of waiting for the delayed release. */
    static boolean shouldReleaseNow(int level, boolean homeStarted) {
        return level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && shouldRelease(level, homeStarted);
    }
}
