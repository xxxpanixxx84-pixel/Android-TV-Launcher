package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Private fork effect: two Sharingan irises follow the focused control. */
public final class EyeTrackerView extends View {
    private static final float SOURCE_W = 1672f;
    private static final float SOURCE_H = 941f;

    private static final float LEFT_CX = 591f;
    private static final float LEFT_CY = 368f;
    private static final float LEFT_APERTURE_X = 31f;
    private static final float LEFT_APERTURE_Y = 23f;
    private static final float LEFT_RADIUS = 25f;

    private static final float RIGHT_CX = 894f;
    private static final float RIGHT_CY = 337f;
    private static final float RIGHT_APERTURE_X = 55f;
    private static final float RIGHT_APERTURE_Y = 28f;
    private static final float RIGHT_RADIUS = 31f;

    /** Bounding box of the foreground hair strands overlapping the right Sharingan iris. */
    private static final int HAIR_X = 850;
    private static final int HAIR_Y = 285;
    private static final int HAIR_W = 100;
    private static final int HAIR_H = 90;

    private static final int[] IRIS_COLORS = {0xFFDF281C, 0xFFB9090A, 0xFF4F0208};
    private static final float[] IRIS_STOPS = {0f, 0.68f, 1f};
    // Precomputed trig for the 3 Sharingan tomoe at -90°, +30°, +150° (zero trig per frame).
    private static final float[] TOMOE_COS = {0f, 0.8660254f, -0.8660254f};
    private static final float[] TOMOE_SIN = {-1f, 0.5f, 0.5f};
    private static final float[] TOMOE_ROT_DEG = {0f, 120f, 240f};

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Pre-allocated paths & shaders so onDraw() performs zero heap allocations per frame.
    private final Path leftAperturePath = new Path();
    private final Path leftIrisPath = new Path();
    private final RadialGradient leftIrisGradient;
    private final Path rightAperturePath = new Path();
    private final Path rightIrisPath = new Path();
    private final RadialGradient rightIrisGradient;
    private final Path tailPath = new Path();

    private Bitmap wallpaper;
    private Bitmap rightHairPatch;
    private boolean assetsLoaded;
    private boolean assetsLoading;
    /** Out of memory while decoding: keep the dark background instead of retrying on every frame. */
    private boolean assetsFailed;
    /** Bumped by releaseAssets(): a decode started before that is stale and discarded on the UI thread. */
    private int loadGeneration;

    private float gazeX;
    private float gazeY = 0.35f;
    private ValueAnimator animator;

    public EyeTrackerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        leftAperturePath.addOval(LEFT_CX - LEFT_APERTURE_X, LEFT_CY - LEFT_APERTURE_Y,
                LEFT_CX + LEFT_APERTURE_X, LEFT_CY + LEFT_APERTURE_Y, Path.Direction.CW);
        leftIrisPath.addCircle(LEFT_CX, LEFT_CY, LEFT_RADIUS * 0.88f, Path.Direction.CW);
        leftIrisGradient = new RadialGradient(LEFT_CX, LEFT_CY, LEFT_RADIUS,
                IRIS_COLORS, IRIS_STOPS, Shader.TileMode.CLAMP);

