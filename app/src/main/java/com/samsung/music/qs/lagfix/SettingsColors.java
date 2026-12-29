package com.samsung.music.qs.lagfix;

import android.content.Context;
import android.content.res.Configuration;

/** The phone's own dynamic colours, in Material 3 roles. Dark mode is true black. */
final class SettingsColors {
    final boolean night;
    final int background, text, secondaryText, surface, outline;
    final int primary, onPrimary, onPrimaryIcon, error;

    SettingsColors(Context context) {
        night = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        background = night ? 0xFF000000 : 0xFFFFFFFF;
        text = context.getColor(night
                ? android.R.color.system_neutral1_50 : android.R.color.system_neutral1_900);
        secondaryText = context.getColor(night
                ? android.R.color.system_neutral2_300 : android.R.color.system_neutral2_600);
        surface = context.getColor(night
                ? android.R.color.system_neutral1_800 : android.R.color.system_neutral1_100);
        outline = context.getColor(night
                ? android.R.color.system_neutral2_400 : android.R.color.system_neutral2_500);
        primary = context.getColor(night
                ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600);
        onPrimary = context.getColor(night
                ? android.R.color.system_accent1_800 : android.R.color.system_accent1_0);
        onPrimaryIcon = context.getColor(night
                ? android.R.color.system_accent1_100 : android.R.color.system_accent1_700);
        error = night ? 0xFFF2B8B5 : 0xFFB3261E;
    }
}
