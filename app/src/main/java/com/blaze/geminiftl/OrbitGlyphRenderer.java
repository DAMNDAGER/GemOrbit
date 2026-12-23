package com.blaze.geminiftl;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.SweepGradient;

/**
 * Shared vector renderer for the GemOrbit dual-core emblem (outer Antigravity arch + nested Gemini 4-point sparkle),
 * matching the proportions and Google 4-color gradient of ic_launcher_foreground.png.
 * Used identically by both the launch splash hero icon and OrbitSwitcherView for seamless morphing.
 */
final class OrbitGlyphRenderer {

    static final int MODE_FULL_COLOR = 0;
    static final int MODE_GEMINI_ACTIVE = 1;
    static final int MODE_ANTIGRAVITY_ACTIVE = 2;

    // Antigravity arch 4-color sweep (0°=right Blue, 90°=bottom Blue, 175°=mid-left Green, 225°=top-left Yellow, 310°=top-right Red)
    private static final int[] ARCH_COLORS = new int[]{
            0xFF4285F4, // 0.00 right (Blue)
            0xFF4285F4, // 0.34 bottom-left leg (Blue)
            0xFF34A853, // 0.49 mid-left (Green)
            0xFFFBBC05, // 0.64 top-left (Yellow)
            0xFFEA4335, // 0.85 top-right (Red)
            0xFF4285F4  // 1.00 right (Blue)
    };
    private static final float[] ARCH_POSITIONS = new float[]{
            0.00f, 0.34f, 0.49f, 0.64f, 0.85f, 1.00f
    };

    // Gemini 4-point sparkle 4-color sweep (0°=right Blue, 90°=bottom Green, 180°=left Yellow, 270°=top Red)
    private static final int[] STAR_COLORS = new int[]{
            0xFF4285F4, // right (Blue)
            0xFF34A853, // bottom (Green)
            0xFFFBBC05, // left (Yellow)
            0xFFEA4335, // top (Red)
            0xFF4285F4  // right (Blue)
    };
    private static final float[] STAR_POSITIONS = new float[]{
            0.00f, 0.25f, 0.50f, 0.75f, 1.00f
    };

    private final Path unitArchPath = new Path();
    private final Path unitStarPath = new Path();
    private final Path drawArchPath = new Path();
    private final Path drawStarPath = new Path();
    private final Matrix transformMatrix = new Matrix();

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float cachedLeft = Float.NaN;
    private float cachedTop = Float.NaN;
    private float cachedWidth = Float.NaN;
    private float cachedHeight = Float.NaN;
    private final SweepGradient archShader;
    private final SweepGradient starShader;

    OrbitGlyphRenderer() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        archShader = new SweepGradient(0.50f, 0.40f, ARCH_COLORS, ARCH_POSITIONS);
        starShader = new SweepGradient(0.50f, 0.745f, STAR_COLORS, STAR_POSITIONS);
        buildUnitPaths();
    }

    /**
     * Builds normalized [0..1] x [0..1] vector paths matching ic_launcher_foreground.png:
     * - Outer Antigravity rounded A-arch spanning x=[0.04..0.96], y=[0.04..0.79]
     * - Inner nested Gemini 4-point sparkle centered at (0.50, 0.75), spanning y=[0.52..0.97], x=[0.25..0.75]
     */
    private void buildUnitPaths() {
        unitArchPath.reset();
        // Start at top peak of the Antigravity arch
        unitArchPath.moveTo(0.50f, 0.04f);
        // Right outer curve down to bottom-right foot
        unitArchPath.cubicTo(0.68f, 0.04f, 0.80f, 0.28f, 0.95f, 0.72f);
        // Rounded bottom-right tip
        unitArchPath.cubicTo(0.97f, 0.77f, 0.93f, 0.81f, 0.87f, 0.79f);
        // Inner right leg climbing up to the arch ceiling
        unitArchPath.cubicTo(0.79f, 0.76f, 0.72f, 0.44f, 0.50f, 0.44f);
        // Inner left leg descending to bottom-left foot
        unitArchPath.cubicTo(0.28f, 0.44f, 0.21f, 0.76f, 0.13f, 0.79f);
        // Rounded bottom-left tip
        unitArchPath.cubicTo(0.07f, 0.81f, 0.03f, 0.77f, 0.05f, 0.72f);
        // Left outer curve back up to top peak
        unitArchPath.cubicTo(0.20f, 0.28f, 0.32f, 0.04f, 0.50f, 0.04f);
        unitArchPath.close();

        // Nested Gemini 4-point sparkle centered at (0.50, 0.745)
        float sx = 0.50f;
        float sy = 0.745f;
        float rx = 0.255f;
        float ry = 0.230f;
        unitStarPath.reset();
        unitStarPath.moveTo(sx, sy - ry);
        unitStarPath.quadTo(sx, sy, sx + rx, sy);
        unitStarPath.quadTo(sx, sy, sx, sy + ry);
        unitStarPath.quadTo(sx, sy, sx - rx, sy);
        unitStarPath.quadTo(sx, sy, sx, sy - ry);
        unitStarPath.close();
    }

    private void ensureGeometry(RectF bounds) {
        float w = bounds.width();
        float h = bounds.height();
        if (bounds.left == cachedLeft && bounds.top == cachedTop
                && w == cachedWidth && h == cachedHeight) {
            return;
        }
        cachedLeft = bounds.left;
        cachedTop = bounds.top;
        cachedWidth = w;
        cachedHeight = h;

        transformMatrix.reset();
        transformMatrix.setScale(w, h);
        transformMatrix.postTranslate(bounds.left, bounds.top);

        unitArchPath.transform(transformMatrix, drawArchPath);
        unitStarPath.transform(transformMatrix, drawStarPath);
        archShader.setLocalMatrix(transformMatrix);
        starShader.setLocalMatrix(transformMatrix);
    }

    /**
     * Draws the emblem inside {@code bounds}.
     *
     * @param canvas    Target canvas.
     * @param bounds    Square bounding rect for the emblem.
     * @param mode      MODE_FULL_COLOR, MODE_GEMINI_ACTIVE, or MODE_ANTIGRAVITY_ACTIVE.
     * @param darkTheme Whether the surrounding surface is dark (controls outline stroke contrast).
     * @param strokePx  Outline stroke width in pixels for the hollow inactive part.
     */
    void draw(Canvas canvas, RectF bounds, int mode, boolean darkTheme, float strokePx) {
        if (bounds == null || bounds.width() <= 0f || bounds.height() <= 0f) return;
        ensureGeometry(bounds);

        int outlineColor = darkTheme ? 0xD9E8EAED : 0xCC3C4043;
        strokePaint.setColor(outlineColor);
        strokePaint.setStrokeWidth(Math.max(1f, strokePx));

        if (mode == MODE_FULL_COLOR) {
            fillPaint.setShader(archShader);
            canvas.drawPath(drawArchPath, fillPaint);
            fillPaint.setShader(starShader);
            canvas.drawPath(drawStarPath, fillPaint);
        } else if (mode == MODE_GEMINI_ACTIVE) {
            // Gemini active: Antigravity arch is hollow outline only, Gemini sparkle is full color
            canvas.drawPath(drawArchPath, strokePaint);
            fillPaint.setShader(starShader);
            canvas.drawPath(drawStarPath, fillPaint);
        } else {
            // Antigravity active: Antigravity arch is full color, Gemini sparkle is hollow outline only
            fillPaint.setShader(archShader);
            canvas.drawPath(drawArchPath, fillPaint);
            canvas.drawPath(drawStarPath, strokePaint);
        }
    }
}
