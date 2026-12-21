package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;

import java.util.List;

/**
 * Animated Assassin's Creed storm wallpaper with red sheet lightning above the clouds
 * ("Wetterleuchten über den Wolken", v3.7.7). Draw order matches the approved preview:
 *   1. Base wallpaper (storm_city_wallpaper.jpg, original ARGB_8888 brightness), center-cropped for any TV
 *      resolution/aspect ratio.
 *   2. 1-2 localized fiery-crimson cloud patches (storm_clouds_red_glow.webp via pre-allocated ComposeShader),
 *      ONLY on remote control input (0 red glow when idle). No lightning bolt lines.
 *   3. Gothic skyline occlusion (storm_skyline_fg.webp) so dome & spires stay crisply in front.
 *   4. Far-distant & mid-ground misty atmospheric rain over the sky & city (batched drawLines).
 *   5. Hooded Assassin + stone parapet cutout (storm_assassin_fg.webp) in front of the city rain.
 *   6. Sparse, soft, low-contrast foreground rain in front of the Assassin (batched drawLines).
 */
public final class StormLightningView extends View {
    private static final long FRAME_INTERVAL_MS = 28L; // ~35 fps: smooth and light on TV GPUs

    private static final int[] CLOUD_FALLOFF_COLORS = {
            0xFFFFFFFF,
            0xD8FFFFFF,
            0x78FFFFFF,
            0x1EFFFFFF,
            0x00FFFFFF,
    };
    private static final float[] CLOUD_FALLOFF_STOPS = {
            0.0f, 0.28f, 0.58f, 0.82f, 1.0f,
    };
    /** Peak paint alpha of a full-strength cloud patch (matches the approved preview). */
    private static final float CLOUD_PEAK_ALPHA = 242f;

    // Layer-batched rain colors (cool dark storm-grey, matching each layer's original midpoint alpha).
    private static final int RAIN_COLOR_FAR = Color.argb(20, 150, 162, 178);
    private static final int RAIN_COLOR_MID = Color.argb(29, 164, 176, 192);
    private static final int RAIN_COLOR_FG = Color.argb(23, 170, 182, 198);

    private final StormLightningEngine engine = new StormLightningEngine();
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint cloudGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint rainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix wallpaperMatrix = new Matrix();
    private final Matrix radialMatrix = new Matrix();
    private final RadialGradient cloudFalloffRadial = new RadialGradient(
            0f, 0f, 1f, CLOUD_FALLOFF_COLORS, CLOUD_FALLOFF_STOPS, Shader.TileMode.CLAMP);
    private final float density;

    // Pre-allocated per-layer line buffers so all 284 rain drops render in 3 batched drawLines() calls.
    private final float[] rainLinesFar = new float[StormLightningEngine.RAIN_FAR_COUNT * 4];
    private final float[] rainLinesMid = new float[StormLightningEngine.RAIN_MID_COUNT * 4];
    private final float[] rainLinesFg = new float[StormLightningEngine.RAIN_FG_COUNT * 4];

    private Bitmap wallpaper;
    private Bitmap cloudGlowBitmap;
    private BitmapShader cloudBitmapShader;
    private ComposeShader cloudComposeShader;
    private Bitmap skylineFgBitmap;
    private Bitmap assassinFgBitmap;
    private boolean assetsLoaded;

    private int lastLayoutW;
    private int lastLayoutH;

    private boolean active;
    private boolean loopScheduled;
    private long lastFrameMs;

    private final Runnable frameTick = new Runnable() {
        @Override
        public void run() {
            loopScheduled = false;
            if (!shouldAnimate()) return;
            invalidate();
            scheduleNextFrame();
        }
    };

