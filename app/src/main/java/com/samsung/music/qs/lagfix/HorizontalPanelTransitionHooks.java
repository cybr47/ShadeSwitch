package com.samsung.music.qs.lagfix;

import android.os.Looper;
import android.os.SystemClock;
import android.os.Trace;
import android.view.View;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import io.github.libxposed.api.XposedInterface;

/**
 * Runs one shared swipe session for horizontal panel switching and draws it in place of Samsung's
 * own transforms. Samsung keeps gesture progress, the release decision, timing and panel state.
 */
final class HorizontalPanelTransitionHooks {
    private static final long SAME_FRAME_MS = 16;

    private final SamsungMusicWavesHook module;
    private final HorizontalTransitionPanels panels;
    private final Supplier<PanelStyle> style;
    private final WeakHashMap<Object, HorizontalSwipeSession> sessions = new WeakHashMap<>();
    private final WeakHashMap<Object, HorizontalSwipeSession> adapterSessions = new WeakHashMap<>();
    private int activeSessionCount;
    private boolean failed;
    /** Null when scene retention is unavailable on this SystemUI. */
    private QsSceneKeeper sceneKeeper;
    /** The settle that just ran, so Samsung's immediate repeat of it can be skipped. */
    private Object settledAnimator;
    private int settledState;
    private long settledAt;
    private final TransitionConstraintGate constraintGate = new TransitionConstraintGate();
    private int redundantConstraintCalls;
    private int reportedConstraintSessions;
    private final AnimatorFanoutGate fanoutGate = new AnimatorFanoutGate();
    private int redundantManagerFanouts;
    private int reportedManagerSessions;

    private HorizontalPanelTransitionHooks(SamsungMusicWavesHook module, ClassLoader loader,
            Supplier<PanelStyle> style) throws ReflectiveOperationException {
        this.module = module;
        this.style = style;
        this.panels = new HorizontalTransitionPanels(loader);
    }

