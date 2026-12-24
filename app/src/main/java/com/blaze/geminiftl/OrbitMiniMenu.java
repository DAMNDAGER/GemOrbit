package com.blaze.geminiftl;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Native OLED-adaptive floating mini quick-settings card triggered by long-pressing
 * OrbitSwitcherView (or tapping the embedded light-blue entry inside native web Settings).
 * Zero external dependencies; cleanly dismisses on outside tap.
 */
final class OrbitMiniMenu {

    interface Callbacks {
        void onToggleBgAlerts(boolean enabled);
        void onOpenSystemNotificationSettings();
        void onOpenBatterySettings();
        void onSetDefaultStartTab(boolean startAntigravity);
        void onSelectAppMode(int appMode);
        void onReloadCurrent();
        void onReclaimAntigravity();
    }

    private OrbitMiniMenu() {}

    static PopupWindow show(
            Context context,
            View rootView,
            View anchor,
            int pageBgColor,
            boolean bgAlertsEnabled,
            boolean batteryUnrestricted,
            boolean defaultStartAntigravity,
            int appMode,
            boolean antigravityLoaded,
            Callbacks cb
    ) {
        if (context == null || rootView == null || cb == null) return null;

        float density = context.getResources().getDisplayMetrics().density;
        boolean dark = isDark(pageBgColor);

        int cardBg = dark ? 0xF71E2023 : 0xFAFFFFFF;
        int cardBorder = dark ? 0x33FFFFFF : 0x1F0F172A;
        int dividerColor = dark ? 0x1FFFFFFF : 0x140F172A;
        int primaryText = dark ? 0xFFF1F3F4 : 0xFF1A1C1E;
        int secondaryText = dark ? 0xFF9AA0A6 : 0xFF5F6368;
        int accentBlue = dark ? 0xFF8AB4F8 : 0xFF1A73E8;
        int accentBg = dark ? 0x248AB4F8 : 0x161A73E8;
        int okGreen = dark ? 0xFF81C995 : 0xFF188038;
        int warnAmber = dark ? 0xFFFDD663 : 0xFFB06000;
        int segBg = dark ? 0xFF2B2D31 : 0xFFF1F3F6;
        int segActiveBg = dark ? 0xFF3C4047 : 0xFFFFFFFF;

        int cardWidthPx = dp(density, 284);
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(density, 14);
        int padV = dp(density, 12);
        card.setPadding(padH, padV, padH, padV);
        card.setBackground(roundedRect(cardBg, dp(density, 18), dp(density, 1), cardBorder));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            card.setElevation(dp(density, 12));
        }

        final PopupWindow popup = new PopupWindow(
                card,
                cardWidthPx,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true
        );
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setFocusable(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            popup.setElevation(dp(density, 12));
        }

