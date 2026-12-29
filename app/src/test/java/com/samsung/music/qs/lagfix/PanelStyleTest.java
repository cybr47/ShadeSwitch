package com.samsung.music.qs.lagfix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class PanelStyleTest {
    private static final float WIDTH = 1080f;
    private static final int STEPS = 200;

    private static PanelStyle.Frame at(PanelStyle style, float shown, boolean reversed) {
        PanelStyle.Frame frame = new PanelStyle.Frame();
        style.draw(shown, WIDTH, reversed, frame);
        return frame;
    }

    @Test
    public void slideKeepsItsMovementAndFadeCurve() {
        PanelStyle.Frame frame = at(PanelStyle.SLIDE, 0.25f, false);
        assertEquals(810f, frame.qsX, 1e-3f);
        assertEquals(-270f, frame.notificationsX, 1e-3f);
        assertEquals(0.375f, frame.qsAlpha, 1e-6f);
        assertEquals(1f, frame.notificationsAlpha, 0f);
    }

    @Test
    public void slidePagesStayEdgeToEdge() {
        for (int i = 0; i <= STEPS; i++) {
            float shown = i / (float) STEPS;
            assertEquals(WIDTH, at(PanelStyle.SLIDE, shown, false).qsX
                    - at(PanelStyle.SLIDE, shown, false).notificationsX, 1e-3f);
        }
    }

    @Test
    public void bothStylesRestExactlyOnEachPanel() {
        for (PanelStyle style : new PanelStyle[]{PanelStyle.SLIDE, PanelStyle.ONE_UI}) {
            PanelStyle.Frame notifications = at(style, 0f, false);
            assertEquals(0f, notifications.notificationsX, 0f);
            assertEquals(1f, notifications.notificationsAlpha, 0f);
            assertEquals(0f, notifications.qsAlpha, 0f);
            PanelStyle.Frame qs = at(style, 1f, false);
            assertEquals(0f, qs.qsX, 0f);
            assertEquals(1f, qs.qsAlpha, 0f);
            assertEquals(0f, qs.notificationsAlpha, 0f);
        }
    }

    @Test
    public void reversedOrderMirrorsMovementOnly() {
        for (PanelStyle style : new PanelStyle[]{PanelStyle.SLIDE, PanelStyle.ONE_UI}) {
            for (float shown : new float[]{0.1f, 0.5f, 0.8f}) {
                PanelStyle.Frame normal = at(style, shown, false);
                PanelStyle.Frame reversed = at(style, shown, true);
                assertEquals(-normal.qsX, reversed.qsX, 0f);
                assertEquals(-normal.notificationsX, reversed.notificationsX, 0f);
                assertEquals(normal.qsAlpha, reversed.qsAlpha, 0f);
                assertEquals(normal.notificationsAlpha, reversed.notificationsAlpha, 0f);
            }
        }
    }

    @Test
    public void oneUiNeverShowsTwoReadablePagesOrNone() {
        for (int i = 0; i <= STEPS; i++) {
            PanelStyle.Frame frame = at(PanelStyle.ONE_UI, i / (float) STEPS, false);
            assertTrue(Math.min(frame.qsAlpha, frame.notificationsAlpha) <= 0.21f);
            assertTrue(Math.max(frame.qsAlpha, frame.notificationsAlpha) >= 0.19f);
            if (frame.qsAlpha >= 0.5f) assertEquals(0f, frame.notificationsAlpha, 0f);
            if (frame.notificationsAlpha >= 0.5f) assertEquals(0f, frame.qsAlpha, 0f);
        }
    }

    @Test
    public void oneUiMovesSamsungsShortDistanceSmoothly() {
        assertEquals(300f, at(PanelStyle.ONE_UI, 0f, false).qsX, 0f);
        assertEquals(-300f, at(PanelStyle.ONE_UI, 1f, false).notificationsX, 0f);
        assertEquals(150f, OneUiFadeMath.travel(500f), 1e-3f);
        PanelStyle.Frame before = at(PanelStyle.ONE_UI, 0f, false);
        for (int i = 1; i <= STEPS; i++) {
            PanelStyle.Frame frame = at(PanelStyle.ONE_UI, i / (float) STEPS, false);
            assertTrue(frame.qsX <= before.qsX && frame.notificationsX <= before.notificationsX);
            assertTrue(frame.qsAlpha >= before.qsAlpha);
            assertTrue(frame.notificationsAlpha <= before.notificationsAlpha);
            assertTrue(before.qsX - frame.qsX < 4f);
            assertTrue(frame.qsAlpha - before.qsAlpha < 0.02f);
            before = frame;
        }
    }
}