    /** @param style read once at the start of each swipe, so a swipe never changes style midway */
    static void install(SamsungMusicWavesHook module, ClassLoader loader, Supplier<PanelStyle> style) {
        List<XposedInterface.HookHandle> handles = new ArrayList<>();
        try {
            HorizontalPanelTransitionHooks hooks = new HorizontalPanelTransitionHooks(module, loader, style);
            handles.add(module.hook(hooks.panels.slide)
                    .setId("horizontal-panel-slide")
                    .intercept(hooks::interceptSlide));
            handles.add(module.hook(hooks.panels.onTransitionStateChanged)
                    .setId("horizontal-panel-state")
                    .intercept(hooks::interceptStateChanged));
            handles.add(module.hook(hooks.panels.clearAnimationState)
                    .setId("horizontal-panel-clear")
                    .intercept(hooks::interceptClearAnimationState));
            if (hooks.panels.onPanelClosed != null) {
                handles.add(module.hook(hooks.panels.onPanelClosed)
                        .setId("horizontal-panel-closed")
                        .intercept(hooks::interceptClearAnimationState));
            }
            handles.add(module.hook(hooks.panels.setSlideFraction)
                    .setId("horizontal-compose-slide-fraction")
                    .intercept(hooks::interceptSetSlideFraction));
            if (hooks.panels.setBlurAlphaFromParent != null) {
                handles.add(module.hook(hooks.panels.setBlurAlphaFromParent)
                        .setId("horizontal-notif-blur-alpha")
                        .intercept(hooks::interceptSetBlurAlphaFromParent));
            }
            hooks.sceneKeeper = QsSceneKeeper.install(module, loader, hooks.panels, handles);
            SwipeWindowOffsetHooks.install(module, loader, hooks::isQsPageDisplaced, handles);
            // Optional, firmware-specific optimization: a Samsung listener
            // posts a full ConstraintSet.clone/applyTo on EVERY fraction update
            // even though updateConstraints$1 does not consume the fraction.
            // Failure to resolve it must never disable the working fade hooks.
            try {
                Class<?> listenerType = Class.forName(
                        "com.android.systemui.shade.SecNotificationsQSContainerController"
                        + "$panelTransitionStateListener$1", false, loader);
                Class<?> eventType = Class.forName(
                        "com.android.systemui.shade.PanelTransitionStateChangeEvent",
                        false, loader);
                Method listenerCallback = listenerType.getDeclaredMethod(
                        "onPanelTransitionStateChanged", eventType);
                listenerCallback.setAccessible(true);
                handles.add(module.hook(listenerCallback)
                        .setId("coalesce-native-container-constraint-rebuild")
                        .intercept(hooks::interceptContainerConstraintEvent));
                module.note("Native transition constraint coalescer installed"
                        + " (retain first/final/layout updates)");
            } catch (Throwable optionalError) {
                module.warn("Native constraint coalescer unavailable;"
                        + " the panel animation still works", optionalError);
            }
            // Second optional optimization from Samsung's actual DEX:
            // SecQSImplAnimatorManager allocates a Consumer + Java Stream and
            // fans out every duplicate state-2 drag notification to seven
            // animators. The per-frame panel position is handled by slide(),
            // and the children consume only state/enabled, not drag fraction.
            // Keep the initial event, enabled changes and every final state.
            try {
                Class<?> managerType = Class.forName(
                        "com.android.systemui.qs.animator.SecQSImplAnimatorManager",
                        false, loader);
                Class<?> eventType = Class.forName(
                        "com.android.systemui.shade.PanelTransitionStateChangeEvent",
                        false, loader);
                Method stateCallback = managerType.getDeclaredMethod(
                        "onPanelTransitionStateChanged", eventType);
                stateCallback.setAccessible(true);
                handles.add(module.hook(stateCallback)
                        .setId("coalesce-native-qs-animator-fanout")
                        .intercept(hooks::interceptAnimatorFanout));
                module.note("Native QS animator fan-out coalescer installed"
                        + " (retain first/enabled/final events)");
            } catch (Throwable optionalError) {
                module.warn("QS animator fan-out optimization unavailable;"
                        + " the panel animation still works", optionalError);
            }
            module.note("Horizontal panel animation hooks installed"
                    + " (direct progress, no bounce or extra frame loop)");
        } catch (Throwable error) {
            for (int i = handles.size() - 1; i >= 0; i--) {
                handles.get(i).unhook();
            }
            module.warn("Horizontal panel transition hooks NOT installed; stock Samsung transitions are unchanged", error);
        }
    }

    private Object interceptSlide(XposedInterface.Chain chain) throws Throwable {
        Object animator = chain.getThisObject();
        if (failed || animator == null || !mainThread()) {
            return chain.proceed();
        }
        try {
            String direction = panels.directionName(chain.getArg(2));
            float fraction = ((Number) chain.getArg(0)).floatValue();
            float overSlideX = ((Number) chain.getArg(1)).floatValue();
            int state = panels.getTransitionState(animator);
            HorizontalSwipeSession session = sessions.get(animator);

            if (direction == null || overSlideX != 0.0f
                    || state != HorizontalTransitionMath.TRANSITION_STATE
                    || !panels.isSplitEnabled(animator) || panels.isThereNoView(animator)) {
                if (session != null) endSession(animator, session, state, true);
                return isRepeatOfSettle(animator, direction, overSlideX, state)
                        ? null : chain.proceed();
            }

            if (session == null) {
                session = beginSession(animator);
                if (session == null) return chain.proceed();
            }
            float width = panels.resolvePanelWidth(session);
            if (width <= 0.0f) {
                // Nothing to draw against. End the session too, or later events stay suppressed.
                endSession(animator, session, state, true);
                return chain.proceed();
            }
            Trace.beginSection("ShadeSwitch:frame");
            try {
                boolean toQs = HorizontalTransitionMath.isTransitionToQs(
                        ((Number) chain.getArg(3)).intValue(), direction, session.reversed);
                applyFrame(session, HorizontalTransitionMath.qsShownFraction(fraction, toQs), width);
            } finally {
                Trace.endSection();
            }
            return null;
        } catch (ReflectiveOperationException | RuntimeException error) {
            fail(error);
            return chain.proceed();
        }
    }

