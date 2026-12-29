package com.samsung.music.qs.lagfix;

import android.content.BroadcastReceiver;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Trace;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import io.github.libxposed.api.XposedInterface;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Keeps Samsung's Quick Settings scene built while the shade stays open on Notifications.
 *
 * <p>Samsung computes {@code isPresenting = !collapsed && slideFraction < 1}. Settling on
 * Notifications writes 1, and every tile then drops its icon and recomposes; the next swipe decodes
 * and rebuilds all of them in one frame. Holding the fraction below 1 would avoid that, but the
 * fraction also drives media polling, the back gesture and shade touch handling. So only the
 * function computing {@code isPresenting} is overridden and the fraction keeps Samsung's value.
 *
 * <p>Samsung hides the Quick Settings view itself while Notifications is showing, so the held scene
 * has no touch targets or accessibility nodes. The media waveform is the one endless animation that
 * {@code isPresenting} would have stopped, so its frame loop is parked while hidden.
 */
final class QsSceneKeeper {
    private static final int STATUS_BAR_SHADE = 0;
    private static final long OPEN_DELAY_MS = 250;
    private static final long RETRY_MS = 120;
    private static final long GIVE_UP_MS = 8000;
    /** Long enough for Samsung's flows to observe the nudge; nothing visible depends on it. */
    private static final long NUDGE_MS = 64;
    /**
     * A distinct float that every consumer treats like 1. Samsung only evaluates isPresenting again
     * when one of its inputs changes.
     */
    private static final float NUDGED_HIDDEN = Math.nextUp(1.0f);

    private final SamsungMusicWavesHook module;
    private final HorizontalTransitionPanels panels;
    private final SceneRetention retention = new SceneRetention();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Method presenting;
    private final Method expansionChanged;
    private final Method intercept;
    private final Method waveFrame;
    private final Method measureAndLayout;
    private final Field eventFraction, eventExpanded, eventTracking;
    private final Field panelExpanded, currentState, composeRoot, composeAdapter;
    private final Field statusBarState;
    private final Field waveView;
    private final Class<?> composeOwnerType;

    private final Set<Choreographer.FrameCallback> parkedWaves =
            Collections.newSetFromMap(new WeakHashMap<>());
    private WeakReference<Object> helperRef = new WeakReference<>(null);
    private boolean disabled;
    private boolean systemCallbacksRegistered;

    private boolean waiting;
    private long waitingSince, lastDraw, lastTouch;
    private ViewTreeObserver observedTree;
    private final ViewTreeObserver.OnDrawListener drawListener =
            () -> lastDraw = SystemClock.uptimeMillis();
    private final Runnable prepareCheck = this::prepareWhenIdle;
    private final Runnable layoutAhead = this::layoutAhead;
    private final Runnable endNudge = this::endNudge;

