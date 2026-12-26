package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public final class DesignPreviewsTest {

    @Test
    public void fourKStormArtIsNeverDecodedFullSizeForThumbnails() {
        // Gallery card ~960x540: quarter size (960x540) instead of 3840x2160 (~33 MB).
        assertEquals(4, DesignPreviews.sampleSize(3840, 2160, 960, 540));
        // Settings card ~480x270: eighth size (480x270).
        assertEquals(8, DesignPreviews.sampleSize(3840, 2160, 480, 270));
    }

    @Test
    public void decodedThumbnailStaysAtLeastTheRequestedSize() {
        int[][] cases = {{3840, 2160, 960, 540}, {3840, 2160, 480, 270}, {1672, 941, 480, 270},
                {1672, 941, 960, 540}, {320, 180, 960, 540}};
        for (int[] c : cases) {
            int s = DesignPreviews.sampleSize(c[0], c[1], c[2], c[3]);
            assertTrue("power of two", s >= 1 && (s & (s - 1)) == 0);
            if (c[0] >= c[2] && c[1] >= c[3]) {
                assertTrue("not smaller than target", c[0] / s >= c[2] && c[1] / s >= c[3]);
            } else {
                assertEquals(1, s);
            }
        }
    }

    @Test
    public void unknownBoundsFallBackToNoSubsampling() {
        assertEquals(1, DesignPreviews.sampleSize(-1, -1, 480, 270));
        assertEquals(1, DesignPreviews.sampleSize(3840, 2160, 0, 0));
    }

    @Test
    public void bothBackgroundsHaveTheirOwnGalleryDescription() {
        assertEquals(2, LauncherBackground.values().length);
        assertNotEquals(0, LauncherBackground.NINJA.descriptionRes());
        assertNotEquals(0, LauncherBackground.STORM.descriptionRes());
        assertNotEquals(LauncherBackground.NINJA.descriptionRes(), LauncherBackground.STORM.descriptionRes());
    }
}
