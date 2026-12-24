package com.blaze.geminiftl;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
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
import android.view.animation.OvershootInterpolator;

import androidx.core.view.ViewCompat;

import java.util.Collections;

/**
 * Minimal edge-docked magnetic pill for 0ms Gemini <-> Antigravity switching.
 * - Renders the exact GemOrbit dual-core emblem (Antigravity arch + nested Gemini sparkle):
 *   when on Gemini, Gemini is full-color and Antigravity is hollow stroke outline;
 *   when on Antigravity, Antigravity is full-color and Gemini is hollow stroke outline.
 * - Occupies 0dp of vertical layout height and avoids top bar, bottom input, and back-gesture zones.
 * - Automatically updates ViewCompat.setSystemGestureExclusionRects() (API 29+) after layout and drag.
 * - Auto-tucks and dims after 2.6s of idle; adapts automatically to light/dark OLED pageColor.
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

    private final OrbitGlyphRenderer glyphRenderer = new OrbitGlyphRenderer();
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final RectF glyphRect = new RectF();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private Listener listener;
    private boolean antigravityActive = false;
    private int inactiveBadge = BADGE_NONE;
    private boolean darkTheme = false;
    private boolean dockRight = true;
    private float yFraction = 0.21f;
    private boolean tucked = false;
    private boolean tempHidden = false;
    private boolean splashControlled = false;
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

    int getPillSizePx() {
        return pillSizePx;
    }

    /**
     * Computes the exact untucked docked center coordinates in window space
     * so the splash hero icon can glide seamlessly into this view's exact position.
     * Requires both this view and its parent to be laid out to prevent flying toward (0, 0).
     */
    boolean getDockedCenterInWindow(float[] outWindowXY) {
        View parent = getParentView();
        if (parent == null || getWidth() <= 0 || getHeight() <= 0
                || parent.getWidth() <= 0 || parent.getHeight() <= 0
                || outWindowXY == null || outWindowXY.length < 2) {
            return false;
        }
        int[] parentLoc = new int[2];
        parent.getLocationInWindow(parentLoc);
        float targetTransX = dockedTranslationX(false);
        float targetTransY = clampedY(parentContentHeight(parent) * yFraction);
        outWindowXY[0] = parentLoc[0] + getLeft() + targetTransX + pillSizePx * 0.5f;
        outWindowXY[1] = parentLoc[1] + getTop() + targetTransY + pillSizePx * 0.5f;
        return true;
    }

    /**
     * Keeps the pill hidden while the launch splash overlay is visible so it never peeks
     * or auto-tucks before the splash hero icon docks into place.
     */
    void setSplashControlled(boolean controlled) {
        this.splashControlled = controlled;
        handler.removeCallbacks(tuckRunnable);
        animate().cancel();
        if (controlled) {
            tucked = false;
            setAlpha(0f);
            setVisibility(INVISIBLE);
        } else if (!tempHidden) {
            setVisibility(VISIBLE);
            setAlpha(tucked ? 0.42f : 0.96f);
            updateGestureExclusion();
            scheduleTuck();
        }
    }

    /**
     * Seamless handoff immediately after the splash hero icon finishes flying to the docked position.
     */
    void revealFromSplash() {
        splashControlled = false;
        tucked = false;
        handler.removeCallbacks(tuckRunnable);
        animate().cancel();
        View parent = getParentView();
        if (parent != null && parent.getHeight() > 0) {
            setTranslationY(clampedY(parentContentHeight(parent) * yFraction));
            setTranslationX(dockedTranslationX(false));
        }
        if (tempHidden) {
            setVisibility(INVISIBLE);
            setAlpha(0f);
            return;
        }
        setScaleX(1f);
        setScaleY(1f);
        setAlpha(0.96f);
        setVisibility(VISIBLE);
        updateGestureExclusion();
        scheduleTuck();
    }

    void setActiveTab(boolean isAntigravity) {
        boolean changed = (this.antigravityActive != isAntigravity);
        if (changed) {
            this.antigravityActive = isAntigravity;
            invalidate();
            if (!splashControlled && !tempHidden && getVisibility() == VISIBLE) {
                animate().cancel();
                setScaleX(0.88f);
                setScaleY(0.88f);
                animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(190)
                        .setInterpolator(new OvershootInterpolator(1.6f))
                        .start();
            }
        }
        if (!splashControlled) {
            wakeUp();
        }
    }

    void setInactiveBadge(int badge) {
        if (this.inactiveBadge != badge) {
            this.inactiveBadge = badge;
            if (badge == BADGE_NEEDS_YOU && !splashControlled) wakeUp();
            invalidate();
        }
    }

    void applyTheme(int pageBgColor) {
        int r = android.graphics.Color.red(pageBgColor);
        int g = android.graphics.Color.green(pageBgColor);
        int b = android.graphics.Color.blue(pageBgColor);
        darkTheme = (r * 299 + g * 587 + b * 114) / 1000 <= 140;

        bgPaint.setColor(darkTheme ? 0xED282A2C : 0xF5FFFFFF);
        borderPaint.setColor(darkTheme ? 0x4DFFFFFF : 0x330F172A);
        invalidate();
    }

    void setTemporarilyHidden(boolean hidden) {
        if (this.tempHidden == hidden) return;
        this.tempHidden = hidden;
        if (splashControlled) return;
        animate().cancel();
        if (hidden) {
            // Use INVISIBLE instead of GONE so keyboard show/hide never triggers a parent layout pass
            setAlpha(0f);
            setVisibility(INVISIBLE);
        } else {
            setVisibility(VISIBLE);
            animate().alpha(tucked ? 0.42f : 0.96f).setDuration(140).start();
        }
    }

    void wakeUp() {
        if (splashControlled) return;
        setTucked(false, true);
        scheduleTuck();
    }

    private void scheduleTuck() {
        handler.removeCallbacks(tuckRunnable);
        if (!splashControlled && inactiveBadge != BADGE_NEEDS_YOU) {
            handler.postDelayed(tuckRunnable, IDLE_TUCK_DELAY_MS);
        }
    }

    private void setTucked(boolean shouldTuck, boolean animate) {
        this.tucked = shouldTuck;
        if (tempHidden || splashControlled || getWidth() == 0) return;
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

    private float parentContentWidth(View parent) {
        return Math.max(pillSizePx, parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight());
    }

    private float parentContentHeight(View parent) {
        return Math.max(pillSizePx, parent.getHeight() - parent.getPaddingTop() - parent.getPaddingBottom());
    }

    private float dockedTranslationX(boolean isTucked) {
        View parent = getParentView();
        if (parent == null || parent.getWidth() == 0) return 0f;
        float cw = parentContentWidth(parent);
        float margin = dp(6);
        float tuckOffset = isTucked ? dp(14) : 0f;
        // Layout gravity is top|end, so translationX=0 puts the view flush against right content edge.
        if (dockRight) {
            return -margin + tuckOffset;
        } else {
            return -(cw - pillSizePx - margin) - tuckOffset;
        }
    }

    private float clampedY(float desiredY) {
        View parent = getParentView();
        if (parent == null || parent.getHeight() == 0) return dp(120);
        float ch = parentContentHeight(parent);
        float minY = Math.max(dp(64), ch * 0.10f);
        float maxY = Math.max(minY, ch * 0.80f - pillSizePx);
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
            setTranslationY(clampedY(parentContentHeight(parent) * yFraction));
            if (splashControlled) {
                setTranslationX(dockedTranslationX(false));
            } else {
                setTucked(tucked, false);
                scheduleTuck();
            }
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
        if (tempHidden || splashControlled) return false;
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
            float contentMidX = parent.getPaddingLeft() + parentContentWidth(parent) * 0.5f;
            dockRight = centerX >= contentMidX;
            yFraction = Math.max(0.10f, Math.min(0.80f, getTranslationY() / parentContentHeight(parent)));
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

        // Draw the dual-core emblem matching ic_launcher_foreground.png:
        // Active tab part = full 4-color gradient; inactive tab part = hollow crisp outline stroke.
        float inset = getWidth() * 0.18f;
        glyphRect.set(inset, inset, getWidth() - inset, getHeight() - inset);
        int mode = antigravityActive
                ? OrbitGlyphRenderer.MODE_ANTIGRAVITY_ACTIVE
                : OrbitGlyphRenderer.MODE_GEMINI_ACTIVE;
        glyphRenderer.draw(canvas, glyphRect, mode, darkTheme, dp(1.35f));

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
