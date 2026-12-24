package com.blaze.geminiftl;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.SweepGradient;

/**
 * Shared vector renderer for the GemOrbit dual-core emblem (top Antigravity arch + bottom Gemini 4-point sparkle),
 * faithfully matching the standard GemOrbit icon proportions and Google multi-color gradients.
 * Supports smooth continuous interpolation between:
 * - Full-color standard hero emblem (emphasis = 0f, used on launch splash)
 * - Gemini-centered visual focus (focusProgress = 0f, emphasis = 1f: Gemini enlarged & centered in color; Arch recessed above)
 * - Antigravity-centered visual focus (focusProgress = 1f, emphasis = 1f: Arch enlarged & centered in color; Gemini recessed below)
 * Zero per-frame object allocations in draw().
 */
final class OrbitGlyphRenderer {

    static final int MODE_FULL_COLOR = 0;
    static final int MODE_GEMINI_ACTIVE = 1;
    static final int MODE_ANTIGRAVITY_ACTIVE = 2;

    // Antigravity arch multi-color sweep matching the standard icon:
    // 0°=right Blue, 90°=bottom Blue, 165°=lower-left Blue, 198°=mid-left Green,
    // 235°=top-left Yellow-Orange, 290°=top-right Red-Orange, 330°=mid-right Purple-Pink
    private static final int[] ARCH_COLORS = new int[]{
            0xFF3B82F6, // 0.00 right (Blue)
            0xFF2B7BF4, // 0.36 bottom-left tip (Blue)
            0xFF34A853, // 0.54 mid-left slope (Green)
            0xFFFBBC05, // 0.66 upper-left dome (Yellow-Orange)
            0xFFEA4335, // 0.80 upper-right dome (Red-Orange)
            0xFFA142F4, // 0.91 mid-right slope (Violet-Pink)
            0xFF3B82F6  // 1.00 right (Blue)
    };
    private static final float[] ARCH_POSITIONS = new float[]{
            0.00f, 0.36f, 0.54f, 0.66f, 0.80f, 0.91f, 1.00f
    };

    // Gemini 4-point sparkle gradient: 0°=right Blue, 90°=bottom Green, 180°=left Yellow, 270°=top Red
    private static final int[] STAR_COLORS = new int[]{
            0xFF2B7BF4, // right (Blue)
            0xFF1EB955, // bottom (Green)
            0xFFFBBC05, // left (Yellow)
            0xFFEA4335, // top (Red)
            0xFF2B7BF4  // right (Blue)
    };
    private static final float[] STAR_POSITIONS = new float[]{
            0.00f, 0.25f, 0.50f, 0.75f, 1.00f
    };

    private static final float ARCH_PIVOT_X = 0.50f;
    private static final float ARCH_PIVOT_Y = 0.42f;
    private static final float STAR_PIVOT_X = 0.50f;
    private static final float STAR_PIVOT_Y = 0.715f;

    private final Path unitArchPath = new Path();
    private final Path unitStarPath = new Path();
    private final Path drawArchPath = new Path();
    private final Path drawStarPath = new Path();
    private final Matrix archMatrix = new Matrix();
    private final Matrix starMatrix = new Matrix();

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final SweepGradient archShader;
    private final SweepGradient starShader;

