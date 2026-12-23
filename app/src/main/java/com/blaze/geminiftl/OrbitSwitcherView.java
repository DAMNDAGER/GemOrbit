package com.blaze.geminiftl;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.widget.FrameLayout;

import androidx.core.view.ViewCompat;

import java.util.Collections;

/**
 * Minimal edge-docked magnetic pill for 0ms Gemini <-> Antigravity switching.
 * - Occupies 0dp of vertical layout height and avoids top bar, bottom input, and back-gesture zones.
 * - Automatically updates ViewCompat.setSystemGestureExclusionRects() (API 29+) after layout and drag.
 * - Auto-tucks and dims after 2.5s of idle; adapts automatically to light/dark OLED pageColor.
 */
public class OrbitSwitcherView extends View {

    interface Listener {
        void onSwitchTab();
        void onLongPressSwitcher(View anchor);
    }

    static final int BADGE_NONE = 0;
    static final int BADGE_ACTIVE = 1;    // Running or Remote Control connected
    static final int BADGE_NEEDS_YOU = 2; // Needs user approval

    private static final String PREFS = "gemini_lite";
    private static final String KEY_DOCK_RIGHT = "orbit_dock_right";
    private static final String KEY_Y_FRAC = "orbit_y_frac";
    private static final long IDLE_TUCK_DELAY_MS = 2600L;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final Path glyphPath = new Path();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private Listener listener;
    private boolean antigravityActive = false;
    private int inactiveBadge = BADGE_NONE;
    private boolean darkTheme = false;
    private boolean dockRight = true;
    private float yFraction = 0.21f;
    private boolean tucked = false;
    private boolean tempHidden = false;
    private boolean positionedOnce = false;

    private final int pillSizePx;
    private final int touchSlop;
    private float downRawX, downRawY;
    private float startTransX, startTransY;
    private boolean dragging = false;
    private boolean longPressFired = false;

    private final Runnable longPressRunnable = () -> {
        if (!dragging) {
            longPressFired = true;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            if (listener != null) listener.onLongPressSwitcher(this);
        }
    };

    private final Runnable tuckRunnable = () -> setTucked(true, true);

    public OrbitSwitcherView(Context context) {
        this(context, null);
    }