        rightAperturePath.addOval(RIGHT_CX - RIGHT_APERTURE_X, RIGHT_CY - RIGHT_APERTURE_Y,
                RIGHT_CX + RIGHT_APERTURE_X, RIGHT_CY + RIGHT_APERTURE_Y, Path.Direction.CW);
        rightIrisPath.addCircle(RIGHT_CX, RIGHT_CY, RIGHT_RADIUS * 0.88f, Path.Direction.CW);
        rightIrisGradient = new RadialGradient(RIGHT_CX, RIGHT_CY, RIGHT_RADIUS,
                IRIS_COLORS, IRIS_STOPS, Shader.TileMode.CLAMP);
    }

    /** Starts one background decode of the full-quality ARGB_8888 wallpaper unless it is loaded or loading. */
    private void ensureWallpaperAsync() {
        if (assetsLoaded || assetsLoading || assetsFailed) return;
        assetsLoading = true;
        final int generation = loadGeneration;
        final Resources res = getResources();
        DesignDecodeExecutor.execute(() -> {
            Bitmap decoded = null;
            Bitmap hair = null;
            boolean failed = false;
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                decoded = BitmapFactory.decodeResource(res, R.drawable.ninja_wallpaper, opts);
                if (decoded != null) hair = extractRightHairPatch(decoded);
            } catch (OutOfMemoryError e) {
                decoded = null;   // never drawn yet, so dropping the references is enough (no recycle needed)
                hair = null;
                failed = true;
            }
            final Bitmap result = decoded;
            final Bitmap resultHair = hair;
            final boolean resultFailed = failed || decoded == null;
            post(() -> applyDecodedWallpaper(result, resultHair, resultFailed, generation));
        });
    }

    /** UI thread: takes the decoded wallpaper unless it was released meanwhile or the view is detached. */
    private void applyDecodedWallpaper(Bitmap decoded, Bitmap hair, boolean failed, int generation) {
        if (generation != loadGeneration) return;   // released meanwhile; releaseAssets() already reset loading
        assetsLoading = false;
        if (!isAttachedToWindow()) return;   // dropped; onAttachedToWindow() starts a new decode
        if (failed) {
            assetsFailed = true;
            return;
        }
        assetsLoaded = true;
        wallpaper = decoded;
        rightHairPatch = hair;
        invalidate();
    }

    /** Stops a running gaze animation (Home paused), keeping the current gaze and the wallpaper. */
    void pauseAnimation() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    /**
     * Frees wallpaper RAM when hidden (background switch, Home stopped or onTrimMemory); reloads lazily
     * when drawn again. The bitmaps are only dropped, never recycled: on API 26+ the HWUI RenderThread may
     * still hold the previous display list that draws them, and drawing a recycled bitmap crashes.
     */
    void releaseAssets() {
        pauseAnimation();
        loadGeneration++;
        assetsLoading = false;
        assetsFailed = false;
        rightHairPatch = null;
        wallpaper = null;
        assetsLoaded = false;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE && !assetsLoaded) invalidate();   // a decode dropped while detached
    }

    /**
     * Pre-extracts the original foreground hair strands over the right iris into a tiny 100x90 transparent bitmap,
     * eliminating a second full-wallpaper draw and clipPath on every frame.
     */
    private Bitmap extractRightHairPatch(Bitmap src) {
        if (src.getWidth() < HAIR_X + HAIR_W || src.getHeight() < HAIR_Y + HAIR_H) return null;
        Bitmap patch = Bitmap.createBitmap(HAIR_W, HAIR_H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(patch);
        c.translate(-HAIR_X, -HAIR_Y);
        Path hair = new Path();
        // Fringe over the upper edge of the eye.
        hair.moveTo(850f, 285f);
        hair.lineTo(950f, 285f);
        hair.lineTo(950f, 307f);
        hair.lineTo(927f, 309f);
        hair.lineTo(903f, 312f);
        hair.lineTo(881f, 319f);
        hair.lineTo(850f, 332f);
        hair.close();
        // Two narrow strands that cross the eye below the fringe.
        hair.moveTo(861f, 285f);
        hair.lineTo(874f, 285f);
        hair.lineTo(875f, 332f);
        hair.lineTo(882f, 375f);
        hair.lineTo(870f, 375f);
        hair.lineTo(866f, 335f);
        hair.close();
        hair.moveTo(925f, 285f);
        hair.lineTo(934f, 285f);
        hair.lineTo(936f, 348f);
        hair.lineTo(942f, 375f);
        hair.lineTo(931f, 375f);
        hair.lineTo(927f, 349f);
        hair.close();
        c.clipPath(hair);
        Rect srcRect = new Rect(HAIR_X, HAIR_Y, HAIR_X + HAIR_W, HAIR_Y + HAIR_H);
        c.drawBitmap(src, srcRect, srcRect, new Paint(Paint.FILTER_BITMAP_FLAG));
        return patch;
    }

    void trackDockPosition(int position, int columns) {
        if (position < 0 || position >= columns || columns < 2) return;
        track(position * 2f / (columns - 1f) - 1f, 0.35f);
    }

    void trackTopPosition(int position) {
        track(0.35f + Math.max(0, Math.min(3, position)) * 0.21f, -0.8f);
    }

    private void track(float x, float y) {
        float fromX = gazeX, fromY = gazeY;
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(260L);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            gazeX = fromX + (x - fromX) * t;
            gazeY = fromY + (y - fromY) * t;
            invalidate();
        });
        animator.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() == 0 || getHeight() == 0) return;
        ensureWallpaperAsync();
        if (wallpaper == null) {
            canvas.drawColor(0xFF101419);   // still decoding in the background (or out of memory)
            return;
        }
        float scale = Math.max(getWidth() / SOURCE_W, getHeight() / SOURCE_H);
        canvas.save();
        canvas.translate((getWidth() - SOURCE_W * scale) / 2f,
                (getHeight() - SOURCE_H * scale) / 2f);
        canvas.scale(scale, scale);
        canvas.drawBitmap(wallpaper, 0f, 0f, bitmapPaint);
        drawEye(canvas, LEFT_CX, LEFT_CY, LEFT_RADIUS, leftAperturePath, leftIrisPath, leftIrisGradient);
        drawEye(canvas, RIGHT_CX, RIGHT_CY, RIGHT_RADIUS, rightAperturePath, rightIrisPath, rightIrisGradient);
        if (rightHairPatch != null) {
            canvas.drawBitmap(rightHairPatch, HAIR_X, HAIR_Y, bitmapPaint);
        }
        canvas.restore();
    }

    private void drawEye(Canvas canvas, float cx, float cy, float radius,
                         Path aperturePath, Path irisPath, RadialGradient irisGradient) {
        canvas.save();
        canvas.clipPath(aperturePath);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(irisGradient);
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
        paint.setColor(0xFF250308);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        canvas.drawCircle(cx, cy, radius * 0.90f, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.clipPath(irisPath);
        float px = cx + gazeX * 5.5f;
        float py = cy + gazeY * 3.5f;
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawCircle(px, py, radius * 0.68f, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(px, py, radius * 0.20f, paint);
        for (int i = 0; i < 3; i++) {
            float tx = px + TOMOE_COS[i] * radius * 0.66f;
            float ty = py + TOMOE_SIN[i] * radius * 0.66f;
            canvas.drawCircle(tx, ty, radius * 0.15f, paint);
            tailPath.rewind();
            tailPath.moveTo(tx - radius * 0.13f, ty - radius * 0.04f);
            tailPath.quadTo(tx + radius * 0.10f, ty - radius * 0.23f,
                    tx + radius * 0.25f, ty - radius * 0.14f);
            tailPath.quadTo(tx + radius * 0.06f, ty + radius * 0.04f,
                    tx - radius * 0.13f, ty - radius * 0.04f);
            canvas.save();
            canvas.rotate(TOMOE_ROT_DEG[i], tx, ty);
            canvas.drawPath(tailPath, paint);
            canvas.restore();
        }
        canvas.restore();
    }

    @Override protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        super.onDetachedFromWindow();
    }
}
