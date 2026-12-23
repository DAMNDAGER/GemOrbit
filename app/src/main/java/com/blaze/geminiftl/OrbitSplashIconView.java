package com.blaze.geminiftl;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

/**
 * Hero app-icon view displayed above "GemOrbit" on the launch splash screen.
 * Supports smoothly fading in the circular switcher pill backdrop while shrinking and flying
 * to the docked edge position of OrbitSwitcherView.
 */
public class OrbitSplashIconView extends View {

    private final OrbitGlyphRenderer renderer = new OrbitGlyphRenderer();
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final RectF glyphRect = new RectF();

    private boolean darkTheme = false;
    private float pillBackdropProgress = 0f;
    private int glyphMode = OrbitGlyphRenderer.MODE_FULL_COLOR;

    public OrbitSplashIconView(Context context) {
        this(context, null);
    }

    public OrbitSplashIconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        bgPaint.setStyle(Paint.Style.FILL);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(1.8f));
        applyTheme(0xFFFAF9F9);
    }

    void applyTheme(int pageBgColor) {
        int r = Color.red(pageBgColor);
        int g = Color.green(pageBgColor);
        int b = Color.blue(pageBgColor);
        darkTheme = (r * 299 + g * 587 + b * 114) / 1000 <= 140;
        updateBackdropColors();
        invalidate();
    }

    void setPillBackdropProgress(float progress) {
        float clamped = Math.max(0f, Math.min(1f, progress));
        if (this.pillBackdropProgress != clamped) {
            this.pillBackdropProgress = clamped;
            updateBackdropColors();
            invalidate();
        }
    }

    void setGlyphMode(int mode) {
        if (this.glyphMode != mode) {
            this.glyphMode = mode;
            invalidate();
        }
    }

    void resetForSplash() {
        pillBackdropProgress = 0f;
        glyphMode = OrbitGlyphRenderer.MODE_FULL_COLOR;
        setTranslationX(0f);
        setTranslationY(0f);
        setScaleX(1f);
        setScaleY(1f);
        setAlpha(1f);
        updateBackdropColors();
        invalidate();
    }

    private void updateBackdropColors() {
        int baseBg = darkTheme ? 0xED282A2C : 0xF5FFFFFF;
        int baseBorder = darkTheme ? 0x4DFFFFFF : 0x330F172A;
        int bgAlpha = Math.round(Color.alpha(baseBg) * pillBackdropProgress);
        int borderAlpha = Math.round(Color.alpha(baseBorder) * pillBackdropProgress);
        bgPaint.setColor((bgAlpha << 24) | (baseBg & 0x00FFFFFF));
        borderPaint.setColor((borderAlpha << 24) | (baseBorder & 0x00FFFFFF));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float size = Math.min(w, h);
        float left = (w - size) * 0.5f;
        float top = (h - size) * 0.5f;
        float pillScaleRatio = size / Math.max(1f, dp(38f));

        if (pillBackdropProgress > 0.01f) {
            float pad = dp(1f) * pillScaleRatio;
            borderPaint.setStrokeWidth(dp(1f) * pillScaleRatio);
            pillRect.set(left + pad, top + pad, left + size - pad, top + size - pad);
            float radius = pillRect.height() * 0.5f;
            canvas.drawRoundRect(pillRect, radius, radius, bgPaint);
            canvas.drawRoundRect(pillRect, radius, radius, borderPaint);
        }

        // Smoothly tighten inset from 8% (full splash hero) to 18% (exact OrbitSwitcherView inner glyph bounds)
        float insetFrac = 0.08f + 0.10f * pillBackdropProgress;
        float inset = size * insetFrac;
        glyphRect.set(left + inset, top + inset, left + size - inset, top + size - inset);
        float strokePx = dp(1.35f) * pillScaleRatio;
        renderer.draw(canvas, glyphRect, glyphMode, darkTheme, strokePx);
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
