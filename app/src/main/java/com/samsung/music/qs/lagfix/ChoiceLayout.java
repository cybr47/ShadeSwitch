package com.samsung.music.qs.lagfix;

import android.content.Context;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A tappable block that TalkBack reads as one switch or radio button. */
abstract class ChoiceLayout extends LinearLayout {
    static final float DISABLED_ALPHA = 0.38f;

    protected final SettingsColors colors;
    private final Class<?> role;
    private boolean checked;

    ChoiceLayout(Context context, SettingsColors colors, Class<?> role) {
        super(context);
        this.colors = colors;
        this.role = role;
        TypedValue ripple = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
        setBackgroundResource(ripple.resourceId);
        setFocusable(true);
    }

    final boolean isChecked() {
        return checked;
    }

    final void setChecked(boolean value, boolean animate) {
        boolean changed = checked != value;
        checked = value;
        showChecked(value, animate && changed);
        if (changed) {
            sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
        }
    }

    abstract void showChecked(boolean value, boolean animate);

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
        info.setClassName(role.getName());
        info.setCheckable(true);
        info.setChecked(checked);
    }

    final TextView text(int stringRes, float sp, int color) {
        TextView view = new TextView(getContext());
        view.setText(stringRes);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        return view;
    }

    final int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    static LayoutParams fill() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LayoutParams share() {
        return new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }
}
