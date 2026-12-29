package com.samsung.music.qs.lagfix;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.view.animation.PathInterpolator;
import android.widget.SeekBar;

/** A Material 3 slider with a few fixed stops. The handle follows the finger and settles on a stop. */
final class StopSlider extends View {
    interface Listener {
        /** The nearest stop changed while dragging; nothing is chosen yet. */
        void onPreview(int stop);
        void onChosen(int stop);
    }

    // Sizes in dp.
    private static final float HEIGHT = 48, TRACK = 16, HANDLE_WIDTH = 4, HANDLE_HEIGHT = 40;
    private static final float HANDLE_GAP = 6, DOT = 4;

    private final SettingsColors colors;
    private final CharSequence[] names;
    private final Listener listener;
    private final float density;
    private final int touchSlop;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int chosen;
    /** The stop closest to the handle. */
    private int nearest;
    /** Handle position, 0 at the first stop and 1 at the last. */
    private float position;
    private float downX;
    private boolean dragging;
    private ValueAnimator settle;

    StopSlider(Context context, SettingsColors colors, CharSequence label, CharSequence[] names,
            Listener listener) {
        super(context);
        this.colors = colors;
        this.names = names;
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setContentDescription(label);
        setStateDescription(names[0]);
        setFocusable(true);
    }

    /** Shows a confirmed value. Does not call the listener. */
    void setChosen(int stop, boolean animate) {
        chosen = stop;
        nearest = stop;
        setStateDescription(names[stop]);
        moveTo(stopPosition(stop, names.length), animate);
    }

    static float stopPosition(int stop, int count) {
        return stop / (float) (count - 1);
    }

    static int nearestStop(float position, int count) {
        return Math.round(GlassFadeMath.clamp01(position) * (count - 1));
    }

    private void moveTo(float target, boolean animate) {
        if (settle != null) settle.cancel();
        if (!animate || !isLaidOut() || position == target) {
            position = target;
            invalidate();
            return;
        }
        settle = ValueAnimator.ofFloat(position, target).setDuration(250);
        settle.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        settle.addUpdateListener(animator -> {
            position = (float) animator.getAnimatedValue();
            invalidate();
        });
        settle.start();
    }

    private void choose(int stop) {
        boolean changed = stop != chosen;
        preview(stop);
        setChosen(stop, true);
        if (changed) {
            sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);
            listener.onChosen(stop);
        }
    }

    private void preview(int stop) {
        if (stop == nearest) return;
        nearest = stop;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        listener.onPreview(stop);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = event.getX();
                dragging = false;
                setPressed(true);
            }
            case MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    // Until this is clearly sideways the page may still scroll.
                    if (Math.abs(event.getX() - downX) < touchSlop) return true;
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                float target = positionAt(event.getX());
                moveTo(target, false);
                preview(nearestStop(target, names.length));
            }
            case MotionEvent.ACTION_UP -> {
                setPressed(false);
                dragging = false;
                performClick();
                choose(nearestStop(positionAt(event.getX()), names.length));
            }
            case MotionEvent.ACTION_CANCEL -> {
                setPressed(false);
                dragging = false;
                preview(chosen);
                setChosen(chosen, true);
            }
            default -> { }
        }
        return true;
    }

    @Override
    public boolean performClick() {
        // Choosing is handled where the touch position is known.
        return super.performClick();
    }

    private boolean step(int by) {
        int stop = chosen + by;
        if (!isEnabled() || stop < 0 || stop >= names.length) return false;
        choose(stop);
        return true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        int right = isRtl() ? -1 : 1;
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && step(right)) return true;
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && step(-right)) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(SeekBar.class.getName());
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0, names.length - 1, chosen));
        if (!isEnabled()) return;
        info.addAction(AccessibilityAction.ACTION_SET_PROGRESS);
        if (chosen < names.length - 1) info.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD);
        if (chosen > 0) info.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) return step(1);
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return step(-1);
        if (action == AccessibilityAction.ACTION_SET_PROGRESS.getId() && arguments != null) {
            return step(Math.round(arguments.getFloat(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, chosen)) - chosen);
        }
        return super.performAccessibilityAction(action, arguments);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : SwitchRow.DISABLED_ALPHA);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), widthSpec),
                Math.round(HEIGHT * density));
    }

    private boolean isRtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    /** Distance from the edge to the first stop, so its dot sits inside the rounded track end. */
    private float inset() {
        return TRACK / 2 * density;
    }

    private float positionAt(float x) {
        float value = GlassFadeMath.clamp01((x - inset()) / (getWidth() - 2 * inset()));
        return isRtl() ? 1f - value : value;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth(), middle = getHeight() / 2f, half = TRACK / 2 * density;
        if (isRtl()) canvas.scale(-1f, 1f, width / 2, 0);
        float handle = inset() + (width - 2 * inset()) * position;
        float gap = (HANDLE_GAP + HANDLE_WIDTH / 2) * density;

        drawTrack(canvas, 0, handle - gap, middle, half, colors.primary, half, 2 * density);
        drawTrack(canvas, handle + gap, width, middle, half, colors.surface, 2 * density, half);
        for (int i = 0; i < names.length; i++) {
            float x = inset() + (width - 2 * inset()) * stopPosition(i, names.length);
            if (Math.abs(x - handle) < gap + DOT * density / 2) continue;
            paint.setColor(x < handle ? colors.onPrimary : colors.primary);
            canvas.drawCircle(x, middle, DOT / 2 * density, paint);
        }

        float handleWidth = (isPressed() ? HANDLE_WIDTH / 2 : HANDLE_WIDTH) * density;
        float handleHalf = HANDLE_HEIGHT / 2 * density;
        paint.setColor(colors.primary);
        canvas.drawRoundRect(handle - handleWidth / 2, middle - handleHalf,
                handle + handleWidth / 2, middle + handleHalf, handleWidth / 2, handleWidth / 2, paint);
    }

    /** One side of the track: round at the outer end, nearly square next to the handle. */
    private void drawTrack(Canvas canvas, float left, float right, float middle, float half, int color,
            float leftRadius, float rightRadius) {
        if (right <= left) return;
        paint.setColor(color);
        float leftR = Math.min(leftRadius, (right - left) / 2);
        float rightR = Math.min(rightRadius, (right - left) / 2);
        float split = (left + right) / 2;
        canvas.save();
        canvas.clipRect(left, middle - half, split, middle + half);
        canvas.drawRoundRect(left, middle - half, right, middle + half, leftR, leftR, paint);
        canvas.restore();
        canvas.save();
        canvas.clipRect(split, middle - half, right, middle + half);
        canvas.drawRoundRect(left, middle - half, right, middle + half, rightR, rightR, paint);
        canvas.restore();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }
}
