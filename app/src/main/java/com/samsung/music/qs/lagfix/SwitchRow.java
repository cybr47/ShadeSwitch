package com.samsung.music.qs.lagfix;

import android.content.Context;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;

/** Title, one short line and a switch. */
final class SwitchRow extends ChoiceLayout {
    private final PillSwitch pill;

    SwitchRow(Context context, SettingsColors colors, int titleRes, int summaryRes, int sidePadding) {
        super(context, colors, Switch.class);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(dp(72));
        setPaddingRelative(sidePadding, dp(14), sidePadding, dp(14));

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(VERTICAL);
        column.addView(text(titleRes, 17, colors.text), fill());
        LayoutParams summaryParams = fill();
        summaryParams.topMargin = dp(2);
        column.addView(text(summaryRes, 14, colors.secondaryText), summaryParams);
        LayoutParams columnParams = share();
        columnParams.setMarginEnd(dp(20));
        addView(column, columnParams);

        pill = new PillSwitch(context, colors);
        addView(pill, new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    void showChecked(boolean value, boolean animate) {
        pill.setOn(value, animate);
    }
}