    private QsSceneKeeper(SamsungMusicWavesHook module, ClassLoader loader,
            HorizontalTransitionPanels panels) throws ReflectiveOperationException {
        this.module = module;
        this.panels = panels;
        Class<?> combine = Class.forName("com.android.systemui.samsung.quicksetting.ui.panel."
                + "QuickSettingSceneViewModel$isPresenting$1", false, loader);
        presenting = HorizontalTransitionPanels.method(combine, "invoke",
                Object.class, Object.class, Object.class, Object.class);

        Class<?> helper = Class.forName("com.android.systemui.shade.SecPanelSplitHelper", false, loader);
        Class<?> event = Class.forName(
                "com.android.systemui.shade.ShadeExpansionChangeEvent", false, loader);
        expansionChanged = HorizontalTransitionPanels.method(helper, "onPanelExpansionChanged", event);
        intercept = HorizontalTransitionPanels.method(
                helper, "onIntercept", android.view.MotionEvent.class);
        eventFraction = typed(event, "fraction", float.class);
        eventExpanded = typed(event, "expanded", boolean.class);
        eventTracking = typed(event, "tracking", boolean.class);
        panelExpanded = typed(helper, "panelExpanded", boolean.class);
        currentState = typed(helper, "currentState", int.class);
        composeRoot = HorizontalTransitionPanels.field(helper, "composeRoot");
        composeAdapter = HorizontalTransitionPanels.field(helper, "composeAdapter");
        statusBarState = typed(Class.forName(
                "com.android.systemui.qs.animator.QsAnimatorState", false, loader), "state", int.class);

        // Required, not optional: without it a held scene would redraw at 120 Hz behind
        // Notifications whenever music is playing.
        Class<?> wave = Class.forName(
                "com.android.systemui.media.colorfulwave.WaveSeekbar$frameCallback$1", false, loader);
        if (!Choreographer.FrameCallback.class.isAssignableFrom(wave)) {
            throw new NoSuchMethodException("Unexpected media wave callback");
        }
        waveFrame = HorizontalTransitionPanels.method(wave, "doFrame", long.class);
        waveView = HorizontalTransitionPanels.field(wave, "this$0");
        if (!View.class.isAssignableFrom(waveView.getType())) {
            throw new NoSuchFieldException("Unexpected media wave view");
        }

        composeOwnerType = HorizontalTransitionPanels.optionalClass(
                "androidx.compose.ui.platform.AndroidComposeView", loader);
        measureAndLayout = composeOwnerType == null ? null : HorizontalTransitionPanels.optionalMethod(
                composeOwnerType, "measureAndLayout", boolean.class);
    }

    /** Returns null, leaving Samsung's behaviour unchanged, when this SystemUI does not match. */
    static QsSceneKeeper install(SamsungMusicWavesHook module, ClassLoader loader,
            HorizontalTransitionPanels panels, List<XposedInterface.HookHandle> handles) {
        int before = handles.size();
        try {
            QsSceneKeeper keeper = new QsSceneKeeper(module, loader, panels);
            handles.add(module.hook(keeper.presenting).setId("qs-scene-presenting")
                    .intercept(keeper::interceptPresenting));
            handles.add(module.hook(keeper.waveFrame).setId("qs-hidden-wave-pause")
                    .intercept(keeper::interceptWaveFrame));
            handles.add(module.hook(keeper.expansionChanged).setId("qs-scene-shade-expansion")
                    .intercept(keeper::interceptExpansion));
            handles.add(module.hook(keeper.intercept).setId("qs-scene-touch-guard")
                    .intercept(keeper::interceptTouch));
            module.note("Quick Settings scene keeper installed");
            return keeper;
        } catch (Throwable error) {
            while (handles.size() > before) handles.remove(handles.size() - 1).unhook();
            module.warn("Quick Settings scene keeper unavailable; the panel animation still works", error);
            return null;
        }
    }

    private Object interceptPresenting(XposedInterface.Chain chain) throws Throwable {
        if (retention.isHeld() && chain.getArg(0) instanceof Boolean collapsed
                && retention.holdsScene(collapsed)) {
            return Boolean.TRUE;
        }
        return chain.proceed();
    }

    /** Parks the waveform loop while its page is hidden. Its own code restarts or ends it later. */
    private Object interceptWaveFrame(XposedInterface.Chain chain) throws Throwable {
        if (!disabled && retention.isHeld()) {
            try {
                Object callback = chain.getThisObject();
                View view = (View) waveView.get(callback);
                if (view != null && !view.isShown()) {
                    parkedWaves.add((Choreographer.FrameCallback) callback);
                    return null;
                }
            } catch (ReflectiveOperationException | RuntimeException error) {
                shutDown(error);
            }
        }
        return chain.proceed();
    }

    private void resumeWaves() {
        if (parkedWaves.isEmpty()) return;
        Choreographer choreographer = Choreographer.getInstance();
        for (Choreographer.FrameCallback callback : parkedWaves) {
            // Samsung may have posted it again meanwhile; two loops must never run for one view.
            choreographer.removeFrameCallback(callback);
            choreographer.postFrameCallback(callback);
        }
        parkedWaves.clear();
    }

