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
        /** Clock, date and buttons. They fade with Notifications but may travel less. */
        float headerX;
    }

    /**
     * @param qsShown  0 on Notifications, 1 on Quick Settings
     * @param reversed true when Samsung's panel order puts Quick Settings on the left
     */
    void draw(float qsShown, float width, boolean reversed, Frame out);

    /** No overlap: pages move side by side across the full width. */
    PanelStyle SLIDE = (qsShown, width, reversed, out) -> {
        float qs = GlassFadeMath.clamp01(qsShown);
        float sign = reversed ? -1f : 1f;
        out.qsX = sign * width * (1f - qs);
        out.notificationsX = -sign * width * qs;
        out.headerX = out.notificationsX;
        out.qsAlpha = GlassFadeMath.alpha(qs);
        out.notificationsAlpha = GlassFadeMath.alpha(1f - qs);
    };

    /** Samsung's short travel, with the fades timed so the pages take turns. */
    PanelStyle REDUCED = (qsShown, width, reversed, out) -> {
        float qs = GlassFadeMath.clamp01(qsShown);
        float sign = reversed ? -1f : 1f;
        float travel = OneUiFadeMath.travel(width);
        out.qsX = sign * travel * OneUiFadeMath.away(qs);
        out.notificationsX = -sign * travel * OneUiFadeMath.away(1f - qs);
        out.headerX = out.notificationsX;
        out.qsAlpha = OneUiFadeMath.alpha(qs);
        out.notificationsAlpha = OneUiFadeMath.alpha(1f - qs);
    };

    /** Samsung's own movement and fades, so the pages overlap as they do without ShadeSwitch. */
    PanelStyle STOCK = (qsShown, width, reversed, out) -> {
        float qs = GlassFadeMath.clamp01(qsShown);
        float sign = reversed ? -1f : 1f;
        float notifications = OneUiFadeMath.stockNotificationsAlpha(1f - qs);
        out.qsX = sign * OneUiFadeMath.SAMSUNG_TRAVEL_PX * (1f - qs);
        out.notificationsX = -sign * OneUiFadeMath.SAMSUNG_TRAVEL_PX * (1f - notifications);
        out.headerX = -sign * OneUiFadeMath.SAMSUNG_HEADER_TRAVEL_PX * (1f - notifications);
        out.qsAlpha = qs;
        out.notificationsAlpha = notifications;
    };

    /** Unknown or missing values fall back to Slide. */
    static PanelStyle forPreference(String value) {
        return switch (ShadeSwitchPrefs.normalizeStyle(value)) {
            case ShadeSwitchPrefs.STYLE_REDUCED -> REDUCED;
            case ShadeSwitchPrefs.STYLE_STOCK -> STOCK;
            default -> SLIDE;
        };
    }
}