    /** Resolves everything the swipe needs once. Returns null when Samsung should draw it instead. */
    private HorizontalSwipeSession beginSession(Object animator) throws ReflectiveOperationException {
        Trace.beginSection("ShadeSwitch:start");
        try {
            HorizontalSwipeSession session = new HorizontalSwipeSession();
            panels.bindSession(animator, session);
            if (session.qsRootView == null || session.shadeRootView == null
                    || panels.resolvePanelWidth(session) <= 0.0f) {
                return null;
            }
            session.begin(style.get());
            sessions.put(animator, session);
            if (session.composeAdapter != null) adapterSessions.put(session.composeAdapter, session);
            if (activeSessionCount++ == 0) {
                constraintGate.start();
                redundantConstraintCalls = 0;
                fanoutGate.reset();
                redundantManagerFanouts = 0;
            }
            if (sceneKeeper != null) sceneKeeper.onSwipeStarted();
            pinSlideFraction(session);
            panels.prepareDrawables(session);
            return session;
        } finally {
            Trace.endSection();
        }
    }

    private void applyFrame(HorizontalSwipeSession session, float qsShown, float width) {
        PanelStyle.Frame frame = session.frame;
        session.style.draw(qsShown, width, session.reversed, frame);
        session.frames++;
        session.applyPage(session.qsRootView, frame.qsX, frame.qsAlpha, panels);
        float alpha = frame.notificationsAlpha;
        session.applyPage(session.shadeRootView, frame.notificationsX, alpha, panels);
        // The clock, date and header buttons belong to the Notifications page.
        session.applyPage(session.buttonView, frame.headerX, alpha, panels);
        session.applyPage(session.clockDateView, frame.headerX, alpha, panels);
        session.keepStationary(session.headerView, panels);
        session.keepStationary(session.plmnView, panels);
        session.keepStationary(session.qsButtonsContainer, panels);
    }

    /**
     * True once a swipe has drawn enough for Quick Settings to be measured, while the page is away
     * from its resting place.
     */
    private boolean isQsPageDisplaced() {
        if (failed || activeSessionCount <= 0 || !mainThread()) return false;
        for (HorizontalSwipeSession session : sessions.values()) {
            if (session.isActive() && session.frames > 3 && session.frame.qsX != 0.0f) return true;
        }
        return false;
    }

    /**
     * Samsung finishes a swipe twice in one call stack: the state change settles the views, then
     * {@code slide()} writes the same fraction and clears the same views again. Skip only that repeat.
     */
    private boolean isRepeatOfSettle(Object animator, String direction, float overSlideX, int state)
            throws ReflectiveOperationException {
        Object settled = settledAnimator;
        settledAnimator = null;
        return settled == animator && direction != null && overSlideX == 0.0f && state == settledState
                && SystemClock.uptimeMillis() - settledAt <= SAME_FRAME_MS
                && panels.isKnownFullPanel(animator);
    }

