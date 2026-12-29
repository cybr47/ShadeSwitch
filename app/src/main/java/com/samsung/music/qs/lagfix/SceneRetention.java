package com.samsung.music.qs.lagfix;

/**
 * Decides when Samsung's Quick Settings scene may stay built while Notifications is showing.
 * Contains no Android or Samsung types so every rule can be unit tested.
 */
final class SceneRetention {
    // Samsung evaluates its "is presenting" value on a coroutine; everything else is main thread.
    private volatile boolean held;

    /** True when the scene must be reported as presenting even though Notifications is showing. */
    boolean holdsScene(boolean shadeCollapsed) {
        return held && !shadeCollapsed;
    }

    boolean isHeld() {
        return held;
    }

    /** Call before Samsung's "hidden" fraction is written, so the scene never sees the gap. */
    void onSettled(int panelState, boolean shadeOpen, boolean unlocked) {
        held = canHold(panelState, shadeOpen, unlocked);
    }

    void onPrepared() {
        held = true;
    }

    /** @return whether something was held, so the caller must have Samsung evaluate it again */
    boolean release() {
        boolean wasHeld = held;
        held = false;
        return wasHeld;
    }

    static boolean canHold(int panelState, boolean shadeOpen, boolean unlocked) {
        return panelState == HorizontalTransitionMath.SHADE_STATE && shadeOpen && unlocked;
    }

    /** Whether the shade has come to rest on Notifications with nothing prepared yet. */
    boolean shouldPrepare(int panelState, boolean shadeOpen, boolean unlocked,
            float expansion, boolean tracking) {
        return !held && !tracking && expansion >= 1.0f
                && canHold(panelState, shadeOpen, unlocked);
    }

    /**
     * Preparation costs one long frame, so it only runs while nothing is moving. A media card can
     * redraw forever; after {@code CALM_MS} without a touch that no longer counts as movement.
     */
    static final long QUIET_MS = 100;
    static final long CALM_MS = 1500;

    static boolean isIdle(long now, long lastDraw, long lastTouch, long waitingSince) {
        return now - Math.max(lastDraw, lastTouch) >= QUIET_MS
                || now - Math.max(lastTouch, waitingSince) >= CALM_MS;
    }
}