    private Object interceptTouch(XposedInterface.Chain chain) throws Throwable {
        if (waiting) lastTouch = SystemClock.uptimeMillis();
        return chain.proceed();
    }

    private Object interceptExpansion(XposedInterface.Chain chain) throws Throwable {
        Object result = chain.proceed();
        if (disabled) return result;
        try {
            Object event = chain.getArg(0);
            if (!eventExpanded.getBoolean(event)) {
                cancelPreparation();
                // Samsung evaluates isPresenting itself as the shade collapses; no nudge needed.
                retention.release();
                resumeWaves();
                return result;
            }
            Object helper = chain.getThisObject();
            if (retention.shouldPrepare(currentState.getInt(helper), true, unlocked(),
                    eventFraction.getFloat(event), eventTracking.getBoolean(event))) {
                schedulePreparation(helper);
            } else {
                cancelPreparation();
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            shutDown(error);
        }
        return result;
    }

    private boolean unlocked() throws IllegalAccessException {
        return statusBarState.getInt(null) == STATUS_BAR_SHADE;
    }

    void onSwipeStarted() {
        cancelPreparation();
        resumeWaves();
    }

    /** Must run before the settled slide fraction is written. */
    void onSettled(Object helper, int panelState) {
        if (disabled || helper == null) return;
        try {
            helperRef = new WeakReference<>(helper);
            retention.onSettled(panelState, panelExpanded.getBoolean(helper), unlocked());
            if (retention.isHeld()) handler.post(this::registerSystemCallbacks);
        } catch (ReflectiveOperationException | RuntimeException error) {
            shutDown(error);
        }
    }

    /** Returns the scene to Samsung's own rules while the shade may still be open. */
    void release() {
        cancelPreparation();
        if (retention.release()) nudge();
        resumeWaves();
    }

    void shutDown(Throwable error) {
        if (disabled) return;
        disabled = true;
        release();
        if (error != null) {
            module.warn("Quick Settings scene keeper disabled until SystemUI restarts", error);
        }
    }

    // --- First swipe after opening: build the scene once the open shade is idle. ---

    private void schedulePreparation(Object helper) {
        if (waiting) return;
        try {
            View root = (View) composeRoot.get(helper);
            if (root == null || !root.isAttachedToWindow()) return;
            helperRef = new WeakReference<>(helper);
            waiting = true;
            waitingSince = lastDraw = SystemClock.uptimeMillis();
            observedTree = root.getViewTreeObserver();
            observedTree.addOnDrawListener(drawListener);
            handler.postDelayed(prepareCheck, OPEN_DELAY_MS);
        } catch (ReflectiveOperationException | RuntimeException error) {
            shutDown(error);
        }
    }

    /** Rotating with the shade open drops the scene; rebuild it once the new layout is idle. */
    private void prepareAgain() {
        Object helper = helperRef.get();
        if (disabled || helper == null) return;
        try {
            if (SceneRetention.canHold(currentState.getInt(helper),
                    panelExpanded.getBoolean(helper), unlocked())) {
                schedulePreparation(helper);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            shutDown(error);
        }
    }

    private void cancelPreparation() {
        handler.removeCallbacks(layoutAhead);
        stopWaiting();
    }

    private void stopWaiting() {
        if (!waiting) return;
        waiting = false;
        handler.removeCallbacks(prepareCheck);
        ViewTreeObserver tree = observedTree;
        observedTree = null;
        if (tree != null && tree.isAlive()) tree.removeOnDrawListener(drawListener);
    }

    private void prepareWhenIdle() {
        if (!waiting || disabled) return;
        long now = SystemClock.uptimeMillis();
        if (now - waitingSince > GIVE_UP_MS) {
            stopWaiting();
            return;
        }
        if (!SceneRetention.isIdle(now, lastDraw, lastTouch, waitingSince)) {
            handler.postDelayed(prepareCheck, RETRY_MS);
            return;
        }
        stopWaiting();
        Object helper = helperRef.get();
        if (helper == null) return;
        try {
            if (!SceneRetention.canHold(currentState.getInt(helper),
                    panelExpanded.getBoolean(helper), unlocked())) {
                return;
            }
            Trace.beginSection("ShadeSwitch:prepareQs");
            try {
                retention.onPrepared();
                nudge();
            } finally {
                Trace.endSection();
            }
            // Measuring is a separate step so the two costs do not share one frame.
            handler.postDelayed(layoutAhead, 2 * NUDGE_MS);
            registerSystemCallbacks();
        } catch (ReflectiveOperationException | RuntimeException error) {
            shutDown(error);
        }
    }

    /** Compose only measures when drawn, and the hidden page is not; do it now, not on the swipe. */
    private void layoutAhead() {
        Object helper = helperRef.get();
        if (disabled || helper == null || measureAndLayout == null || !retention.isHeld()) return;
        Trace.beginSection("ShadeSwitch:layoutQs");
        try {
            layoutComposeOwners((View) composeRoot.get(helper), 0);
        } catch (ReflectiveOperationException | RuntimeException error) {
            shutDown(error);
        } finally {
            Trace.endSection();
        }
    }

    private void layoutComposeOwners(View view, int depth) throws ReflectiveOperationException {
        if (composeOwnerType.isInstance(view)) {
            measureAndLayout.invoke(view, false);
        } else if (view instanceof ViewGroup group && depth < 4) {
            for (int i = 0; i < group.getChildCount(); i++) {
                layoutComposeOwners(group.getChildAt(i), depth + 1);
            }
        }
    }

    /** Makes Samsung evaluate isPresenting again while the slide fraction already reads "hidden". */
    private void nudge() {
        Object helper = helperRef.get();
        if (helper == null) return;
        try {
            Object adapter = composeAdapter.get(helper);
            Float current = panels.readSlideFraction(adapter);
            if (current != null && current == HorizontalTransitionMath.COMPOSE_SLIDE_FRACTION_HIDDEN) {
                panels.writeSlideFraction(adapter, NUDGED_HIDDEN);
                handler.postDelayed(endNudge, NUDGE_MS);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            if (disabled) return;
            shutDown(error);
        }
    }

    private void endNudge() {
        Object helper = helperRef.get();
        if (helper == null) return;
        try {
            Object adapter = composeAdapter.get(helper);
            Float current = panels.readSlideFraction(adapter);
            if (current != null && current == NUDGED_HIDDEN) {
                panels.writeSlideFraction(
                        adapter, HorizontalTransitionMath.COMPOSE_SLIDE_FRACTION_HIDDEN);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            shutDown(error);
        }
    }

    private void registerSystemCallbacks() {
        Object helper = helperRef.get();
        if (systemCallbacksRegistered || disabled || helper == null) return;
        try {
            View root = (View) composeRoot.get(helper);
            if (root == null) return;
            systemCallbacksRegistered = true;
            Context context = root.getContext().getApplicationContext();
            // A protected system broadcast: no other app can send it.
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context receiverContext, Intent intent) {
                    release();
                }
            }, new IntentFilter(Intent.ACTION_SCREEN_OFF));
            context.registerComponentCallbacks(new ComponentCallbacks() {
                @Override
                public void onConfigurationChanged(Configuration configuration) {
                    release();
                    prepareAgain();
                }

                @Override
                public void onLowMemory() {
                    release();
                }
            });
        } catch (ReflectiveOperationException | RuntimeException error) {
            shutDown(error);
        }
    }

    private static Field typed(Class<?> owner, String name, Class<?> type)
            throws NoSuchFieldException {
        Field field = HorizontalTransitionPanels.field(owner, name);
        if (field.getType() != type) throw new NoSuchFieldException(name + " has another type");
        return field;
    }
}
