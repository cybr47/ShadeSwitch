package com.samsung.music.qs.lagfix;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** Title, one short line and a switch. TalkBack reads the whole row as one switch. */
final class SwitchRow extends LinearLayout {
    static final float DISABLED_ALPHA = 0.38f;

    private final PillSwitch pill;
    private boolean checked;

    SwitchRow(Context context, SettingsColors colors, int titleRes, int summaryRes, int sidePadding) {
        super(context);
        TypedValue ripple = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        setBackgroundResource(ripple.resourceId);
        setFocusable(true);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(dp(72));
        setPaddingRelative(sidePadding, dp(14), sidePadding, dp(14));

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(VERTICAL);
        column.addView(text(titleRes, 17, colors.text));
        LayoutParams summaryParams = new LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        summaryParams.topMargin = dp(2);
        column.addView(text(summaryRes, 14, colors.secondaryText), summaryParams);
        LayoutParams columnParams = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        columnParams.setMarginEnd(dp(20));
        addView(column, columnParams);

        pill = new PillSwitch(context, colors);
        addView(pill, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    void setChecked(boolean value, boolean animate) {
        boolean changed = checked != value;
        checked = value;
        pill.setOn(value, animate && changed);
        if (changed) sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).setAlpha(enabled ? 1f : DISABLED_ALPHA);
        }
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(Switch.class.getName());
        info.setCheckable(true);
        info.setChecked(checked);
    }

    private TextView text(int stringRes, float sp, int color) {
        TextView view = new TextView(getContext());
        view.setText(stringRes);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        return view;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