    public OrbitSwitcherView(Context context, AttributeSet attrs) {
        super(context, attrs);
        pillSizePx = Math.round(dp(38));
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        SharedPreferences sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        dockRight = sp.getBoolean(KEY_DOCK_RIGHT, true);
        yFraction = sp.getFloat(KEY_Y_FRAC, 0.21f);

        bgPaint.setStyle(Paint.Style.FILL);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(1));
        glyphPaint.setStyle(Paint.Style.FILL);
        dotPaint.setStyle(Paint.Style.FILL);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            setElevation(dp(4));
        }
        setClickable(true);
        setFocusable(false);
        setContentDescription("Switch Gemini and Antigravity");
        applyTheme(0xFFFAF9F9);
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void setActiveTab(boolean isAntigravity) {
        if (this.antigravityActive != isAntigravity) {
            this.antigravityActive = isAntigravity;
            invalidate();
        }
        wakeUp();
    }

    void setInactiveBadge(int badge) {
        if (this.inactiveBadge != badge) {
            this.inactiveBadge = badge;
            if (badge == BADGE_NEEDS_YOU) wakeUp();
            invalidate();
        }
    }

    void applyTheme(int pageBgColor) {
        int r = android.graphics.Color.red(pageBgColor);
        int g = android.graphics.Color.green(pageBgColor);
        int b = android.graphics.Color.blue(pageBgColor);
        darkTheme = (r * 299 + g * 587 + b * 114) / 1000 <= 140;

        bgPaint.setColor(darkTheme ? 0xE6282A2C : 0xEBFFFFFF);
        borderPaint.setColor(darkTheme ? 0x33FFFFFF : 0x220F172A);
        glyphPaint.setColor(darkTheme ? 0xFFE8EAED : 0xFF1F1F1F);
        invalidate();
    }

    void setTemporarilyHidden(boolean hidden) {
        if (this.tempHidden == hidden) return;
        this.tempHidden = hidden;
        animate().cancel();
        if (hidden) {
            animate().alpha(0f).setDuration(140).withEndAction(() -> setVisibility(GONE)).start();
        } else {
            setVisibility(VISIBLE);
            animate().alpha(tucked ? 0.42f : 0.96f).setDuration(160).start();
        }
    }

    void wakeUp() {
        setTucked(false, true);
        scheduleTuck();
    }

    private void scheduleTuck() {
        handler.removeCallbacks(tuckRunnable);
        if (inactiveBadge != BADGE_NEEDS_YOU) {
            handler.postDelayed(tuckRunnable, IDLE_TUCK_DELAY_MS);
        }
    }

    private void setTucked(boolean shouldTuck, boolean animate) {
        this.tucked = shouldTuck;
        if (tempHidden || getWidth() == 0) return;
        float targetX = dockedTranslationX(shouldTuck);
        float targetAlpha = shouldTuck ? 0.42f : 0.96f;
        animate().cancel();
        if (animate) {
            animate()
                    .translationX(targetX)
                    .alpha(targetAlpha)
                    .setDuration(200)
                    .withEndAction(this::updateGestureExclusion)
                    .start();
        } else {
            setTranslationX(targetX);
            setAlpha(targetAlpha);
            updateGestureExclusion();
        }
    }

    private float dockedTranslationX(boolean isTucked) {
        View parent = getParentView();
        if (parent == null || parent.getWidth() == 0) return 0f;
        float pw = parent.getWidth();
        float margin = dp(6);
        float tuckOffset = isTucked ? dp(14) : 0f;
        // Layout gravity is top|end, so translationX=0 puts the view flush against right edge.
        if (dockRight) {
            return -margin + tuckOffset;
        } else {
            return -(pw - pillSizePx - margin) - tuckOffset;
        }
    }

    private float clampedY(float desiredY) {
        View parent = getParentView();
        if (parent == null || parent.getHeight() == 0) return dp(120);
        float ph = parent.getHeight();
        float minY = Math.max(dp(64), ph * 0.10f);
        float maxY = Math.max(minY, ph * 0.80f - pillSizePx);
        return Math.max(minY, Math.min(desiredY, maxY));
    }

    private View getParentView() {
        ViewParent vp = getParent();
        return vp instanceof View ? (View) vp : null;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(pillSizePx, pillSizePx);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        View parent = getParentView();
        if (parent != null && parent.getHeight() > 0 && (!positionedOnce || changed)) {
            positionedOnce = true;
            setTranslationY(clampedY(parent.getHeight() * yFraction));
            setTucked(tucked, false);
            scheduleTuck();
        }
        updateGestureExclusion();
    }

    /**
     * Dynamically excludes this pill's bounds from Android 10+ / HyperOS edge-swipe back gestures.
     */
    private void updateGestureExclusion() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        ViewCompat.setSystemGestureExclusionRects(this, Collections.singletonList(new Rect(0, 0, w, h)));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (tempHidden) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                handler.removeCallbacks(tuckRunnable);
                handler.removeCallbacks(longPressRunnable);
                animate().cancel();
                setAlpha(0.98f);
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                startTransX = getTranslationX();
                startTransY = getTranslationY();
                dragging = false;
                longPressFired = false;
                handler.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
                return true;

            case MotionEvent.ACTION_MOVE:
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                if (!dragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                    dragging = true;
                    handler.removeCallbacks(longPressRunnable);
                }
                if (dragging) {
                    setTranslationX(startTransX + dx);
                    setTranslationY(clampedY(startTransY + dy));
                }
                return true;

            case MotionEvent.ACTION_UP:
                handler.removeCallbacks(longPressRunnable);
                if (dragging) {
                    snapToNearestEdge();
                } else if (!longPressFired) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (listener != null) listener.onSwitchTab();
                    wakeUp();
                } else {
                    scheduleTuck();
                }
                return true;

            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressRunnable);
                snapToNearestEdge();
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void snapToNearestEdge() {
        View parent = getParentView();
        if (parent != null && parent.getWidth() > 0 && parent.getHeight() > 0) {
            float centerX = getX() + pillSizePx * 0.5f;
            dockRight = centerX >= parent.getWidth() * 0.5f;
            yFraction = Math.max(0.10f, Math.min(0.80f, getTranslationY() / parent.getHeight()));
            getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_DOCK_RIGHT, dockRight)
                    .putFloat(KEY_Y_FRAC, yFraction)
                    .apply();
        }
        tucked = false;
        animate()
                .translationX(dockedTranslationX(false))
                .alpha(0.96f)
                .setDuration(180)
                .withEndAction(() -> {
                    updateGestureExclusion();
                    scheduleTuck();
                })
                .start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float pad = dp(1);
        pillRect.set(pad, pad, getWidth() - pad, getHeight() - pad);
        float radius = pillRect.height() * 0.5f;
        canvas.drawRoundRect(pillRect, radius, radius, bgPaint);
        canvas.drawRoundRect(pillRect, radius, radius, borderPaint);

        float cx = getWidth() * 0.5f;
        float cy = getHeight() * 0.5f;
        glyphPath.reset();
        if (antigravityActive) {
            // Draw minimal Gemini 4-point sparkle (indicates tapping switches back to Gemini)
            float r = dp(8.5f);
            glyphPath.moveTo(cx, cy - r);
            glyphPath.quadTo(cx, cy, cx + r, cy);
            glyphPath.quadTo(cx, cy, cx, cy + r);
            glyphPath.quadTo(cx, cy, cx - r, cy);
            glyphPath.quadTo(cx, cy, cx, cy - r);
            glyphPath.close();
            glyphPaint.setColor(darkTheme ? 0xFFA8C7FA : 0xFF1A73E8);
            canvas.drawPath(glyphPath, glyphPaint);
        } else {
            // Draw minimal Antigravity arch (indicates tapping switches to Antigravity)
            float w = dp(8.2f);
            float h = dp(8.5f);
            glyphPath.moveTo(cx - w, cy + h * 0.85f);
            glyphPath.cubicTo(cx - w * 0.55f, cy - h * 1.05f, cx + w * 0.55f, cy - h * 1.05f, cx + w, cy + h * 0.85f);
            glyphPath.cubicTo(cx + w * 0.45f, cy + h * 0.15f, cx - w * 0.45f, cy + h * 0.15f, cx - w, cy + h * 0.85f);
            glyphPath.close();
            glyphPaint.setColor(darkTheme ? 0xFFE8EAED : 0xFF202124);
            canvas.drawPath(glyphPath, glyphPaint);
        }

        // Draw subtle status dot if the inactive background tab is running or waiting for approval
        if (inactiveBadge != BADGE_NONE) {
            dotPaint.setColor(inactiveBadge == BADGE_NEEDS_YOU ? 0xFFF59E0B : 0xFF4285F4);
            float dotR = dp(3.6f);
            float dotX = dockRight ? dp(7.5f) : (getWidth() - dp(7.5f));
            float dotY = dp(7.5f);
            canvas.drawCircle(dotX, dotY, dotR, dotPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(tuckRunnable);
        handler.removeCallbacks(longPressRunnable);
        super.onDetachedFromWindow();
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
