package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * A translucent glass slab: soft sheen fill, bright top specular, crisp rim and a faint outer glow.
 * One instance floats over the grid and is moved with spring animations between tiles.
 * When animations are disabled, the milky veil (fill + specular + glow) is omitted so only the crisp
 * focus border is drawn around the tile in the user's chosen {@link FocusBorderColor}.
 */
public class GlassView extends View {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specular = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float density;
    private float radius;
    /** Glow colour as 0xRRGGBB: border colour normally, or a temporary accent (reorder / festive). */
    private int glowRgb = 0xFFFFFF;
    /** Glow strength: the white glow stays faint, a coloured one needs more alpha to read clearly. */
    private int glowAlpha = 0x30;
    private String glassStyle = Config.GLASS_DEFAULT;
    private boolean animationsEnabled = true;
    private FocusBorderColor borderColor = FocusBorderColor.WHITE;
    private int accentColor;
    private boolean drawVeil = true;
    private boolean drawGlow = true;
    private int shaderHeight;

    public GlassView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        radius = 20f * density;
        rim.setStyle(Paint.Style.STROKE);
        glow.setStyle(Paint.Style.STROKE);
        applyAppearance();
        // Cache the slab as a texture. The spring only changes translation, so the GPU can
        // move it without replaying clipPath and the glow on every frame. That path is
        // software-rendered on the MT5895 and is what makes the highlight crawl.
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    /** Configures glass style, veil toggle (animations on/off) and focus border colour in one pass. */
    void configure(String style, boolean animationsEnabled, FocusBorderColor borderColor) {
        String resolvedStyle = style != null ? style : Config.GLASS_DEFAULT;
        FocusBorderColor resolvedColor = borderColor != null ? borderColor : FocusBorderColor.WHITE;
        if (resolvedStyle.equals(glassStyle)
                && this.animationsEnabled == animationsEnabled
                && this.borderColor == resolvedColor) {
            return;
        }
        this.glassStyle = resolvedStyle;
        this.animationsEnabled = animationsEnabled;
        this.borderColor = resolvedColor;
        applyAppearance();
        invalidate();
    }

    /** Tints the rim and the outer glow; 0 restores the user's chosen focus border colour. */
    void setAccent(int argb) {
        if (accentColor == argb) return;
        accentColor = argb;
        applyAppearance();
        invalidate();
    }

    private void applyAppearance() {
        drawVeil = FocusBorderColor.shouldDrawVeil(glassStyle, animationsEnabled);
        drawGlow = FocusBorderColor.shouldDrawGlow(glassStyle, animationsEnabled);
        if (accentColor != 0) {
            glowRgb = accentColor & 0xFFFFFF;
            glowAlpha = 0x70;
            // The rim is the accent lifted towards white, so the edge still reads as glass, not paint.
            int r = (((glowRgb >> 16) & 0xFF) + 255 * 2) / 3;
            int g = (((glowRgb >> 8) & 0xFF) + 255 * 2) / 3;
            int b = ((glowRgb & 0xFF) + 255 * 2) / 3;
            rim.setColor(0xE6000000 | (r << 16) | (g << 8) | b);
            rim.setStrokeWidth((drawVeil ? 1.5f : 2.0f) * density);
        } else {
            rim.setColor(borderColor.effectiveRimColor(drawVeil));
            rim.setStrokeWidth(borderColor.effectiveRimStrokeDp(drawVeil) * density);
            glowRgb = borderColor.rgb();
            glowAlpha = borderColor.isDefaultWhite() ? 0x30 : 0x48;
        }
        updateVeilShaders(getHeight());
    }

    private void updateVeilShaders(int h) {
        if (!drawVeil || h <= 0) {
            if (shaderHeight != 0) {
                fill.setShader(null);
                specular.setShader(null);
                shaderHeight = 0;
            }
            return;
        }
        if (shaderHeight == h) return;
        fill.setShader(new LinearGradient(0, 0, 0, h, 0x3DFFFFFF, 0x12FFFFFF, Shader.TileMode.CLAMP));
        specular.setShader(new LinearGradient(0, 0, 0, h * 0.45f, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        shaderHeight = h;
    }

    void setRadius(float px) {
        radius = px;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateVeilShaders(h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float inset = 6f * density;   // room for the glow
        rect.set(inset, inset, getWidth() - inset, getHeight() - inset);

        // Outer glow: thin rings across the inset, each a little fainter, so it fades out smoothly. Three wide
        // strokes left visible bands once the glow took an app's colour at a stronger alpha. The hardware layer
        // caches the result, so the rings cost one draw, not one per frame of the spring.
        if (drawGlow) {
            int rings = 12;
            float step = inset / rings;
            int alpha = !drawVeil ? glowAlpha / 2 : glowAlpha;
            glow.setStrokeWidth(step + 0.5f);
            for (int i = 0; i < rings; i++) {
                float o = step * (i + 0.5f);
                float t = 1f - (float) i / rings;
                glow.setColor(Math.round(alpha * t) << 24 | glowRgb);
                canvas.drawRoundRect(rect.left - o, rect.top - o, rect.right + o, rect.bottom + o, radius + o, radius + o, glow);
            }
        }
        if (!drawVeil) {
            canvas.drawRoundRect(rect, radius, radius, rim);
            return;
        }

        canvas.drawRoundRect(rect, radius, radius, fill);

        // Sheen across the top 45%: clipRect stays on the GPU (clipPath did not on the MT5895) and
        // the round rect under it keeps the top corners rounded with a flat bottom edge.
        canvas.save();
        canvas.clipRect(rect.left, rect.top, rect.right, rect.top + rect.height() * 0.45f);
        canvas.drawRoundRect(rect, radius, radius, specular);
        canvas.restore();

        canvas.drawRoundRect(rect, radius, radius, rim);
    }
}