    OrbitGlyphRenderer() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        archShader = new SweepGradient(ARCH_PIVOT_X, ARCH_PIVOT_Y, ARCH_COLORS, ARCH_POSITIONS);
        starShader = new SweepGradient(STAR_PIVOT_X, STAR_PIVOT_Y, STAR_COLORS, STAR_POSITIONS);
        buildUnitPaths();
    }

    /**
     * Builds normalized [0..1] x [0..1] vector paths matching the standard GemOrbit icon:
     * - Top Antigravity rounded parabolic arch with flared legs: x=[0.115..0.885], y=[0.068..0.755]
     * - Bottom Gemini 4-point rounded-tip sparkle nested cleanly in the cavity: x=[0.305..0.695], y=[0.520..0.910]
     */
    private void buildUnitPaths() {
        unitArchPath.reset();
        // Top rounded apex of the Antigravity arch
        unitArchPath.moveTo(0.50f, 0.068f);
        // Right outer slope descending smoothly and flaring outward to bottom-right foot
        unitArchPath.cubicTo(0.635f, 0.068f, 0.685f, 0.275f, 0.750f, 0.485f);
        unitArchPath.cubicTo(0.790f, 0.610f, 0.838f, 0.682f, 0.878f, 0.720f);
        // Smooth rounded bottom-right tip
        unitArchPath.cubicTo(0.896f, 0.737f, 0.880f, 0.766f, 0.848f, 0.755f);
        // Inner right curve climbing smoothly up to the inner arch ceiling
        unitArchPath.cubicTo(0.758f, 0.725f, 0.692f, 0.590f, 0.638f, 0.505f);
        unitArchPath.cubicTo(0.595f, 0.442f, 0.552f, 0.432f, 0.50f, 0.432f);
        // Inner left curve descending to bottom-left foot
        unitArchPath.cubicTo(0.448f, 0.432f, 0.405f, 0.442f, 0.362f, 0.505f);
        unitArchPath.cubicTo(0.308f, 0.590f, 0.242f, 0.725f, 0.152f, 0.755f);
        // Smooth rounded bottom-left tip
        unitArchPath.cubicTo(0.120f, 0.766f, 0.104f, 0.737f, 0.122f, 0.720f);
        // Left outer slope rising smoothly back to top apex
        unitArchPath.cubicTo(0.162f, 0.682f, 0.210f, 0.610f, 0.250f, 0.485f);
        unitArchPath.cubicTo(0.315f, 0.275f, 0.365f, 0.068f, 0.50f, 0.068f);
        unitArchPath.close();

        // Bottom Gemini 4-point concave sparkle with softly rounded tips, centered at (0.50, 0.715)
        float sx = STAR_PIVOT_X;
        float sy = STAR_PIVOT_Y;
        float rx = 0.198f;
        float ry = 0.198f;
        float tip = 0.014f;
        float waist = 0.036f;

        unitStarPath.reset();
        // Top rounded tip
        unitStarPath.moveTo(sx - tip, sy - ry + tip);
        unitStarPath.quadTo(sx, sy - ry - tip * 0.4f, sx + tip, sy - ry + tip);
        // Top-right concave curve to right tip
        unitStarPath.cubicTo(sx + waist, sy - waist * 1.45f, sx + waist * 1.45f, sy - waist, sx + rx - tip, sy - tip);
        // Right rounded tip
        unitStarPath.quadTo(sx + rx + tip * 0.4f, sy, sx + rx - tip, sy + tip);
        // Bottom-right concave curve to bottom tip
        unitStarPath.cubicTo(sx + waist * 1.45f, sy + waist, sx + waist, sy + waist * 1.45f, sx + tip, sy + ry - tip);
        // Bottom rounded tip
        unitStarPath.quadTo(sx, sy + ry + tip * 0.4f, sx - tip, sy + ry - tip);
        // Bottom-left concave curve to left tip
        unitStarPath.cubicTo(sx - waist, sy + waist * 1.45f, sx - waist * 1.45f, sy + waist, sx - rx + tip, sy + tip);
        // Left rounded tip
        unitStarPath.quadTo(sx - rx - tip * 0.4f, sy, sx - rx + tip, sy - tip);
        // Top-left concave curve back to top tip
        unitStarPath.cubicTo(sx - waist * 1.45f, sy - waist, sx - waist, sy - waist * 1.45f, sx - tip, sy - ry + tip);
        unitStarPath.close();
    }

    /**
     * Convenience discrete-mode draw (delegates to continuous renderer).
     */
    void draw(Canvas canvas, RectF bounds, int mode, boolean darkTheme, float strokePx) {
        if (mode == MODE_FULL_COLOR) {
            draw(canvas, bounds, 0.5f, 0f, darkTheme, strokePx);
        } else if (mode == MODE_GEMINI_ACTIVE) {
            draw(canvas, bounds, 0f, 1f, darkTheme, strokePx);
        } else {
            draw(canvas, bounds, 1f, 1f, darkTheme, strokePx);
        }
    }

    /**
     * Continuous visual-focus renderer:
     *
     * @param focusProgress 0f = Gemini active (star enlarged & centered), 1f = Antigravity active (arch enlarged & centered).
     * @param emphasis      0f = Full-color standard hero layout (splash), 1f = Active-tab visual center-of-gravity layout.
     */
    void draw(Canvas canvas, RectF bounds, float focusProgress, float emphasis, boolean darkTheme, float strokePx) {
        if (bounds == null || bounds.width() <= 0f || bounds.height() <= 0f) return;

        float fp = clamp01(focusProgress);
        float em = clamp01(emphasis);
        float w = bounds.width();
        float h = bounds.height();

        // Target visual-focus transforms when emphasis = 1:
        // Gemini active (fp=0): Star scales up to 1.38x and rises into pill center (-0.165h); Arch shrinks to 0.72x and tucks slightly up (-0.095h)
        // AGY active    (fp=1): Arch scales up to 1.14x and settles into pill center (+0.075h); Star shrinks to 0.72x and tucks slightly down (+0.080h)
        float targetArchScale = lerp(0.72f, 1.14f, fp);
        float targetArchDy = lerp(-0.095f, 0.075f, fp);
        float targetStarScale = lerp(1.38f, 0.72f, fp);
        float targetStarDy = lerp(-0.165f, 0.080f, fp);

        float archScale = lerp(1f, targetArchScale, em);
        float archDy = lerp(0f, targetArchDy, em);
        float starScale = lerp(1f, targetStarScale, em);
        float starDy = lerp(0f, targetStarDy, em);

        // Color & recessed-outline alpha interpolation
        // At emphasis=0 (splash), both parts are 100% color with 0 outline.
        // At emphasis=1: active part is 100% color; inactive part is softly dimmed translucent outline.
        float archColorFrac = lerp(1f, fp, em);
        float starColorFrac = lerp(1f, 1f - fp, em);
        float archOutlineFrac = em * (1f - fp);
        float starOutlineFrac = em * fp;

        buildPartTransform(archMatrix, bounds.left, bounds.top, w, h, ARCH_PIVOT_X, ARCH_PIVOT_Y, archScale, archDy);
        buildPartTransform(starMatrix, bounds.left, bounds.top, w, h, STAR_PIVOT_X, STAR_PIVOT_Y, starScale, starDy);

        unitArchPath.transform(archMatrix, drawArchPath);
        unitStarPath.transform(starMatrix, drawStarPath);
        archShader.setLocalMatrix(archMatrix);
        starShader.setLocalMatrix(starMatrix);

        int baseOutlineRgb = darkTheme ? 0x00E8EAED : 0x00475569;
        int maxOutlineAlpha = darkTheme ? 132 : 118;
        strokePaint.setStrokeWidth(Math.max(1f, strokePx));

        // Always draw the receding part first and the protagonist on top
        if (fp < 0.5f) {
            drawPart(canvas, drawArchPath, archShader, archColorFrac, archOutlineFrac, baseOutlineRgb, maxOutlineAlpha);
            drawPart(canvas, drawStarPath, starShader, starColorFrac, starOutlineFrac, baseOutlineRgb, maxOutlineAlpha);
        } else {
            drawPart(canvas, drawStarPath, starShader, starColorFrac, starOutlineFrac, baseOutlineRgb, maxOutlineAlpha);
            drawPart(canvas, drawArchPath, archShader, archColorFrac, archOutlineFrac, baseOutlineRgb, maxOutlineAlpha);
        }
    }

    private void buildPartTransform(
            Matrix out,
            float left,
            float top,
            float w,
            float h,
            float pivotX,
            float pivotY,
            float scale,
            float dyFrac
    ) {
        out.reset();
        // Scale around part's own pivot in normalized [0..1] space, then map into bounds + vertical shift
        out.postTranslate(-pivotX, -pivotY);
        out.postScale(scale, scale);
        out.postTranslate(pivotX, pivotY + dyFrac);
        out.postScale(w, h);
        out.postTranslate(left, top);
    }

    private void drawPart(
            Canvas canvas,
            Path path,
            SweepGradient shader,
            float colorFrac,
            float outlineFrac,
            int outlineRgb,
            int maxOutlineAlpha
    ) {
        int outlineAlpha = Math.round(maxOutlineAlpha * clamp01(outlineFrac));
        if (outlineAlpha > 4) {
            strokePaint.setColor((outlineAlpha << 24) | outlineRgb);
            canvas.drawPath(path, strokePaint);
        }
        int colorAlpha = Math.round(255f * clamp01(colorFrac));
        if (colorAlpha > 4) {
            fillPaint.setShader(shader);
            fillPaint.setAlpha(colorAlpha);
            canvas.drawPath(path, fillPaint);
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