    public StormLightningView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        rainPaint.setStyle(Paint.Style.STROKE);
        rainPaint.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Keys that represent remote navigation / interaction and should summon sheet lightning. */
    static boolean isTriggerKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_TAB:
            case KeyEvent.KEYCODE_SPACE:
                return true;
            default:
                return false;
        }
    }

    /** Called by MainActivity onResume/onPause and when switching backgrounds. */
    void setActive(boolean active) {
        if (this.active == active) {
            if (active && shouldAnimate()) ensureLoopRunning();
            return;
        }
        this.active = active;
        if (active) {
            lastFrameMs = SystemClock.uptimeMillis();
            if (shouldAnimate()) {
                invalidate();
                ensureLoopRunning();
            }
        } else {
            stopLoop();
            engine.clearFlashes();
        }
    }

    /** Summon one random red sheet-lightning event (subject to engine cooldown). */
    void triggerLightning() {
        if (!shouldAnimate()) return;
        long now = SystemClock.uptimeMillis();
        if (engine.triggerFlash(now)) {
            invalidate();
            ensureLoopRunning();
        }
    }

    /** Frees all 4 full-quality storm bitmaps and shaders when hidden or under memory trim. */
    void releaseAssets() {
        stopLoop();
        engine.clearFlashes();
        cloudGlowPaint.setShader(null);
        cloudComposeShader = null;
        cloudBitmapShader = null;
        if (wallpaper != null) {
            wallpaper.recycle();
            wallpaper = null;
        }
        if (cloudGlowBitmap != null) {
            cloudGlowBitmap.recycle();
            cloudGlowBitmap = null;
        }
        if (skylineFgBitmap != null) {
            skylineFgBitmap.recycle();
            skylineFgBitmap = null;
        }
        if (assassinFgBitmap != null) {
            assassinFgBitmap.recycle();
            assassinFgBitmap = null;
        }
        assetsLoaded = false;
        lastLayoutW = 0;
        lastLayoutH = 0;
    }

    private boolean shouldAnimate() {
        return active && isAttachedToWindow()
                && getVisibility() == VISIBLE
                && getWindowVisibility() == VISIBLE;
    }

    private void ensureLoopRunning() {
        if (!loopScheduled && shouldAnimate()) {
            scheduleNextFrame();
        }
    }

    private void scheduleNextFrame() {
        loopScheduled = true;
        postOnAnimationDelayed(frameTick, FRAME_INTERVAL_MS);
    }

    private void stopLoop() {
        if (loopScheduled) {
            removeCallbacks(frameTick);
            loopScheduled = false;
        }
    }

    private void ensureAssets() {
        if (assetsLoaded) return;
        assetsLoaded = true;

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;

        wallpaper = BitmapFactory.decodeResource(getResources(), R.drawable.storm_city_wallpaper, opts);
        cloudGlowBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.storm_clouds_red_glow, opts);
        if (cloudGlowBitmap != null) {
            cloudBitmapShader = new BitmapShader(
                    cloudGlowBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            cloudComposeShader = new ComposeShader(
                    cloudBitmapShader, cloudFalloffRadial, PorterDuff.Mode.DST_IN);
            cloudGlowPaint.setShader(cloudComposeShader);
        }
        skylineFgBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.storm_skyline_fg, opts);
        assassinFgBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.storm_assassin_fg, opts);
        lastLayoutW = 0; // force cover matrix sync
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && shouldAnimate()) {
            lastFrameMs = SystemClock.uptimeMillis();
            invalidate();
            ensureLoopRunning();
        } else {
            stopLoop();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && shouldAnimate()) {
            lastFrameMs = SystemClock.uptimeMillis();
            invalidate();
            ensureLoopRunning();
        } else {
            stopLoop();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (shouldAnimate()) {
            lastFrameMs = SystemClock.uptimeMillis();
            ensureLoopRunning();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopLoop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;

        ensureAssets();
        updateCoverMatrices(w, h);

        // Layer 1: Base wallpaper
        if (wallpaper != null) {
            canvas.drawBitmap(wallpaper, wallpaperMatrix, bitmapPaint);
        } else {
            canvas.drawColor(0xFF0A0D12);
        }

        long now = SystemClock.uptimeMillis();
        if (active) {
            float dt = lastFrameMs > 0L ? (now - lastFrameMs) / 1000f : 0.028f;
            lastFrameMs = now;
            engine.advanceRain(dt);
        }
        engine.pruneFlashes(now);

        List<StormLightningEngine.FlashEvent> events = engine.activeEvents();
        if (!events.isEmpty()) {
            // Layer 2: Localized fiery-crimson sheet lightning shining through the cloud deck
            drawCloudFlashes(canvas, w, h, events, now);
            // Layer 3: Gothic skyline occlusion (dome & spires crisply IN FRONT of the glowing clouds)
            if (skylineFgBitmap != null) {
                canvas.drawBitmap(skylineFgBitmap, wallpaperMatrix, bitmapPaint);
            }
        }

        // Layer 4: Far-distant & mid-ground misty atmospheric rain (behind Assassin, over city)
        drawBackgroundRain(canvas, w, h);

        // Layer 5: Hooded Assassin + stone parapet foreground cutout (IN FRONT OF city rain!)
        if (assassinFgBitmap != null) {
            canvas.drawBitmap(assassinFgBitmap, wallpaperMatrix, bitmapPaint);
        }

        // Layer 6: Sparse, soft, low-contrast foreground rain (in front of Assassin)
        drawForegroundRain(canvas, w, h);
    }

    private void updateCoverMatrices(int w, int h) {
        if (w == lastLayoutW && h == lastLayoutH) return;
        lastLayoutW = w;
        lastLayoutH = h;

        if (wallpaper != null) {
            int bw = wallpaper.getWidth();
            int bh = wallpaper.getHeight();
            if (bw > 0 && bh > 0) {
                float scale = Math.max(w / (float) bw, h / (float) bh);
                float dx = (w - bw * scale) * 0.5f;
                float dy = (h - bh * scale) * 0.5f;
                wallpaperMatrix.reset();
                wallpaperMatrix.postScale(scale, scale);
                wallpaperMatrix.postTranslate(dx, dy);
            }
        }
        if (cloudGlowBitmap != null && cloudBitmapShader != null) {
            cloudBitmapShader.setLocalMatrix(wallpaperMatrix);
        }
    }

    private void drawCloudFlashes(Canvas canvas, int w, int h,
                                  List<StormLightningEngine.FlashEvent> events, long now) {
        if (cloudComposeShader == null) return;
        for (int e = 0; e < events.size(); e++) {
            StormLightningEngine.FlashEvent event = events.get(e);
            List<StormLightningEngine.CloudFlash> patches = event.patches;
            for (int p = 0; p < patches.size(); p++) {
                StormLightningEngine.CloudFlash patch = patches.get(p);
                float glow = patch.glowAt(event, now);
                if (glow <= 0.01f) continue;

                drawCloudGlowPool(canvas,
                        patch.centerX * w,
                        patch.centerY * h,
                        patch.radiusX * w,
                        patch.radiusY * h,
                        Math.min(255, Math.round(glow * CLOUD_PEAK_ALPHA)));
            }
        }
    }

    private void drawCloudGlowPool(Canvas canvas, float cx, float cy,
                                   float rx, float ry, int alpha) {
        if (alpha <= 0 || rx <= 1f || ry <= 1f || cloudComposeShader == null) return;
        radialMatrix.reset();
        radialMatrix.postScale(rx, ry);
        radialMatrix.postTranslate(cx, cy);
        cloudFalloffRadial.setLocalMatrix(radialMatrix);

        cloudGlowPaint.setAlpha(alpha);
        canvas.drawRect(cx - rx, cy - ry, cx + rx, cy + ry, cloudGlowPaint);
    }

    private void drawBackgroundRain(Canvas canvas, int w, int h) {
        StormLightningEngine.RainDrop[] drops = engine.rainDrops();
        int farEnd = StormLightningEngine.RAIN_FAR_COUNT;
        int midEnd = farEnd + StormLightningEngine.RAIN_MID_COUNT;
        drawRainBatch(canvas, drops, 0, farEnd, rainLinesFar, RAIN_COLOR_FAR, 0.50f, w, h);
        drawRainBatch(canvas, drops, farEnd, midEnd, rainLinesMid, RAIN_COLOR_MID, 0.72f, w, h);
    }

    private void drawForegroundRain(Canvas canvas, int w, int h) {
        StormLightningEngine.RainDrop[] drops = engine.rainDrops();
        int fgStart = StormLightningEngine.RAIN_FAR_COUNT + StormLightningEngine.RAIN_MID_COUNT;
        drawRainBatch(canvas, drops, fgStart, drops.length, rainLinesFg, RAIN_COLOR_FG, 0.95f, w, h);
    }

    private void drawRainBatch(Canvas canvas, StormLightningEngine.RainDrop[] drops,
                               int start, int end, float[] buf, int color,
                               float widthDp, int w, int h) {
        int idx = 0;
        int limit = Math.min(end, drops.length);
        for (int i = start; i < limit && idx + 3 < buf.length; i++) {
            StormLightningEngine.RainDrop d = drops[i];
            float x0 = d.x * w;
            float y0 = d.y * h;
            float dy = d.length * h;
            buf[idx++] = x0;
            buf[idx++] = y0;
            buf[idx++] = x0 + dy * StormLightningEngine.RAIN_SLANT;
            buf[idx++] = y0 + dy;
        }
        if (idx > 0) {
            rainPaint.setColor(color);
            rainPaint.setStrokeWidth(Math.max(0.65f, widthDp * density));
            canvas.drawLines(buf, 0, idx, rainPaint);
        }
    }
}
