package com.samsung.music.qs.lagfix;

import static com.samsung.music.qs.lagfix.HorizontalTransitionMath.QS_STATE;
import static com.samsung.music.qs.lagfix.HorizontalTransitionMath.SHADE_STATE;
import static com.samsung.music.qs.lagfix.HorizontalTransitionMath.TRANSITION_STATE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import org.junit.Before;
import org.junit.Test;

public final class HorizontalSwipeSessionTest {
    private static final class Page {
        int visibility = View.VISIBLE;
        float alpha = 1f;
        float x;
        int writes;

        Page(int visibility, float alpha) {
            this.visibility = visibility;
            this.alpha = alpha;
        }
    }

    private static final HorizontalSwipeSession.PropertyAccess<Page> ACCESS =
            new HorizontalSwipeSession.PropertyAccess<>() {
                @Override public int getVisibility(Page page) { return page.visibility; }
                @Override public void setVisibility(Page page, int value) { page.visibility = value; page.writes++; }
                @Override public float getAlpha(Page page) { return page.alpha; }
                @Override public void setAlpha(Page page, float value) { page.alpha = value; page.writes++; }
                @Override public float getTranslationX(Page page) { return page.x; }
                @Override public void setTranslationX(Page page, float value) { page.x = value; page.writes++; }
            };

    private final HorizontalSwipeSession session = new HorizontalSwipeSession();
    private final Page qs = new Page(View.INVISIBLE, 0f);
    private final Page shade = new Page(View.VISIBLE, 1f);

    @Before
    public void swipeFromNotifications() {
        session.begin(PanelStyle.SLIDE);
        session.markSlideFractionPinned(1f);
        session.applyPage(qs, 700f, 0.4f, ACCESS);
        session.applyPage(shade, -300f, 0.8f, ACCESS);
    }

    private static void assertPage(Page page, int visibility, float alpha, float x) {
        assertEquals(visibility, page.visibility);
        assertEquals(alpha, page.alpha, 0f);
        assertEquals(x, page.x, 0f);
    }

    @Test
    public void swipeMovesAndShowsBothPages() {
        assertPage(qs, View.VISIBLE, 0.4f, 700f);
        assertPage(shade, View.VISIBLE, 0.8f, -300f);
    }

    @Test
    public void completedSwipeLeavesSamsungsSettledValues() {
        session.settleAt(qs, 1f, ACCESS);
        session.settleAt(shade, 0f, ACCESS);
        session.restoreAndEnd(ACCESS);
        assertEquals(1f, qs.alpha, 0f);
        assertEquals(0f, qs.x, 0f);
        assertPage(shade, View.VISIBLE, 0f, 0f);
        assertFalse(session.isActive());
    }

    @Test
    public void settlingWritesEachPropertyOnce() {
        qs.writes = 0;
        qs.visibility = View.VISIBLE;
        session.settleAt(qs, 1f, ACCESS);
        session.restoreAndEnd(ACCESS);
        // Visibility back to Samsung's value, then opacity and position.
        assertEquals(3, qs.writes);
    }

    @Test
    public void reversingFollowsTheFingerWithoutLosingTheOriginalValues() {
        session.applyPage(qs, 200f, 0.9f, ACCESS);
        session.applyPage(qs, 900f, 0.1f, ACCESS);
        assertPage(qs, View.VISIBLE, 0.1f, 900f);
        session.restoreAndEnd(ACCESS);
        assertPage(qs, View.INVISIBLE, 0f, 0f);
    }

    @Test
    public void failureRestoresViewsAndTheFractionFromBeforeTheSwipe() {
        assertEquals(1f, session.slideFractionAfterEnd(TRANSITION_STATE), 0f);
        session.restoreAndEnd(ACCESS);
        assertPage(qs, View.INVISIBLE, 0f, 0f);
        assertPage(shade, View.VISIBLE, 1f, 0f);
    }

    @Test
    public void closingTheShadeUsesTheSettledFraction() {
        assertEquals(1f, session.slideFractionAfterEnd(SHADE_STATE), 0f);
        assertEquals(0f, session.slideFractionAfterEnd(QS_STATE), 0f);
    }

    @Test
    public void nudgedFractionIsRestoredAsExactlyHidden() {
        HorizontalSwipeSession other = new HorizontalSwipeSession();
        other.begin(PanelStyle.SLIDE);
        other.markSlideFractionPinned(Math.nextUp(1f));
        assertEquals(1f, other.slideFractionAfterEnd(TRANSITION_STATE), 0f);
    }

    @Test
    public void unpinnedFractionIsNeverWritten() {
        HorizontalSwipeSession other = new HorizontalSwipeSession();
        other.begin(PanelStyle.SLIDE);
        assertNull(other.slideFractionAfterEnd(SHADE_STATE));
    }

    @Test
    public void nothingChangesAfterTheSessionEnds() {
        session.restoreAndEnd(ACCESS);
        session.applyPage(qs, 5f, 0.5f, ACCESS);
        session.ensureDrawable(qs, ACCESS);
        session.settleAt(qs, 1f, ACCESS);
        session.restoreAndEnd(ACCESS);
        assertPage(qs, View.INVISIBLE, 0f, 0f);
    }

    @Test
    public void containersAreOnlyTouchedWhenTheyBlockDrawing() {
        Page ready = new Page(View.VISIBLE, 1f);
        Page hidden = new Page(View.INVISIBLE, 0.5f);
        session.ensureDrawable(ready, ACCESS);
        session.ensureDrawable(hidden, ACCESS);
        assertEquals(0, ready.writes);
        assertPage(hidden, View.VISIBLE, 1f, 0f);
        session.restoreAndEnd(ACCESS);
        assertPage(hidden, View.INVISIBLE, 0.5f, 0f);
    }

    @Test
    public void sharedViewsStayStillAndAreRestored() {
        Page carrier = new Page(View.VISIBLE, 1f);
        carrier.x = 40f;
        session.keepStationary(carrier, ACCESS);
        assertEquals(0f, carrier.x, 0f);
        session.restoreAndEnd(ACCESS);
        assertEquals(40f, carrier.x, 0f);
    }

    @Test
    public void startingAgainForgetsThePreviousSwipe() {
        session.restoreAndEnd(ACCESS);
        assertTrue(!session.isActive());
        session.begin(PanelStyle.SLIDE);
        assertFalse(session.isSlideFractionPinned());
        session.restoreAndEnd(ACCESS);
        assertPage(qs, View.INVISIBLE, 0f, 0f);
    }
}
