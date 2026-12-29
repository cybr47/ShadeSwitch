package com.samsung.music.qs.lagfix;

/**
 * How a horizontal swipe looks. A style only turns "how much of Quick Settings is shown" into a
 * position and opacity for each page, so following the finger, reversing, and both swipe directions
 * behave identically in every style.
 */
interface PanelStyle {
    /** One frame, reused for the whole swipe. */
    final class Frame {
        float qsX;
        float qsAlpha;
        float notificationsX;
        float notificationsAlpha;
    }

    /**
     * @param qsShown  0 on Notifications, 1 on Quick Settings
     * @param reversed true when Samsung's panel order puts Quick Settings on the left
     */
    void draw(float qsShown, float width, boolean reversed, Frame out);

    /** Pages move side by side across the full width and never overlap. */
    PanelStyle SLIDE = (qsShown, width, reversed, out) -> {
        float qs = GlassFadeMath.clamp01(qsShown);
        float sign = reversed ? -1f : 1f;
        out.qsX = sign * width * (1f - qs);
        out.notificationsX = -sign * width * qs;
        out.qsAlpha = GlassFadeMath.alpha(qs);
        out.notificationsAlpha = GlassFadeMath.alpha(1f - qs);
    };

    /** Samsung's short travel and crossfade, with the fades timed so the pages take turns. */
    PanelStyle ONE_UI = (qsShown, width, reversed, out) -> {
        float qs = GlassFadeMath.clamp01(qsShown);
        float sign = reversed ? -1f : 1f;
        float travel = OneUiFadeMath.travel(width);
        out.qsX = sign * travel * OneUiFadeMath.away(qs);
        out.notificationsX = -sign * travel * OneUiFadeMath.away(1f - qs);
        out.qsAlpha = OneUiFadeMath.alpha(qs);
        out.notificationsAlpha = OneUiFadeMath.alpha(1f - qs);
    };

    /** Unknown or missing values fall back to Slide. */
    static PanelStyle forPreference(String value) {
        return ShadeSwitchPrefs.STYLE_ONE_UI.equals(ShadeSwitchPrefs.normalizeStyle(value))
                ? ONE_UI : SLIDE;
    }
}
