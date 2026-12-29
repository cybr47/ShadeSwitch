package com.samsung.music.qs.lagfix;

import static com.samsung.music.qs.lagfix.HorizontalTransitionMath.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class HorizontalTransitionMathTest {
    @Test
    public void samsungsTargetStateDecidesTheDirection() {
        assertTrue(isTransitionToQs(QS_STATE, DIRECTION_RIGHT, false));
        assertFalse(isTransitionToQs(SHADE_STATE, DIRECTION_LEFT, false));
    }

    @Test
    public void swipeDirectionDecidesWhenTheTargetIsUnknown() {
        assertTrue(isTransitionToQs(TRANSITION_STATE, DIRECTION_LEFT, false));
        assertFalse(isTransitionToQs(TRANSITION_STATE, DIRECTION_RIGHT, false));
        assertFalse(isTransitionToQs(TRANSITION_STATE, DIRECTION_LEFT, true));
        assertTrue(isTransitionToQs(TRANSITION_STATE, DIRECTION_RIGHT, true));
    }

    @Test
    public void shownFractionIsTheSameSceneFromEitherSide() {
        assertEquals(0.3f, qsShownFraction(0.3f, true), 0f);
        assertEquals(0.7f, qsShownFraction(0.3f, false), 1e-6f);
        assertEquals(1f, qsShownFraction(4f, true), 0f);
        assertEquals(0f, qsShownFraction(Float.NaN, true), 0f);
    }

    @Test
    public void onlyNotificationsHidesTheComposeScene() {
        assertEquals(1f, settledSlideFraction(SHADE_STATE), 0f);
        assertEquals(0f, settledSlideFraction(QS_STATE), 0f);
    }

    @Test
    public void notificationBlurFadesOnceWithItsPageAndRow() {
        assertEquals(0.25f, effectiveNotificationBlurAlpha(0.5f, 0.5f, false, 0.1f), 0f);
        assertEquals(0.05f, effectiveNotificationBlurAlpha(0.5f, 0.5f, true, 0.1f), 1e-6f);
        assertEquals(0f, effectiveNotificationBlurAlpha(0f, 1f, false, 1f), 0f);
    }
}
