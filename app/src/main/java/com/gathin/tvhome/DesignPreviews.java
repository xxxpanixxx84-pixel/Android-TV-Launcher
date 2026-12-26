package com.gathin.tvhome;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

/**
 * Downsampled preview thumbnails of the two built-in backgrounds for Launcher settings and the design gallery.
 * The 4K storm artwork is never decoded at full size just for a small thumbnail.
 */
final class DesignPreviews {
    private DesignPreviews() {
    }

    /** Rounds an ImageView's corners to the 12dp radius of {@code design_none_preview}. */
    static void roundCorners(final ImageView view) {
        final float radius = 12f * view.getResources().getDisplayMetrics().density;
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        view.setClipToOutline(true);
    }

    /**
     * Decodes the preview of {@code background}, subsampled so it stays at least {@code maxW x maxH}
     * (power-of-two {@code inSampleSize}). The storm preview composites the assassin foreground over the city.
     */
    static Bitmap decode(Resources res, LauncherBackground background, int maxW, int maxH) {
        if (background != LauncherBackground.STORM) {
            return decodeSampled(res, R.drawable.ninja_wallpaper, maxW, maxH);
        }
        Bitmap city = decodeSampled(res, R.drawable.storm_heavy_city_wallpaper, maxW, maxH);
        if (city == null) return null;
        // The assassin foreground carries transparency, so it keeps its alpha channel.
        Bitmap fg = decodeSampled(res, R.drawable.storm_heavy_assassin_fg, maxW, maxH, Bitmap.Config.ARGB_8888);
        if (fg == null) return city;
        Bitmap composed = city;
        try {
            if (!city.isMutable()) {
                composed = city.copy(Bitmap.Config.RGB_565, true);
                if (composed == null) composed = city;   // no room for a copy: show the city alone
            }
            Canvas canvas = new Canvas(composed);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(fg, null, new Rect(0, 0, composed.getWidth(), composed.getHeight()), paint);
        } catch (OutOfMemoryError e) {
            if (composed != city) composed.recycle();
            composed = city;
        } finally {
            fg.recycle();
            if (composed != city) city.recycle();
        }
        return composed;
    }

    private static Bitmap decodeSampled(Resources res, int resId, int maxW, int maxH) {
        return decodeSampled(res, resId, maxW, maxH, Bitmap.Config.RGB_565);
    }

    private static Bitmap decodeSampled(Resources res, int resId, int maxW, int maxH, Bitmap.Config config) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        bounds.inScaled = false;
        BitmapFactory.decodeResource(res, resId, bounds);
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxW, maxH);
        // Opaque artwork needs no alpha channel: RGB_565 halves the thumbnail's RAM.
        opts.inPreferredConfig = config;
        try {
            return BitmapFactory.decodeResource(res, resId, opts);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** Largest power of two that keeps the decoded image at least maxW x maxH. */
    static int sampleSize(int width, int height, int maxW, int maxH) {
        int sample = 1;
        if (width > 0 && height > 0 && maxW > 0 && maxH > 0) {
            while ((width / (sample * 2)) >= maxW && (height / (sample * 2)) >= maxH) {
                sample *= 2;
            }
        }
        return sample;
    }
}
