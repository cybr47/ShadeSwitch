package com.samsung.music.qs.lagfix;

/** Panel-state constants and pure calculations shared by every horizontal animation style. */
final class HorizontalTransitionMath {
    /** Values of {@code SecPanelSplitHelper.currentState}. */
    static final int QS_STATE = 0;
    static final int SHADE_STATE = 1;
    static final int TRANSITION_STATE = 2;

    /** Names of the horizontal {@code PanelSlideEventHandler.Direction} constants. */
    static final String DIRECTION_LEFT = "LEFT";
    static final String DIRECTION_RIGHT = "RIGHT";

    /** Compose {@code slideFraction}: 0 draws Quick Settings in place, 1 hides it. */
    static final float COMPOSE_SLIDE_FRACTION_VISIBLE = 0.0f;
    static final float COMPOSE_SLIDE_FRACTION_HIDDEN = 1.0f;

    private HorizontalTransitionMath() {
    }

    static float clamp01(float value) {
        if (Float.isNaN(value) || value <= 0.0f) return 0.0f;
        return Math.min(value, 1.0f);
    }

    /**
     * Whether this drag leads to Quick Settings. Samsung's target state decides when it is known;
     * otherwise the swipe direction and the reversed panel order do.
     */
    static boolean isTransitionToQs(int stateToChange, String directionName, boolean reversed) {
        if (stateToChange == QS_STATE) return true;
        if (stateToChange == SHADE_STATE) return false;
        if (DIRECTION_LEFT.equals(directionName)) return !reversed;
        return DIRECTION_RIGHT.equals(directionName) && reversed;
    }

    /** How much of Quick Settings is shown, from Samsung's drag progress. */
    static float qsShownFraction(float fraction, boolean movingToQs) {
        float progress = clamp01(fraction);
        return movingToQs ? progress : 1.0f - progress;
    }

    static float settledSlideFraction(int panelState) {
        return panelState == SHADE_STATE
                ? COMPOSE_SLIDE_FRACTION_HIDDEN : COMPOSE_SLIDE_FRACTION_VISIBLE;
    }

    /**
     * Opacity for a notification card's window-level blur background.
     *
     * <p>That blur is not drawn into the notification list's own layer, so the list's page fade does
     * not reach it. Multiplying by the row's own opacity applies the page fade exactly once and keeps
     * any partial opacity the row already has.
     */
    static float effectiveNotificationBlurAlpha(float parentAlpha, float rowAlpha,
            boolean drawingAppearAnimation, float contentAlpha) {
        float own = clamp01(rowAlpha);
        if (drawingAppearAnimation) own = Math.min(own, clamp01(contentAlpha));
        return clamp01(parentAlpha) * own;
    }
}
