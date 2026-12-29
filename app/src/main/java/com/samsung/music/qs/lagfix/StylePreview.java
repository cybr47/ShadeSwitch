package com.samsung.music.qs.lagfix;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

/**
 * A miniature panel looping between Notifications and Quick Settings, drawn with the same
 * {@link PanelStyle} the shade uses. It only runs while visible, enabled and with system animations on.
 */
final class StylePreview extends View {
    private static final long LOOP_MS = 4200;
    private static final float MOVE = 0.2f;
    /** Styles move by real panel pixels, so draw as if on a phone-sized panel and scale down. */
    private static final float PANEL_WIDTH = 1080f;
    /** A still that shows the movement when nothing is animating. */
    private static final float STILL = 0.3f;

    private final SettingsColors colors;
    private PanelStyle style = PanelStyle.SLIDE;
    private final PanelStyle.Frame frame = new PanelStyle.Frame();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path screen = new Path();
    private final PathInterpolator ease = new PathInterpolator(0.3f, 0f, 0.1f, 1f);
    private final float density;
    private ValueAnimator loop;
    private boolean visible;
    private float shown = STILL;

    StylePreview(Context context, SettingsColors colors) {
        super(context);
        this.colors = colors;
        density = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setStyle(PanelStyle value) {
        if (style == value) return;
        style = value;
        invalidate();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : SwitchRow.DISABLED_ALPHA);
        updateLoop();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        visible = isVisible;
        updateLoop();
    }

    private void updateLoop() {
        boolean run = visible && isEnabled() && ValueAnimator.areAnimatorsEnabled();
        if (run == (loop != null)) return;
        if (!run) {
            loop.cancel();
            loop = null;
            show(STILL);
            return;
        }
        loop = ValueAnimator.ofFloat(0f, 1f).setDuration(LOOP_MS);
        loop.setInterpolator(new LinearInterpolator());
        loop.setRepeatCount(ValueAnimator.INFINITE);
        loop.addUpdateListener(animator -> show(shownAt((float) animator.getAnimatedValue(), ease)));
        loop.start();
    }

    /** Rests on Notifications, moves to Quick Settings, rests there, and moves back. */
    static float shownAt(float time, android.animation.TimeInterpolator ease) {
        float forward = (time - (0.5f - MOVE)) / MOVE;
        float back = (time - (1f - MOVE)) / MOVE;
        if (back > 0f) return 1f - ease.getInterpolation(Math.min(back, 1f));
        if (forward <= 0f) return 0f;
        return ease.getInterpolation(Math.min(forward, 1f));
    }

    private void show(float value) {
        if (shown == value) return; // Resting: nothing to redraw.
        shown = value;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        screen.reset();
        screen.addRoundRect(0, 0, width, height, 20 * density, 20 * density, Path.Direction.CW);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.clipPath(screen);
        canvas.drawColor(colors.surface);
        style.draw(shown, PANEL_WIDTH, false, frame);
        float scale = getWidth() / PANEL_WIDTH;
        drawNotifications(canvas, frame.notificationsX * scale, frame.notificationsAlpha);
        drawQuickSettings(canvas, frame.qsX * scale, frame.qsAlpha);
        canvas.restore();
    }

    private void setColor(float alpha) {
        paint.setColor(colors.primary);
        paint.setAlpha(Math.round(255 * alpha));
    }

    private void drawNotifications(Canvas canvas, float x, float alpha) {
        if (alpha <= 0f) return;
        setColor(alpha);
        float pad = 16 * density, gap = 8 * density, radius = 9 * density;
        float height = (getHeight() - 2 * pad - 2 * gap) / 3;
        for (int i = 0; i < 3; i++) {
            float top = pad + i * (height + gap);
            canvas.drawRoundRect(x + pad, top, x + getWidth() - pad, top + height, radius, radius, paint);
        }
    }

    private void drawQuickSettings(Canvas canvas, float x, float alpha) {
        if (alpha <= 0f) return;
        setColor(alpha);
        float pad = 16 * density, gap = 10 * density;
        float cellWidth = (getWidth() - 2 * pad - 2 * gap) / 3;
        float cellHeight = (getHeight() - 2 * pad - 2 * gap) / 3;
        float radius = Math.min(cellWidth, cellHeight) / 2;
        for (int row = 0; row < 2; row++) {
            for (int column = 0; column < 3; column++) {
                canvas.drawCircle(x + pad + cellWidth / 2 + column * (cellWidth + gap),
                        pad + cellHeight / 2 + row * (cellHeight + gap), radius, paint);
            }
        }
        float top = pad + 2 * (cellHeight + gap) + cellHeight * 0.15f;
        canvas.drawRoundRect(x + pad, top, x + getWidth() - pad, top + cellHeight * 0.7f,
                radius, radius, paint);
    }
}