        // Header
        TextView title = new TextView(context);
        title.setText(R.string.mini_menu_title);
        title.setTextColor(secondaryText);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(density, 2), 0, dp(density, 2), dp(density, 8));
        card.addView(title);

        // 1. Background Alerts toggle + System Notification Settings link
        LinearLayout notifRow = makeRow(context, density);
        LinearLayout notifLabelCol = new LinearLayout(context);
        notifLabelCol.setOrientation(LinearLayout.VERTICAL);
        notifLabelCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView notifTitle = makePrimaryLabel(context, context.getString(R.string.mini_menu_bg_alerts), primaryText);
        TextView notifSub = new TextView(context);
        notifSub.setText(R.string.mini_menu_sys_notif_settings);
        notifSub.setTextColor(accentBlue);
        notifSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        notifSub.setPadding(0, dp(density, 2), 0, 0);
        notifSub.setOnClickListener(v -> {
            popup.dismiss();
            cb.onOpenSystemNotificationSettings();
        });
        notifLabelCol.addView(notifTitle);
        notifLabelCol.addView(notifSub);

        Switch notifSwitch = new Switch(context);
        notifSwitch.setChecked(bgAlertsEnabled);
        notifSwitch.setOnCheckedChangeListener((btn, checked) -> {
            cb.onToggleBgAlerts(checked);
            popup.dismiss();
        });
        notifRow.addView(notifLabelCol);
        notifRow.addView(notifSwitch);
        card.addView(notifRow);

        card.addView(makeDivider(context, density, dividerColor));

        // 2. Battery unrestricted quick status & direct shortcut
        LinearLayout batRow = makeRow(context, density);
        TextView batTitle = makePrimaryLabel(context, context.getString(R.string.mini_menu_battery), primaryText);
        batTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView batBadge = new TextView(context);
        batBadge.setText(batteryUnrestricted
                ? R.string.mini_menu_battery_ok
                : R.string.mini_menu_battery_restricted);
        batBadge.setTextColor(batteryUnrestricted ? okGreen : warnAmber);
        batBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        batBadge.setTypeface(Typeface.DEFAULT_BOLD);
        batRow.addView(batTitle);
        batRow.addView(batBadge);
        batRow.setOnClickListener(v -> {
            popup.dismiss();
            cb.onOpenBatterySettings();
        });
        card.addView(batRow);

        card.addView(makeDivider(context, density, dividerColor));

        // 3. Default startup tab segmented pill (only shown in Dual mode)
        if (appMode == MainActivity.MODE_DUAL) {
            LinearLayout startRow = makeRow(context, density);
            TextView startLabel = makePrimaryLabel(context, context.getString(R.string.mini_menu_default_tab), primaryText);
            startLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout segWrap = new LinearLayout(context);
            segWrap.setOrientation(LinearLayout.HORIZONTAL);
            segWrap.setPadding(dp(density, 2), dp(density, 2), dp(density, 2), dp(density, 2));
            segWrap.setBackground(roundedRect(segBg, dp(density, 10), 0, 0));

            TextView gemSeg = makeSegmentButton(context, density, "Gemini", !defaultStartAntigravity, segActiveBg, accentBlue, secondaryText);
            TextView agySeg = makeSegmentButton(context, density, "AGY", defaultStartAntigravity, segActiveBg, accentBlue, secondaryText);
            gemSeg.setOnClickListener(v -> {
                cb.onSetDefaultStartTab(false);
                updateSegmentStyle(gemSeg, true, density, segActiveBg, accentBlue, secondaryText);
                updateSegmentStyle(agySeg, false, density, segActiveBg, accentBlue, secondaryText);
            });
            agySeg.setOnClickListener(v -> {
                cb.onSetDefaultStartTab(true);
                updateSegmentStyle(gemSeg, false, density, segActiveBg, accentBlue, secondaryText);
                updateSegmentStyle(agySeg, true, density, segActiveBg, accentBlue, secondaryText);
            });
            segWrap.addView(gemSeg);
            segWrap.addView(agySeg);
            startRow.addView(startLabel);
            startRow.addView(segWrap);
            card.addView(startRow);

            card.addView(makeDivider(context, density, dividerColor));
        }

        // 4. Running mode 3-way selector (Dual | Gemini Only | AGY Only)
        LinearLayout modeCol = new LinearLayout(context);
        modeCol.setOrientation(LinearLayout.VERTICAL);
        modeCol.setPadding(dp(density, 2), dp(density, 9), dp(density, 2), dp(density, 9));

        TextView modeLabel = makePrimaryLabel(context, context.getString(R.string.mini_menu_app_mode), primaryText);
        modeLabel.setPadding(0, 0, 0, dp(density, 7));
        modeCol.addView(modeLabel);

        LinearLayout modeSegWrap = new LinearLayout(context);
        modeSegWrap.setOrientation(LinearLayout.HORIZONTAL);
        modeSegWrap.setPadding(dp(density, 2), dp(density, 2), dp(density, 2), dp(density, 2));
        modeSegWrap.setBackground(roundedRect(segBg, dp(density, 10), 0, 0));

        TextView dualSeg = makeEqualSegmentButton(
                context, density, context.getString(R.string.mini_menu_mode_dual),
                appMode == MainActivity.MODE_DUAL, segActiveBg, accentBlue, secondaryText);
        TextView gemOnlySeg = makeEqualSegmentButton(
                context, density, context.getString(R.string.mini_menu_mode_gemini_only),
                appMode == MainActivity.MODE_GEMINI_ONLY, segActiveBg, accentBlue, secondaryText);
        TextView agyOnlySeg = makeEqualSegmentButton(
                context, density, context.getString(R.string.mini_menu_mode_agy_only),
                appMode == MainActivity.MODE_AGY_ONLY, segActiveBg, accentBlue, secondaryText);

        dualSeg.setOnClickListener(v -> {
            popup.dismiss();
            cb.onSelectAppMode(MainActivity.MODE_DUAL);
        });
        gemOnlySeg.setOnClickListener(v -> {
            popup.dismiss();
            cb.onSelectAppMode(MainActivity.MODE_GEMINI_ONLY);
        });
        agyOnlySeg.setOnClickListener(v -> {
            popup.dismiss();
            cb.onSelectAppMode(MainActivity.MODE_AGY_ONLY);
        });

        modeSegWrap.addView(dualSeg);
        modeSegWrap.addView(gemOnlySeg);
        modeSegWrap.addView(agyOnlySeg);
        modeCol.addView(modeSegWrap);
        card.addView(modeCol);

        card.addView(makeDivider(context, density, dividerColor));

        // 5. Compact bottom action pills (Reload | Release AGY)
        LinearLayout actionsRow = new LinearLayout(context);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setPadding(0, dp(density, 8), 0, dp(density, 2));

        TextView reloadBtn = makeActionChip(context, density, context.getString(R.string.menu_reload_current), accentBg, accentBlue);
        LinearLayout.LayoutParams reloadLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        reloadBtn.setLayoutParams(reloadLp);
        reloadBtn.setOnClickListener(v -> {
            popup.dismiss();
            cb.onReloadCurrent();
        });
        actionsRow.addView(reloadBtn);

        if (antigravityLoaded && appMode != MainActivity.MODE_AGY_ONLY) {
            TextView reclaimBtn = makeActionChip(context, density, context.getString(R.string.mini_menu_reclaim_short), segBg, secondaryText);
            LinearLayout.LayoutParams reclaimLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            reclaimLp.setMarginStart(dp(density, 8));
            reclaimBtn.setLayoutParams(reclaimLp);
            reclaimBtn.setOnClickListener(v -> {
                popup.dismiss();
                cb.onReclaimAntigravity();
            });
            actionsRow.addView(reclaimBtn);
        }
        card.addView(actionsRow);

        // Compute clean anchor position near switcher or centered if switcher is hidden
        card.measure(
                View.MeasureSpec.makeMeasureSpec(cardWidthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        );
        int menuW = card.getMeasuredWidth();
        int menuH = card.getMeasuredHeight();
        int screenW = rootView.getWidth();
        int screenH = rootView.getHeight();
        int margin = dp(density, 12);

        if (anchor != null && anchor.getVisibility() == View.VISIBLE && screenW > 0 && screenH > 0) {
            int[] loc = new int[2];
            anchor.getLocationInWindow(loc);
            int anchorCx = loc[0] + anchor.getWidth() / 2;
            int anchorCy = loc[1] + anchor.getHeight() / 2;

            int x = (anchorCx > screenW / 2)
                    ? Math.max(margin, loc[0] - menuW - dp(density, 8))
                    : Math.min(screenW - menuW - margin, loc[0] + anchor.getWidth() + dp(density, 8));
            int y = Math.max(dp(density, 48), Math.min(screenH - menuH - dp(density, 24), anchorCy - menuH / 3));
            popup.showAtLocation(rootView, Gravity.NO_GRAVITY, x, y);
        } else {
            popup.showAtLocation(rootView, Gravity.CENTER, 0, 0);
        }

        // Soft entrance animation
        card.setAlpha(0f);
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220L)
                .setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f))
                .start();

        return popup;
    }

    private static LinearLayout makeRow(Context ctx, float d) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(d, 2), dp(d, 9), dp(d, 2), dp(d, 9));
        return row;
    }

    private static TextView makePrimaryLabel(Context ctx, String text, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        return tv;
    }

    private static View makeDivider(Context ctx, float d, int color) {
        View v = new View(ctx);
        v.setBackgroundColor(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(d * 0.7f))));
        return v;
    }

    private static TextView makeSegmentButton(
            Context ctx, float d, String text, boolean active,
            int activeBg, int activeColor, int inactiveColor
    ) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(d, 10), dp(d, 5), dp(d, 10), dp(d, 5));
        updateSegmentStyle(tv, active, d, activeBg, activeColor, inactiveColor);
        return tv;
    }

    private static TextView makeEqualSegmentButton(
            Context ctx, float d, String text, boolean active,
            int activeBg, int activeColor, int inactiveColor
    ) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(d, 6), dp(d, 6), dp(d, 6), dp(d, 6));
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        updateSegmentStyle(tv, active, d, activeBg, activeColor, inactiveColor);
        return tv;
    }

    private static void updateSegmentStyle(
            TextView tv, boolean active, float d,
            int activeBg, int activeColor, int inactiveColor
    ) {
        tv.setTextColor(active ? activeColor : inactiveColor);
        tv.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        tv.setBackground(active ? roundedRect(activeBg, dp(d, 8), 0, 0) : null);
    }

    private static TextView makeActionChip(Context ctx, float d, String text, int bg, int fg) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(d, 10), dp(d, 8), dp(d, 10), dp(d, 8));
        tv.setBackground(roundedRect(bg, dp(d, 10), 0, 0));
        return tv;
    }

    private static GradientDrawable roundedRect(int fill, int radiusPx, int strokeWidthPx, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(radiusPx);
        if (strokeWidthPx > 0) {
            gd.setStroke(strokeWidthPx, strokeColor);
        }
        return gd;
    }

    private static boolean isDark(int color) {
        int r = Color.red(color);
        int g = Color.green(color);
        int b = Color.blue(color);
        return (r * 299 + g * 587 + b * 114) / 1000 <= 140;
    }

    private static int dp(float density, int v) {
        return Math.round(v * density);
    }
}