    /**
     * Samsung's container listener posts a new Runnable which clones and
     * reapplies its entire ConstraintSet on every transient fraction update.
     * That underlying routine never reads draggedFraction or the event;
     * only the first notification per horizontal session is needed.
     *
     * This hook does NOT modify the native event, its StateFlow, other
     * listeners, normal layout callbacks or completion-state dispatch.
     */
    private Object interceptContainerConstraintEvent(XposedInterface.Chain chain)
            throws Throwable {
        if (failed || !mainThread() || activeSessionCount <= 0) {
            return chain.proceed();
        }
        try {
            int state = panels.getEventState(chain.getArg(0));
            if (!constraintGate.shouldDispatch(state, true)) {
                redundantConstraintCalls++;
                return null;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // A changed SystemUI event contract must never suppress layout.
        }
        return chain.proceed();
    }

    /**
     * Do not run the native QS animator-manager's Stream.filter().forEach()
     * pipeline for repeated identical transient-state events. Keep every
     * callback outside a currently active ShadeSwitch horizontal gesture;
     * always forward the initial transient state, enabled changes and final
     * QS/SHADE/COMBINED states. Native slide() still receives every fraction.
     *
     * Fail open if this specific Samsung event contract does not match.
     */
    private Object interceptAnimatorFanout(XposedInterface.Chain chain)
            throws Throwable {
        if (failed || !mainThread() || activeSessionCount <= 0) {
            return chain.proceed();
        }
        try {
            Object event = chain.getArg(0);
            int state = panels.getEventState(event);
            boolean splitEnabled = panels.isEventSplitEnabled(event);
            if (!fanoutGate.shouldForward(state, splitEnabled, true)) {
                redundantManagerFanouts++;
                return null;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Always preserve the native manager's behavior on unexpected ROMs.
        }
        return chain.proceed();
    }

    /** Keeps the Quick Settings scene drawn in place while a swipe moves its outer view. */
    private Object interceptSetSlideFraction(XposedInterface.Chain chain) throws Throwable {
        if (!failed && activeSessionCount > 0 && mainThread()) {
            HorizontalSwipeSession session = adapterSessions.get(chain.getThisObject());
            if (session != null && session.isActive() && session.isSlideFractionPinned()
                    && ((Number) chain.getArg(0)).floatValue()
                            != HorizontalTransitionMath.COMPOSE_SLIDE_FRACTION_VISIBLE) {
                return null;
            }
        }
        return chain.proceed();
    }

    private Object interceptSetBlurAlphaFromParent(XposedInterface.Chain chain) throws Throwable {
        if (failed || !mainThread() || activeSessionCount <= 0) {
            return chain.proceed();
        }
        Object viewObj = chain.getThisObject();
        if (!(viewObj instanceof View rowView)) {
            return chain.proceed();
        }
        float parentAlpha = HorizontalTransitionMath.clamp01(((Number) chain.getArg(0)).floatValue());
        float rowAlpha = rowView.getAlpha();
        boolean drawingAppear = panels.isDrawingAppearAnimation(viewObj);
        float contentAlpha = drawingAppear ? panels.getNotificationContentAlpha(viewObj) : 1.0f;
        float effective = HorizontalTransitionMath.effectiveNotificationBlurAlpha(
                parentAlpha, rowAlpha, drawingAppear, contentAlpha);
        if (Math.abs(parentAlpha - effective) <= 0.0005f) {
            return chain.proceed();
        }
        try {
            return chain.proceed(new Object[]{effective});
        } finally {
            // Keep mBlurAlphaFromParent at the unmultiplied parentAlpha so subsequent calls to
            // ActivatableNotificationView.setAlpha(rowAlpha) -> setBlurAlphaFromParent(mBlurAlphaFromParent)
            // never multiply rowAlpha a second time.
            panels.restoreRawBlurAlphaFromParent(viewObj, parentAlpha);
        }
    }

    private Object interceptStateChanged(XposedInterface.Chain chain) throws Throwable {
        Object animator = chain.getThisObject();
        HorizontalSwipeSession session = failed || animator == null || !mainThread()
                ? null : sessions.get(animator);
        if (session == null) {
            // No horizontal swipe: leave ordinary shade and lockscreen transitions untouched.
            return chain.proceed();
        }

        int state;
        boolean settled;
        boolean cancelled;
        try {
            Object event = chain.getArg(0);
            state = panels.getEventState(event);
            boolean enabled = panels.isEventSplitEnabled(event);
            if (state == HorizontalTransitionMath.TRANSITION_STATE && enabled) {
                // Sent on every drag frame. Samsung would toggle button and clock visibility and
                // could clear the animation before the panel has settled.
                return null;
            }
            settled = enabled && (state == HorizontalTransitionMath.QS_STATE
                    || state == HorizontalTransitionMath.SHADE_STATE);
            // Back at the starting page the fraction is 0, and Samsung then skips clearing.
            cancelled = panels.getEventFraction(event) < 1.0f;
        } catch (ReflectiveOperationException | RuntimeException error) {
            fail(error);
            return chain.proceed();
        }

        Trace.beginSection("ShadeSwitch:settle");
        try {
            try {
                if (sceneKeeper != null) {
                    if (settled) sceneKeeper.onSettled(session.splitHelper, state);
                    else sceneKeeper.release();
                }
                if (settled) settlePages(session, state);
                endSession(animator, session, state, !settled);
            } catch (ReflectiveOperationException | RuntimeException error) {
                fail(error);
            }
            Object result = chain.proceed();
            if (settled && !failed) {
                try {
                    if (cancelled && !panels.isUserChanged(animator)) {
                        panels.invokeClearAnimationState(animator);
                    }
                    panels.writeSlideFraction(session.composeAdapter,
                            HorizontalTransitionMath.settledSlideFraction(state));
                    settledAnimator = animator;
                    settledState = state;
                    settledAt = SystemClock.uptimeMillis();
                } catch (ReflectiveOperationException | RuntimeException error) {
                    fail(error);
                }
            }
            return result;
        } finally {
            Trace.endSection();
        }
    }

    /** The opacities Samsung's clearAnimationState() sets for each settled panel. */
    private void settlePages(HorizontalSwipeSession session, int state) {
        float shade = state == HorizontalTransitionMath.SHADE_STATE ? 1.0f : 0.0f;
        session.settleAt(session.qsRootView, 1.0f - shade, panels);
        session.settleAt(session.shadeRootView, shade, panels);
        session.settleAt(session.buttonView, 1.0f, panels);
        session.settleAt(session.clockDateView, shade, panels);
    }

    /** Samsung clears its panel animation, for example because the shade is closing. */
    private Object interceptClearAnimationState(XposedInterface.Chain chain) throws Throwable {
        Object animator = chain.getThisObject();
        HorizontalSwipeSession session = failed || animator == null || !mainThread()
                ? null : sessions.get(animator);
        if (session != null) {
            try {
                endSession(animator, session, panels.getTransitionState(animator), true);
            } catch (ReflectiveOperationException | RuntimeException error) {
                fail(error);
            }
        }
        return chain.proceed();
    }

    private void pinSlideFraction(HorizontalSwipeSession session) throws ReflectiveOperationException {
        if (session.composeAdapter == null) return;
        Float prior = panels.readSlideFraction(session);
        panels.writeSlideFraction(session.composeAdapter,
                HorizontalTransitionMath.COMPOSE_SLIDE_FRACTION_VISIBLE);
        session.markSlideFractionPinned(prior);
    }

    /** Restores the touched views. Safe to call for a session that has already ended. */
    private void endSession(Object animator, HorizontalSwipeSession session, int state,
            boolean restoreSlideFraction) throws ReflectiveOperationException {
        if (!session.isActive()) return;
        Float fraction = restoreSlideFraction ? session.slideFractionAfterEnd(state) : null;
        sessions.remove(animator);
        if (session.composeAdapter != null) adapterSessions.remove(session.composeAdapter);
        if (--activeSessionCount == 0) reportCoalescing();
        session.restoreAndEnd(panels);
        if (fraction != null) panels.writeSlideFraction(session.composeAdapter, fraction);
    }

    private void reportCoalescing() {
        if (redundantConstraintCalls > 0 && reportedConstraintSessions < 3) {
            reportedConstraintSessions++;
            module.note("Native constraint coalescer: skipped " + redundantConstraintCalls
                    + " redundant rebuild requests during horizontal gesture");
        }
        if (redundantManagerFanouts > 0 && reportedManagerSessions < 3) {
            reportedManagerSessions++;
            module.note("Native QS animator fan-out coalescer: skipped " + redundantManagerFanouts
                    + " redundant transient state notifications");
        }
    }

    private void fail(Throwable error) {
        if (failed) return;
        failed = true;
        activeSessionCount = 0;
        for (HorizontalSwipeSession session : new ArrayList<>(sessions.values())) {
            Float fraction = session.slideFractionAfterEnd(HorizontalTransitionMath.TRANSITION_STATE);
            try {
                session.restoreAndEnd(panels);
            } catch (Throwable ignored) {
                // Keep going: the fraction below matters even if a view could not be restored.
            }
            try {
                if (fraction != null) panels.writeSlideFraction(session.composeAdapter, fraction);
            } catch (Throwable ignored) {
                // Samsung writes the fraction again on its next slide() call.
            }
        }
        sessions.clear();
        adapterSessions.clear();
        if (sceneKeeper != null) sceneKeeper.shutDown(null);
        module.warn("Horizontal panel transition hooks disabled until SystemUI restarts:"
                + " unexpected contract failure", error);
    }

    private static boolean mainThread() {
        return Looper.myLooper() == Looper.getMainLooper();
    }
}
