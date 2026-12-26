package com.gathin.tvhome;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;

import java.util.List;

/**
 * Animated 4K Assassin's Creed heavy-storm wallpaper with red sheet lightning above the clouds:
 * - 4K blood-smeared-dagger assets (storm_heavy_city_wallpaper.jpg and storm_heavy_assassin_fg.webp,
 *   OOM-safely capped to the surface resolution via decodeCapped()).
 * - 14 drifting diagonal rain curtains + 1,040 dense thunderstorm drops across 3 depth layers
 *   (with gothic skyline occlusion every frame).
 * - 118 live animated rain splashes/beading impacts along the assassin's suit and stone ground.
 * - Zero per-frame allocations; all bitmaps and line buffers are released when hidden or trimmed.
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
    /** Peak paint alpha of a full-strength cloud patch. */
    private static final float CLOUD_PEAK_ALPHA = 242f;

    private static final int RAIN_COLOR_FAR = Color.argb(56, 150, 164, 182);
    private static final int RAIN_COLOR_MID = Color.argb(74, 166, 178, 196);
    private static final int RAIN_COLOR_FG = Color.argb(34, 172, 184, 200);
    private static final int SPLASH_RAY_COLOR = Color.argb(158, 206, 222, 240);
    private static final int SPLASH_DOT_COLOR = Color.argb(168, 214, 228, 244);
    private static final int SPRAY_MIST_COLOR = Color.argb(16, 176, 192, 212);

    private static final int[] CURTAIN_GRADIENT_COLORS = {
            0x0098A6B8,
            0xFF98A6B8,
            0x0098A6B8,
    };
    private static final float[] CURTAIN_GRADIENT_STOPS = {0.0f, 0.5f, 1.0f};

    private final StormLightningEngine engine = new StormLightningEngine();
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint cloudGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint rainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint splashLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint splashDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint curtainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sprayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Matrix wallpaperMatrix = new Matrix();
    private final Matrix overlayMatrix = new Matrix();
    private final Matrix radialMatrix = new Matrix();
    private final Matrix curtainMatrix = new Matrix();
    private final Path curtainPath = new Path();
    private final RadialGradient cloudFalloffRadial = new RadialGradient(
            0f, 0f, 1f, CLOUD_FALLOFF_COLORS, CLOUD_FALLOFF_STOPS, Shader.TileMode.CLAMP);
    private final LinearGradient curtainGradient = new LinearGradient(
            0f, 0f, 1f, 0f, CURTAIN_GRADIENT_COLORS, CURTAIN_GRADIENT_STOPS, Shader.TileMode.CLAMP);
    private final float density;

    // Lazily allocated only while the storm wallpaper is active, freed on releaseAssets().
    private float[] rainLinesFar;
    private float[] rainLinesMid;
    private float[] rainLinesFg;
    private float[] splashLines;
    private float[] splashPoints;
    private float[] sprayPoints;

    private Bitmap wallpaper;
    private Bitmap cloudGlowBitmap;
    private BitmapShader cloudBitmapShader;
    private ComposeShader cloudComposeShader;
    private Bitmap skylineFgBitmap;
    private Bitmap assassinFgBitmap;
    private boolean assetsLoaded;
    private boolean assetsLoading;
    /** Out of memory while decoding: keep the dark background instead of retrying on every frame. */
    private boolean assetsFailed;
    /** Bumped by releaseAssets(): a decode started before that is stale and discarded on the UI thread. */
    private int loadGeneration;

    private int lastLayoutW;
    private int lastLayoutH;
    private float coverDx;
    private float coverDy;
    private float coverDrawW;
    private float coverDrawH;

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

        splashLinePaint.setStyle(Paint.Style.STROKE);
        splashLinePaint.setStrokeCap(Paint.Cap.ROUND);
        splashLinePaint.setColor(SPLASH_RAY_COLOR);

        splashDotPaint.setStyle(Paint.Style.STROKE);
        splashDotPaint.setStrokeCap(Paint.Cap.ROUND);
        splashDotPaint.setColor(SPLASH_DOT_COLOR);

        curtainPaint.setStyle(Paint.Style.FILL);
        curtainPaint.setShader(curtainGradient);

        sprayPaint.setStyle(Paint.Style.STROKE);
        sprayPaint.setStrokeCap(Paint.Cap.ROUND);
        sprayPaint.setColor(SPRAY_MIST_COLOR);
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

    private void ensureBuffers() {
        if (rainLinesFar == null) {
            rainLinesFar = new float[StormLightningEngine.RAIN_FAR_COUNT * 4];
            rainLinesMid = new float[StormLightningEngine.RAIN_MID_COUNT * 4];
            rainLinesFg = new float[StormLightningEngine.RAIN_FG_COUNT * 4];
            splashLines = new float[StormLightningEngine.SPLASH_COUNT * 3 * 4];
            splashPoints = new float[StormLightningEngine.SPLASH_COUNT * 2 * 2];
            sprayPoints = new float[StormLightningEngine.SPLASH_COUNT * 2];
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

    /**
     * Frees all storm bitmaps, shaders, and line buffers when hidden, stopped or under memory trim.
     * The bitmaps are only dropped, never recycled: on API 26+ the HWUI RenderThread may still hold the
     * previous display list that draws them, and drawing a recycled bitmap crashes
     * ("Canvas: trying to use a recycled bitmap"). Unreferenced bitmaps are freed by the GC instead.
     * A decode still running in the background becomes stale (loadGeneration) and its result is dropped.
     * The next onDraw() starts a new background decode via ensureAssets().
     */
    void releaseAssets() {
        loadGeneration++;
        assetsLoading = false;
        assetsFailed = false;
        stopLoop();
        engine.clearFlashes();
        cloudGlowPaint.setShader(null);
        cloudComposeShader = null;
        cloudBitmapShader = null;
        wallpaper = null;
        cloudGlowBitmap = null;
        skylineFgBitmap = null;
        assassinFgBitmap = null;
        rainLinesFar = null;
        rainLinesMid = null;
        rainLinesFg = null;
        splashLines = null;
        splashPoints = null;
        sprayPoints = null;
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

    /**
     * Decodes a resource in ARGB_8888, downsampling with power-of-2 inSampleSize only when the
     * source exceeds the surface dimensions (e.g. 4K drawable on a 1080p TV decodes at 1080p to
     * save 75% RAM, while a 4K surface decodes full native 3840x2160).
     */
    private static Bitmap decodeCapped(Resources res, int resId, int targetW, int targetH) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        bounds.inScaled = false;
        BitmapFactory.decodeResource(res, resId, bounds);

        int sampleSize = 1;
        if (targetW > 0 && targetH > 0 && bounds.outWidth > 0 && bounds.outHeight > 0) {
            while ((bounds.outWidth / (sampleSize * 2)) >= targetW
                    && (bounds.outHeight / (sampleSize * 2)) >= targetH) {
                sampleSize *= 2;
            }
        }

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        opts.inSampleSize = sampleSize;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeResource(res, resId, opts);
    }

    /** Decoded storm layers, handed from the decode thread to the UI thread as one piece. */
    private static final class DecodedAssets {
        Bitmap wallpaper;
        Bitmap assassinFg;
        Bitmap cloudGlow;
        Bitmap skylineFg;
    }

    /** Starts one background decode of the storm layers (full ARGB_8888) unless they are loaded or loading. */
    private void ensureAssets(int targetW, int targetH) {
        if (assetsLoaded || assetsLoading || assetsFailed) return;
        assetsLoading = true;
        final int generation = loadGeneration;
        final Resources res = getResources();
        DesignDecodeExecutor.execute(() -> {
            DecodedAssets decoded = new DecodedAssets();
            boolean failed = false;
            try {
                decoded.wallpaper = decodeCapped(res, R.drawable.storm_heavy_city_wallpaper, targetW, targetH);
                decoded.assassinFg = decodeCapped(res, R.drawable.storm_heavy_assassin_fg, targetW, targetH);
                BitmapFactory.Options overlayOpts = new BitmapFactory.Options();
                overlayOpts.inScaled = false;
                overlayOpts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                decoded.cloudGlow = BitmapFactory.decodeResource(res, R.drawable.storm_clouds_red_glow, overlayOpts);
                decoded.skylineFg = BitmapFactory.decodeResource(res, R.drawable.storm_skyline_fg, overlayOpts);
            } catch (OutOfMemoryError e) {
                decoded = null;   // never drawn yet, so dropping the references is enough (no recycle needed)
                failed = true;
            }
            final DecodedAssets result = decoded;
            final boolean resultFailed = failed;
            post(() -> applyDecodedAssets(result, resultFailed, generation));
        });
    }

    /** UI thread: takes the decoded layers unless they were released meanwhile or the view is detached. */
    private void applyDecodedAssets(DecodedAssets decoded, boolean failed, int generation) {
        if (generation != loadGeneration) return;   // released meanwhile; releaseAssets() already reset loading
        if (!isAttachedToWindow()) {
            assetsLoading = false;   // dropped; onAttachedToWindow()/onDraw() starts a new decode
            return;
        }
        assetsLoading = false;
        if (failed || decoded == null) {
            assetsFailed = true;
            return;
        }
        assetsLoaded = true;
        ensureBuffers();
        wallpaper = decoded.wallpaper;
        assassinFgBitmap = decoded.assassinFg;
        cloudGlowBitmap = decoded.cloudGlow;
        if (cloudGlowBitmap != null) {
            cloudBitmapShader = new BitmapShader(
                    cloudGlowBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            cloudComposeShader = new ComposeShader(
                    cloudBitmapShader, cloudFalloffRadial, PorterDuff.Mode.DST_IN);
            cloudGlowPaint.setShader(cloudComposeShader);
        }
        skylineFgBitmap = decoded.skylineFg;
        lastLayoutW = 0; // force cover matrix sync
        invalidate();
        ensureLoopRunning();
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
        if (getVisibility() == VISIBLE && !assetsLoaded) invalidate();   // a decode dropped while detached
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

        ensureAssets(w, h);
        if (!assetsLoaded) {
            // Still decoding in the background (or out of memory): a clean dark fill, no white flash.
            canvas.drawColor(0xFF101419);
            return;
        }
        updateCoverMatrices(w, h);

        // 1. Base 4K wallpaper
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

        // 2. Remote-triggered crimson sheet lightning over clouds
        List<StormLightningEngine.FlashEvent> events = engine.activeEvents();
        if (!events.isEmpty()) {
            drawCloudFlashes(canvas, w, h, events, now);
        }
        // 3. Far rain curtains + 560 fine dense distant drops (BEHIND skyline!)
        drawFarRain(canvas, w, h);
        // 4. Gothic skyline occlusion drawn every frame so far rain sits genuinely behind the city
        if (skylineFgBitmap != null) {
            canvas.drawBitmap(skylineFgBitmap, overlayMatrix, bitmapPaint);
        }
        // 5. Heavy mid-depth downpour (440 drops over city, behind Assassin)
        drawMidRain(canvas, w, h);
        // 6. 4K Hooded Assassin + stone parapet cutout (with blood-smeared dagger)
        if (assassinFgBitmap != null) {
            canvas.drawBitmap(assassinFgBitmap, wallpaperMatrix, bitmapPaint);
        }
        // 7. Live animated suit & rooftop/ground rain splashes and beading
        drawSplashes(canvas);
        // 8. Soft foreground rain (40 drops in front of Assassin)
        drawFgRain(canvas, w, h);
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
                coverDrawW = bw * scale;
                coverDrawH = bh * scale;
                coverDx = (w - coverDrawW) * 0.5f;
                coverDy = (h - coverDrawH) * 0.5f;
                wallpaperMatrix.setScale(scale, scale);
                wallpaperMatrix.postTranslate(coverDx, coverDy);
            }
        } else {
            coverDx = 0f;
            coverDy = 0f;
            coverDrawW = w;
            coverDrawH = h;
        }

        Bitmap overlayRef = skylineFgBitmap != null ? skylineFgBitmap : cloudGlowBitmap;
        if (overlayRef != null) {
            int ow = overlayRef.getWidth();
            int oh = overlayRef.getHeight();
            if (ow > 0 && oh > 0) {
                float scale = Math.max(w / (float) ow, h / (float) oh);
                float dx = (w - ow * scale) * 0.5f;
                float dy = (h - oh * scale) * 0.5f;
                overlayMatrix.setScale(scale, scale);
                overlayMatrix.postTranslate(dx, dy);
                if (cloudBitmapShader != null) {
                    cloudBitmapShader.setLocalMatrix(overlayMatrix);
                }
            }
        }
    }

    private void drawCloudFlashes(Canvas canvas, int w, int h,
                                  List<StormLightningEngine.FlashEvent> events, long now) {
        if (cloudComposeShader == null) return;
        for (int i = 0; i < events.size(); i++) {
            StormLightningEngine.FlashEvent ev = events.get(i);
            List<StormLightningEngine.CloudFlash> patches = ev.patches;
            for (int j = 0; j < patches.size(); j++) {
                StormLightningEngine.CloudFlash p = patches.get(j);
                float glow = p.glowAt(ev, now);
                if (glow <= 0.008f) continue;
                drawCloudPatch(canvas,
                        p.centerX * w, p.centerY * h,
                        p.radiusX * w, p.radiusY * w,
                        Math.min(255, Math.round(glow * CLOUD_PEAK_ALPHA)));
            }
        }
    }

    private void drawCloudPatch(Canvas canvas, float cx, float cy,
                                float rx, float ry, int alpha) {
        if (alpha <= 0 || rx <= 1f || ry <= 1f || cloudComposeShader == null) return;

        radialMatrix.setScale(rx, ry);
        radialMatrix.postTranslate(cx, cy);
        cloudFalloffRadial.setLocalMatrix(radialMatrix);

        cloudGlowPaint.setAlpha(alpha);
        canvas.drawRect(cx - rx, cy - ry, cx + rx, cy + ry, cloudGlowPaint);
    }

    private void drawFarRain(Canvas canvas, int w, int h) {
        StormLightningEngine.RainCurtain[] curtains = engine.rainCurtains();
        float slantDx = StormLightningEngine.SLANT_FAR * h;
        for (int i = 0; i < curtains.length; i++) {
            StormLightningEngine.RainCurtain c = curtains[i];
            float x0 = c.x * w;
            float cw = c.width * w;
            curtainPath.rewind();
            curtainPath.moveTo(x0, 0f);
            curtainPath.lineTo(x0 + cw, 0f);
            curtainPath.lineTo(x0 + cw + slantDx, h);
            curtainPath.lineTo(x0 + slantDx, h);
            curtainPath.close();

            curtainMatrix.setScale(cw, 1f);
            curtainMatrix.postSkew(StormLightningEngine.SLANT_FAR, 0f);
            curtainMatrix.postTranslate(x0, 0f);
            curtainGradient.setLocalMatrix(curtainMatrix);
            curtainPaint.setAlpha(c.alpha);
            canvas.drawPath(curtainPath, curtainPaint);
        }

        StormLightningEngine.RainDrop[] drops = engine.rainDrops();
        drawRainBatch(canvas, drops, 0, StormLightningEngine.RAIN_FAR_COUNT,
                rainLinesFar, RAIN_COLOR_FAR, 0.50f, StormLightningEngine.SLANT_FAR, w, h);
    }

    private void drawMidRain(Canvas canvas, int w, int h) {
        StormLightningEngine.RainDrop[] drops = engine.rainDrops();
        int midStart = StormLightningEngine.RAIN_FAR_COUNT;
        int midEnd = midStart + StormLightningEngine.RAIN_MID_COUNT;
        drawRainBatch(canvas, drops, midStart, midEnd,
                rainLinesMid, RAIN_COLOR_MID, 0.76f, StormLightningEngine.SLANT_MID, w, h);
    }

    private void drawFgRain(Canvas canvas, int w, int h) {
        StormLightningEngine.RainDrop[] drops = engine.rainDrops();
        int fgStart = StormLightningEngine.RAIN_FAR_COUNT + StormLightningEngine.RAIN_MID_COUNT;
        drawRainBatch(canvas, drops, fgStart, drops.length,
                rainLinesFg, RAIN_COLOR_FG, 0.95f, StormLightningEngine.SLANT_FG, w, h);
    }

    private void drawSplashes(Canvas canvas) {
        StormLightningEngine.RainSplash[] splashes = engine.splashes();
        if (splashLines == null || splashPoints == null || sprayPoints == null) return;

        // Scale splash geometry relative to 720p reference height so sizes match cleanly on 1080p and 4K.
        float unit = coverDrawH / 720f;
        int lineIdx = 0;
        int ptIdx = 0;
        int sprayIdx = 0;

        for (int i = 0; i < splashes.length; i++) {
            StormLightningEngine.RainSplash s = splashes[i];
            float p = s.phase();
            if (p <= 0.02f || p >= 0.98f) continue;

            float sx = coverDx + s.x * coverDrawW;
            float sy = coverDy + s.y * coverDrawH;

            // Batched wet-spray mist halo at active impact point
            if (sprayIdx + 1 < sprayPoints.length) {
                sprayPoints[sprayIdx++] = sx;
                sprayPoints[sprayIdx++] = sy - 2.0f * unit;
            }

            // Core impact dot + detached beading micro-droplet
            if (ptIdx + 3 < splashPoints.length) {
                splashPoints[ptIdx++] = sx;
                splashPoints[ptIdx++] = sy;
                float beadDist = (3.2f + 4.8f * p) * s.scale * unit;
                splashPoints[ptIdx++] = sx + s.beadDx * beadDist;
                splashPoints[ptIdx++] = sy + s.beadDy * beadDist + 1.2f * p * p * unit;
            }

            // 2-3 outward V-rebound streaks along the surface normal
            float rayLen = (s.ground ? 5.6f : 4.2f) * s.scale * (0.45f + 0.70f * p) * unit;
            float startOff = rayLen * 0.24f * p;
            float grav = 1.0f * p * p * unit;

            if (lineIdx + 3 < splashLines.length) {
                splashLines[lineIdx++] = sx + s.dx1 * startOff;
                splashLines[lineIdx++] = sy + s.dy1 * startOff;
                splashLines[lineIdx++] = sx + s.dx1 * rayLen;
                splashLines[lineIdx++] = sy + s.dy1 * rayLen + grav;
            }
            if (lineIdx + 3 < splashLines.length) {
                splashLines[lineIdx++] = sx + s.dx2 * startOff;
                splashLines[lineIdx++] = sy + s.dy2 * startOff;
                splashLines[lineIdx++] = sx + s.dx2 * rayLen;
                splashLines[lineIdx++] = sy + s.dy2 * rayLen + grav;
            }
            if (s.rayCount >= 3 && lineIdx + 3 < splashLines.length) {
                splashLines[lineIdx++] = sx + s.dx3 * startOff;
                splashLines[lineIdx++] = sy + s.dy3 * startOff;
                splashLines[lineIdx++] = sx + s.dx3 * rayLen;
                splashLines[lineIdx++] = sy + s.dy3 * rayLen + grav;
            }
        }

        if (sprayIdx > 0) {
            sprayPaint.setStrokeWidth(Math.max(4.0f, 12.0f * unit));
            canvas.drawPoints(sprayPoints, 0, sprayIdx, sprayPaint);
        }
        if (lineIdx > 0) {
            splashLinePaint.setStrokeWidth(Math.max(1.0f, 0.75f * unit));
            canvas.drawLines(splashLines, 0, lineIdx, splashLinePaint);
        }
        if (ptIdx > 0) {
            splashDotPaint.setStrokeWidth(Math.max(1.5f, 1.35f * unit));
            canvas.drawPoints(splashPoints, 0, ptIdx, splashDotPaint);
        }
    }

    private void drawRainBatch(Canvas canvas, StormLightningEngine.RainDrop[] drops,
                               int start, int end, float[] buf, int color,
                               float widthDp, float slant, int w, int h) {
        if (buf == null) return;
        int idx = 0;
        int limit = Math.min(end, drops.length);
        for (int i = start; i < limit && idx + 3 < buf.length; i++) {
            StormLightningEngine.RainDrop d = drops[i];
            float x0 = d.x * w;
            float y0 = d.y * h;
            float dy = d.length * h;
            buf[idx++] = x0;
            buf[idx++] = y0;
            buf[idx++] = x0 + dy * slant;
            buf[idx++] = y0 + dy;
        }
        if (idx > 0) {
            rainPaint.setColor(color);
            rainPaint.setStrokeWidth(Math.max(0.65f, widthDp * density));
            canvas.drawLines(buf, 0, idx, rainPaint);
        }
    }
}
