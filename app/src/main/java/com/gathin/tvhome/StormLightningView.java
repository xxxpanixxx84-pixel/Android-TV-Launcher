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
 *   1. Base wallpaper (storm_city_wallpaper.jpg, original brightness), center-cropped for any TV
 *      resolution/aspect ratio.
 *   2. 1-2 localized fiery-crimson cloud patches (storm_clouds_red_glow.webp via ComposeShader),
 *      ONLY on remote control input (0 red glow when idle). No lightning bolt lines.
 *   3. Gothic skyline occlusion (storm_skyline_fg.webp) so dome & spires stay crisply in front.
 *   4. Far-distant & mid-ground misty atmospheric rain over the sky & city.
 *   5. Hooded Assassin + stone parapet cutout (storm_assassin_fg.webp) in front of the city rain.
 *   6. Sparse, soft, low-contrast foreground rain in front of the Assassin.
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

    private final StormLightningEngine engine = new StormLightningEngine();
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint cloudGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint rainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix wallpaperMatrix = new Matrix();
    private final Matrix radialMatrix = new Matrix();
    private final float density;

    private Bitmap wallpaper;
    private Bitmap cloudGlowBitmap;
    private BitmapShader cloudBitmapShader;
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

        wallpaper = BitmapFactory.decodeResource(getResources(), R.drawable.storm_city_wallpaper, opts);
        cloudGlowBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.storm_clouds_red_glow, opts);
        if (cloudGlowBitmap != null) {
            cloudBitmapShader = new BitmapShader(
                    cloudGlowBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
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
        drawRainLayers(canvas, w, h, 0, 1);

        // Layer 5: Hooded Assassin + stone parapet foreground cutout (IN FRONT OF city rain!)
        if (assassinFgBitmap != null) {
            canvas.drawBitmap(assassinFgBitmap, wallpaperMatrix, bitmapPaint);
        }

        // Layer 6: Sparse, soft, low-contrast foreground rain (in front of Assassin)
        drawRainLayers(canvas, w, h, 2, 2);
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
        if (cloudBitmapShader == null) return;
        for (int i = 0; i < events.size(); i++) {
            StormLightningEngine.FlashEvent event = events.get(i);
            List<StormLightningEngine.CloudFlash> patches = event.patches;
            for (int p = 0; p < patches.size(); p++) {
                StormLightningEngine.CloudFlash patch = patches.get(p);
                float glow = patch.glowAt(event, now);
                if (glow <= 0.01f) continue;
                drawCloudGlowPool(
                        canvas,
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
        if (alpha <= 0 || rx <= 1f || ry <= 1f) return;
        RadialGradient radial = new RadialGradient(
                0f, 0f, 1f, CLOUD_FALLOFF_COLORS, CLOUD_FALLOFF_STOPS, Shader.TileMode.CLAMP);
        radialMatrix.reset();
        radialMatrix.postScale(rx, ry);
        radialMatrix.postTranslate(cx, cy);
        radial.setLocalMatrix(radialMatrix);

        cloudGlowPaint.setShader(new ComposeShader(cloudBitmapShader, radial, PorterDuff.Mode.DST_IN));
        cloudGlowPaint.setAlpha(alpha);
        canvas.drawRect(cx - rx, cy - ry, cx + rx, cy + ry, cloudGlowPaint);
    }

    private void drawRainLayers(Canvas canvas, int w, int h, int minLayer, int maxLayer) {
        StormLightningEngine.RainDrop[] drops = engine.rainDrops();
        for (int i = 0; i < drops.length; i++) {
            StormLightningEngine.RainDrop d = drops[i];
            if (d.layer < minLayer || d.layer > maxLayer) continue;

            float x0 = d.x * w;
            float y0 = d.y * h;
            float dy = d.length * h;
            float dx = dy * StormLightningEngine.RAIN_SLANT;
            int a = Math.min(255, Math.round(d.alpha * 255f));

            // Cool dark storm-grey rain (never harsh bright white scratches on glass!)
            if (d.layer == 0) {
                rainPaint.setColor(Color.argb(a, 150, 162, 178));
            } else if (d.layer == 1) {
                rainPaint.setColor(Color.argb(a, 164, 176, 192));
            } else {
                rainPaint.setColor(Color.argb(a, 170, 182, 198));
            }
            rainPaint.setStrokeWidth(Math.max(0.65f, d.widthDp * density));
            canvas.drawLine(x0, y0, x0 + dx, y0 + dy, rainPaint);
        }
    }
}
