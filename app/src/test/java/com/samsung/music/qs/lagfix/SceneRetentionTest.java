package com.samsung.music.qs.lagfix;

import static com.samsung.music.qs.lagfix.HorizontalTransitionMath.QS_STATE;
import static com.samsung.music.qs.lagfix.HorizontalTransitionMath.SHADE_STATE;
import static com.samsung.music.qs.lagfix.HorizontalTransitionMath.TRANSITION_STATE;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class SceneRetentionTest {
    private final SceneRetention retention = new SceneRetention();

    @Test
    public void startsWithSamsungsBehaviour() {
        assertFalse(retention.holdsScene(false));
    }

    @Test
    public void settlingOnNotificationsKeepsTheSceneUntilTheShadeCollapses() {
        retention.onSettled(SHADE_STATE, true, true);
        assertTrue(retention.holdsScene(false));
        assertFalse(retention.holdsScene(true));
    }

    @Test
    public void quickSettingsNeedsNoHolding() {
        retention.onSettled(SHADE_STATE, true, true);
        retention.onSettled(QS_STATE, true, true);
        assertFalse(retention.isHeld());
    }

    @Test
    public void neverHoldsWhenClosingOrOnTheLockScreen() {
        retention.onSettled(SHADE_STATE, false, true);
        assertFalse(retention.isHeld());
        retention.onSettled(SHADE_STATE, true, false);
        assertFalse(retention.isHeld());
    }

    @Test
    public void releaseReportsWhetherSamsungMustEvaluateAgain() {
        retention.onPrepared();
        assertTrue(retention.release());
        assertFalse(retention.release());
        assertFalse(retention.holdsScene(false));
    }

    @Test
    public void preparesOnlyOnceTheOpenShadeRestsOnNotifications() {
        assertTrue(retention.shouldPrepare(SHADE_STATE, true, true, 1f, false));
        assertFalse(retention.shouldPrepare(SHADE_STATE, true, true, 0.98f, false));
        assertFalse(retention.shouldPrepare(SHADE_STATE, true, true, 1f, true));
        assertFalse(retention.shouldPrepare(QS_STATE, true, true, 1f, false));
        assertFalse(retention.shouldPrepare(TRANSITION_STATE, true, true, 1f, false));
        assertFalse(retention.shouldPrepare(SHADE_STATE, true, false, 1f, false));
        retention.onPrepared();
        assertFalse(retention.shouldPrepare(SHADE_STATE, true, true, 1f, false));
    }

    @Test
    public void waitsForDrawingAndTouchesToStop() {
        assertTrue(SceneRetention.isIdle(1000, 900, 0, 700));
        assertFalse(SceneRetention.isIdle(1000, 950, 0, 700));
        assertFalse(SceneRetention.isIdle(1000, 900, 980, 700));
    }

    @Test
    public void endlessMediaAnimationDoesNotBlockPreparationForever() {
        assertFalse(SceneRetention.isIdle(2100, 2095, 0, 700));
        assertTrue(SceneRetention.isIdle(2200, 2195, 0, 700));
        assertFalse(SceneRetention.isIdle(2200, 2195, 1500, 700));
    }
}
