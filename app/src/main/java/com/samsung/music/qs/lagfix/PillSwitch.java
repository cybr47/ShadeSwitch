package com.samsung.music.qs.lagfix;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.animation.PathInterpolator;

/** Draws a Material 3 switch. {@link SwitchRow} owns the click, the state and accessibility. */
final class PillSwitch extends View {
    // Material 3 switch sizes, in dp.
    private static final float WIDTH = 52, HEIGHT = 32, STROKE = 2;
    private static final float THUMB_OFF = 16, THUMB_ON = 24, THUMB_PRESSED = 28;

    private final SettingsColors colors;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path check = new Path();
    private final ArgbEvaluator blend = new ArgbEvaluator();
    private float on;
    private float press;
    private ValueAnimator onAnimator, pressAnimator;

    PillSwitch(Context context, SettingsColors colors) {
        super(context);
        this.colors = colors;
        density = getResources().getDisplayMetrics().density;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setDuplicateParentStateEnabled(true);
    }

    void setOn(boolean value, boolean animate) {
        float target = value ? 1f : 0f;
        if (onAnimator != null) onAnimator.cancel();
        if (!animate || !isLaidOut()) {
            on = target;
            invalidate();
            return;
        }
        onAnimator = ValueAnimator.ofFloat(on, target).setDuration(350);
        // Material's expressive spatial curve: quick, with a slight overshoot of the thumb.
        onAnimator.setInterpolator(new PathInterpolator(0.42f, 1.4f, 0.21f, 0.95f));
        onAnimator.addUpdateListener(animator -> {
            on = (float) animator.getAnimatedValue();
            invalidate();
        });
        onAnimator.start();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        if (blend == null) return; // Called by the superclass constructor.
        float target = isPressed() ? 1f : 0f;
        if (pressAnimator != null) {
            if ((float) pressAnimator.getAnimatedValue() == target && press == target) return;
            pressAnimator.cancel();
        }
        if (press == target) return;
        pressAnimator = ValueAnimator.ofFloat(press, target).setDuration(150);
        pressAnimator.addUpdateListener(animator -> {
            press = (float) animator.getAnimatedValue();
            invalidate();
        });
        pressAnimator.start();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(Math.round(WIDTH * density), Math.round(HEIGHT * density));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth(), height = getHeight(), radius = height / 2;
        float shown = GlassFadeMath.clamp01(on);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color(colors.outline, colors.primary, shown));
        canvas.drawRoundRect(0, 0, width, height, radius, radius, paint);
        float inset = STROKE * density;
        paint.setColor(color(colors.surface, colors.primary, shown));
        canvas.drawRoundRect(inset, inset, width - inset, height - inset,
                radius - inset, radius - inset, paint);

        // The overshoot moves the thumb but must not push it over the edge of the track.
        float travel = Math.max(-0.05f, Math.min(1.05f, on));
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) travel = 1f - travel;
        float x = radius + (width - height) * travel;
        float size = THUMB_OFF + (THUMB_ON - THUMB_OFF) * shown;
        size += (THUMB_PRESSED - size) * press;
        paint.setColor(color(colors.outline, colors.onPrimary, shown));
        canvas.drawCircle(x, radius, size * density / 2, paint);

        if (shown > 0.4f) {
            float scale = (shown - 0.4f) / 0.6f * density;
            check.rewind();
            check.moveTo(x - 4.5f * scale, radius + 0.2f * scale);
            check.lineTo(x - 1.4f * scale, radius + 3.3f * scale);
            check.lineTo(x + 4.8f * scale, radius - 3.2f * scale);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f * scale);
            paint.setColor(colors.onPrimaryIcon);
            canvas.drawPath(check, paint);
        }
    }

    private int color(int from, int to, float amount) {
        return (int) blend.evaluate(amount, from, to);
    }
}
