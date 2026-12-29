package com.samsung.music.qs.lagfix;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.RadioButton;
import android.widget.TextView;

/** One animation style: a small moving preview above its name. */
final class StyleOption extends ChoiceLayout {
    private final StylePreview preview;
    private final TextView label;

    StyleOption(Context context, SettingsColors colors, int labelRes, PanelStyle style) {
        super(context, colors, RadioButton.class);
        setOrientation(VERTICAL);
        setPadding(dp(8), dp(8), dp(8), dp(8));

        preview = new StylePreview(context, colors, style);
        addView(preview, new LayoutParams(LayoutParams.MATCH_PARENT, dp(148)));

        label = text(labelRes, 16, colors.text);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams labelParams = fill();
        labelParams.topMargin = dp(10);
        labelParams.bottomMargin = dp(4);
        addView(label, labelParams);
    }

    @Override
    void showChecked(boolean value, boolean animate) {
        preview.setChosen(value);
        label.setTextColor(value ? colors.primary : colors.secondaryText);
        label.setTypeface(value ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        preview.setEnabled(enabled);
    }
}
