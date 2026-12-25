package com.blaze.geminiftl;

import android.animation.ValueAnimator;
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
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.animation.PathInterpolator;

import androidx.core.view.ViewCompat;

import java.util.Collections;

/**
 * Minimal edge-docked magnetic pill for Gemini <-> Antigravity switching.
 * - Renders the standard GemOrbit dual-core emblem with dynamic visual center-of-gravity:
 *   when on Gemini, Gemini sparkle enlarges and centers in vivid color while Antigravity arch recedes softly above;
 *   when on Antigravity, Antigravity arch enlarges and centers in vivid color while Gemini sparkle recedes softly below.
 * - Smooth 420ms continuous morph animation between states.
 * - Can be completely hidden when the user disables the floating switcher (entry moves into native web Settings).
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
    private static final long FOCUS_MORPH_DURATION_MS = 420L;

    private final OrbitGlyphRenderer glyphRenderer = new OrbitGlyphRenderer();
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();
    private final RectF glyphRect = new RectF();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final float density;
    private Listener listener;
    private boolean antigravityActive = false;
    private float focusProgress = 0f; // 0f = Gemini centered, 1f = Antigravity centered
    private ValueAnimator focusAnimator = null;
    private int inactiveBadge = BADGE_NONE;
    private boolean darkTheme = false;
    private boolean dockRight = true;
    private float yFraction = 0.21f;
    private boolean tucked = false;
    private boolean tempHidden = false;
    private boolean splashControlled = false;
    private boolean switcherEnabled = true;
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
        this.density = context.getResources().getDisplayMetrics().density;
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

    boolean isDockedRight() {
        return dockRight;
    }

    void setSwitcherEnabled(boolean enabled) {
        this.switcherEnabled = enabled;
        handler.removeCallbacks(tuckRunnable);
        handler.removeCallbacks(longPressRunnable);
        animate().cancel();
        if (!enabled) {
            setAlpha(0f);
            setVisibility(GONE);
            updateGestureExclusion();
        } else if (!splashControlled && !tempHidden) {
            setVisibility(VISIBLE);
            tucked = false;
            View parent = getParentView();
            if (parent != null && parent.getHeight() > 0) {
                setTranslationY(clampedY(parentContentHeight(parent) * yFraction));
                setTranslationX(dockedTranslationX(false));
            }
            setAlpha(0f);
            animate().alpha(0.96f).setDuration(240L).withEndAction(() -> {
                updateGestureExclusion();
                scheduleTuck();
            }).start();
        }
    }

    boolean isSwitcherEnabled() {
        return switcherEnabled;
    }

    boolean getDockedCenterInWindow(float[] outWindowXY) {
        if (!switcherEnabled) return false;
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

    void setSplashControlled(boolean controlled) {
        this.splashControlled = controlled;
        handler.removeCallbacks(tuckRunnable);
        animate().cancel();
        if (!switcherEnabled) {
            setAlpha(0f);
            setVisibility(GONE);
            return;
        }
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

    void revealFromSplash() {
        splashControlled = false;
        tucked = false;
        handler.removeCallbacks(tuckRunnable);
        animate().cancel();
        if (!switcherEnabled) {
            setVisibility(GONE);
            setAlpha(0f);
            return;
        }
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
        this.antigravityActive = isAntigravity;
        float targetFocus = isAntigravity ? 1f : 0f;

        if (!changed && Math.abs(focusProgress - targetFocus) < 0.001f) {
            if (!splashControlled && switcherEnabled) wakeUp();
            return;
        }

        if (focusAnimator != null) {
            focusAnimator.cancel();
            focusAnimator = null;
        }

        boolean shouldAnimate = switcherEnabled && !splashControlled && !tempHidden && getVisibility() == VISIBLE;
        if (shouldAnimate) {
            ValueAnimator anim = ValueAnimator.ofFloat(focusProgress, targetFocus);
            anim.setDuration(FOCUS_MORPH_DURATION_MS);
            anim.setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f));
            anim.addUpdateListener(a -> {
                focusProgress = (float) a.getAnimatedValue();
                invalidate();
            });
            focusAnimator = anim;
            anim.start();

            animate().cancel();
            setScaleX(0.92f);
            setScaleY(0.92f);
            animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(320L)
                    .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f))
                    .start();
        } else {
            focusProgress = targetFocus;
            invalidate();
        }

        if (!splashControlled && switcherEnabled) {
            wakeUp();
        }
    }

    void setInactiveBadge(int badge) {
        if (this.inactiveBadge != badge) {
            this.inactiveBadge = badge;
            if (badge == BADGE_NEEDS_YOU && !splashControlled && switcherEnabled) wakeUp();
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
        if (!switcherEnabled || splashControlled) return;
        animate().cancel();
        if (hidden) {
            setAlpha(0f);
            setVisibility(INVISIBLE);
            updateGestureExclusion();
        } else {
            setVisibility(VISIBLE);
            updateGestureExclusion();
            animate().alpha(tucked ? 0.42f : 0.96f).setDuration(160).start();
        }
    }

    void wakeUp() {
        if (!switcherEnabled || splashControlled) return;
        setTucked(false, true);
        scheduleTuck();
    }

    void reclampToBounds() {
        post(() -> {
            View parent = getParentView();
            if (parent == null || parent.getHeight() <= 0 || parent.getWidth() <= 0) return;
            setTranslationY(clampedY(parentContentHeight(parent) * yFraction));
            if (splashControlled || !switcherEnabled) {
                setTranslationX(dockedTranslationX(false));
            } else {
                setTranslationX(dockedTranslationX(tucked));
                updateGestureExclusion();
            }
        });
    }

    private void scheduleTuck() {
        handler.removeCallbacks(tuckRunnable);
        if (switcherEnabled && !splashControlled && inactiveBadge != BADGE_NEEDS_YOU) {
            handler.postDelayed(tuckRunnable, IDLE_TUCK_DELAY_MS);
        }
    }

    private void setTucked(boolean shouldTuck, boolean animate) {
        this.tucked = shouldTuck;
        if (!switcherEnabled || tempHidden || splashControlled || getWidth() == 0) return;
        float targetX = dockedTranslationX(shouldTuck);
        float targetAlpha = shouldTuck ? 0.42f : 0.96f;
        animate().cancel();
        if (animate) {
            animate()
                    .translationX(targetX)
                    .alpha(targetAlpha)
                    .setDuration(240)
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
            if (splashControlled || !switcherEnabled) {
                setTranslationX(dockedTranslationX(false));
            } else {
                setTucked(tucked, false);
                scheduleTuck();
            }
        }
        updateGestureExclusion();
    }

    private void updateGestureExclusion() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        if (!switcherEnabled || tempHidden || splashControlled || getVisibility() != VISIBLE) {
            ViewCompat.setSystemGestureExclusionRects(this, Collections.emptyList());
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        ViewCompat.setSystemGestureExclusionRects(this, Collections.singletonList(new Rect(0, 0, w, h)));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!switcherEnabled || tempHidden || splashControlled) return false;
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
                .setDuration(220)
                .withEndAction(() -> {
                    updateGestureExclusion();
                    scheduleTuck();
                })
                .start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float pad = dp(1);
        pillRect.set(pad, pad, w - pad, h - pad);
        float radius = pillRect.height() * 0.5f;
        canvas.drawRoundRect(pillRect, radius, radius, bgPaint);
        canvas.drawRoundRect(pillRect, radius, radius, borderPaint);

        float inset = Math.min(w, h) * 0.16f;
        glyphRect.set(inset, inset, w - inset, h - inset);
        glyphRenderer.draw(canvas, glyphRect, focusProgress, 1f, darkTheme, dp(1.15f));

        if (inactiveBadge != BADGE_NONE) {
            dotPaint.setColor(inactiveBadge == BADGE_NEEDS_YOU ? 0xFFF59E0B : 0xFF34A853);
            float dotR = dp(inactiveBadge == BADGE_NEEDS_YOU ? 3.8f : 3.0f);
            float dotCx = dockRight ? dp(7.5f) : (w - dp(7.5f));
            float dotCy = dp(7.5f);
            canvas.drawCircle(dotCx, dotCy, dotR, dotPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        handler.removeCallbacksAndMessages(null);
        if (focusAnimator != null) {
            focusAnimator.cancel();
            focusAnimator = null;
        }
    }

    private float dp(float v) {
        return v * density;
    }
}
