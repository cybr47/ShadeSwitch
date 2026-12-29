package com.samsung.music.qs.lagfix;

/**
 * Timing for the One UI style.
 *
 * <p>Samsung fades Notifications over half of the swipe but Quick Settings over all of it, so both are
 * readable in the middle. Here both pages use one curve: a page is invisible until {@link #APPEAR} of
 * it is shown, then eases in. The two curves cross at about 20% opacity, which is enough to avoid a
 * blank flash and too faint to read.
 */
final class OneUiFadeMath {
    /** Samsung moves both pages by this many pixels, whatever the density. */
    static final float SAMSUNG_TRAVEL_PX = 300f;
    /** Keeps the travel short on a narrow panel. */
    static final float MAX_TRAVEL_OF_WIDTH = 0.3f;
    static final float APPEAR = 0.44f;

    private OneUiFadeMath() {
    }

    private static float progress(float shown) {
        return GlassFadeMath.clamp01((shown - APPEAR) / (1f - APPEAR));
    }

    static float alpha(float shown) {
        float left = 1f - progress(shown);
        return 1f - left * left;
    }

    /** How far out the page is: 0 in place, 1 at full travel. Reaches 1 exactly when invisible. */
    static float away(float shown) {
        return 1f - progress(shown);
    }

    static float travel(float width) {
        return Math.min(SAMSUNG_TRAVEL_PX, width * MAX_TRAVEL_OF_WIDTH);
    }
}
