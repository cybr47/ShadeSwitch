package com.samsung.music.qs.lagfix;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Resolves all SystemUI classes, fields, methods, and enum constants once at module startup and
 * provides zero-lookup per-frame accessors for {@link HorizontalPanelTransitionHooks}.
 */
final class HorizontalTransitionPanels implements HorizontalSwipeSession.PropertyAccess<View> {
    final Method slide;
    final Method onTransitionStateChanged;
    final Method clearAnimationState;
    final Method onPanelClosed;
    final Method setSlideFraction;
    final Method setBlurAlphaFromParent;

    private final Method isThereNoView;
    private final Method animViewGetView;
    private final Method helperIsReversed;
    private final Method lazyGetValue;
    private final Method stateFlowGetValue;

    private final Field panelTransitionState;
    private final Field splitEnabled;
    private final Field baseSplitEnabled;
    private final Field baseUserChanged;
    private final Field qsRootView;
    private final Field shadeRootView;
    private final Field header;
    private final Field buttonContainer;
    private final Field clockDateContainer;
    private final Field plmn;
    private final Field qsButtonsContainer;
    private final Field composeAdapter;
    private final Field secPanelSplitHelperLazy;

    private final Field displayMode;
    private final Method popOverEnabled;
    private final Field animViewField;
    private final Field adapterSlideFractionFlow;

    private final Field helperPanelRootView;
    private final Field helperComposeAdapter;

    private final Field eventState;
    private final Field eventFraction;
    private final Field eventEnabled;

    private final Field notifBlurAlphaFromParent;
    private final Field notifDrawingAppearAnimation;
    private final Field notifContentAlpha;

    private final Object leftDirection;
    private final Object rightDirection;
    private final Class<?> composeViewType;

    HorizontalTransitionPanels(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> animatorType = Class.forName(
                "com.android.systemui.qs.animator.PanelTransitionAnimator", false, loader);
        Class<?> animatorBaseType = Class.forName(
                "com.android.systemui.qs.animator.SecQSImplAnimatorBase", false, loader);
        Class<?> animViewType = Class.forName(
                "com.android.systemui.qs.animator.QSAnimView", false, loader);
        Class<?> composeAdapterType = Class.forName(
                "com.android.systemui.samsung.quicksetting.SecQSPanelComposeAdapter", false, loader);
        Class<?> helperType = Class.forName(
                "com.android.systemui.shade.SecPanelSplitHelper", false, loader);
        Class<?> directionType = Class.forName(
                "com.android.systemui.shade.PanelSlideEventHandler$Direction", false, loader);
        Class<?> eventType = Class.forName(
                "com.android.systemui.shade.PanelTransitionStateChangeEvent", false, loader);
        Class<?> activatableNotificationViewType = optionalClass(
                "com.android.systemui.statusbar.notification.row.ActivatableNotificationView", loader);
        Class<?> lazyType = Class.forName("kotlin.Lazy", false, loader);
        Class<?> stateFlowType = Class.forName("kotlinx.coroutines.flow.StateFlow", false, loader);

        slide = method(animatorType, "slide", float.class, float.class, directionType, int.class);
        onTransitionStateChanged = method(animatorType, "onPanelTransitionStateChanged", eventType);
        clearAnimationState = method(animatorType, "clearAnimationState");
        onPanelClosed = optionalMethod(animatorType, "onPanelClosed$1");
        setSlideFraction = method(composeAdapterType, "setSlideFraction", float.class);

        isThereNoView = method(animatorType, "isThereNoView");
        animViewGetView = method(animViewType, "getView");

        helperIsReversed = method(helperType, "isReversed");
        lazyGetValue = method(lazyType, "getValue");
        stateFlowGetValue = method(stateFlowType, "getValue");

        panelTransitionState = field(animatorType, "panelTransitionState");
        splitEnabled = field(animatorType, "splitEnabled");
        baseSplitEnabled = field(animatorBaseType, "mPanelSplitEnabled");
        baseUserChanged = field(animatorBaseType, "mUserChanged");
        qsRootView = field(animatorType, "qsRootView");
        shadeRootView = field(animatorType, "shadeRootView");
        header = field(animatorType, "header");
        buttonContainer = field(animatorType, "buttonContainer");
        clockDateContainer = field(animatorType, "clockDateContainer");
        plmn = field(animatorType, "plmn");
        qsButtonsContainer = field(animatorType, "qsButtonsContainer");
        composeAdapter = field(animatorType, "composeAdapter");
        secPanelSplitHelperLazy = field(animatorType, "secPanelSplitHelper$delegate");

        displayMode = optionalField(animatorType, "secQsUiDisplayModeInteractor", null);
        popOverEnabled = displayMode == null
                ? null : optionalMethod(displayMode.getType(), "isPopOverEnabled");
        animViewField = field(animViewType, "view");
        adapterSlideFractionFlow = field(composeAdapterType, "_slideFraction");

        helperPanelRootView = field(helperType, "panelRootView");
        helperComposeAdapter = field(helperType, "composeAdapter");

        eventState = field(eventType, "state");
        eventFraction = field(eventType, "fraction");
        eventEnabled = field(eventType, "enabled");

        notifBlurAlphaFromParent = optionalField(
                activatableNotificationViewType, "mBlurAlphaFromParent", float.class);
        notifDrawingAppearAnimation = optionalField(
                activatableNotificationViewType, "mDrawingAppearAnimation", boolean.class);
        notifContentAlpha = optionalField(activatableNotificationViewType, "mContentAlpha", float.class);
        // Samsung reuses the stored parent alpha when a row changes opacity. Only replace the
        // setter argument if we can read the row state and restore the original parent value.
        setBlurAlphaFromParent = notifBlurAlphaFromParent != null
                && notifDrawingAppearAnimation != null && notifContentAlpha != null
                ? optionalMethod(activatableNotificationViewType, "setBlurAlphaFromParent", float.class)
                : null;

        leftDirection = field(directionType, "LEFT").get(null);
        rightDirection = field(directionType, "RIGHT").get(null);
        composeViewType = optionalClass("androidx.compose.ui.platform.ComposeView", loader);
    }

    String directionName(Object direction) {
        if (direction == leftDirection) {
            return HorizontalTransitionMath.DIRECTION_LEFT;
        }
        if (direction == rightDirection) {
            return HorizontalTransitionMath.DIRECTION_RIGHT;
        }
        return null;
    }

    int getTransitionState(Object animator) throws IllegalAccessException {
        return panelTransitionState.getInt(animator);
    }

    boolean isSplitEnabled(Object animator) throws IllegalAccessException {
        return splitEnabled.getBoolean(animator) || baseSplitEnabled.getBoolean(animator);
    }

    boolean isUserChanged(Object animator) throws IllegalAccessException {
        return baseUserChanged.getBoolean(animator);
    }

    boolean isThereNoView(Object animator) throws ReflectiveOperationException {
        return (boolean) isThereNoView.invoke(animator);
    }

    int getEventState(Object event) throws IllegalAccessException {
        return eventState.getInt(event);
    }

    float getEventFraction(Object event) throws IllegalAccessException {
        return eventFraction.getFloat(event);
    }

    boolean isEventSplitEnabled(Object event) throws IllegalAccessException {
        return eventEnabled.getBoolean(event);
    }

    boolean isDrawingAppearAnimation(Object notificationView) {
        if (notifDrawingAppearAnimation == null || notificationView == null) {
            return false;
        }
        try {
            return notifDrawingAppearAnimation.getBoolean(notificationView);
        } catch (IllegalAccessException ignored) {
            return false;
        }
    }

    float getNotificationContentAlpha(Object notificationView) {
        if (notifContentAlpha == null || notificationView == null) {
            return 1.0f;
        }
        try {
            return notifContentAlpha.getFloat(notificationView);
        } catch (IllegalAccessException ignored) {
            return 1.0f;
        }
    }

    void restoreRawBlurAlphaFromParent(Object notificationView, float rawParentAlpha) {
        if (notifBlurAlphaFromParent == null || notificationView == null) {
            return;
        }
        try {
            notifBlurAlphaFromParent.setFloat(notificationView, rawParentAlpha);
        } catch (IllegalAccessException ignored) {
        }
    }

    /**
     * Resolves and caches all per-animator object and view references into {@code session} once
     * when a horizontal swipe starts so subsequent drag frames perform zero reflection lookups.
     */
    void bindSession(Object animator, HorizontalSwipeSession session) throws ReflectiveOperationException {
        Object lazy = secPanelSplitHelperLazy.get(animator);
        Object helper = lazy != null ? lazyGetValue.invoke(lazy) : null;
        session.splitHelper = helper;

        Object adapter = composeAdapter.get(animator);
        if (adapter == null && helper != null) {
            adapter = helperComposeAdapter.get(helper);
        }
        session.composeAdapter = adapter;
        session.slideFractionFlow = adapter != null ? adapterSlideFractionFlow.get(adapter) : null;
        session.panelRootView = helper != null ? (View) helperPanelRootView.get(helper) : null;
        session.reversed = helper != null && (boolean) helperIsReversed.invoke(helper);

        session.qsRootView = unwrapAnimView(qsRootView.get(animator));
        session.shadeRootView = unwrapAnimView(shadeRootView.get(animator));
        session.buttonView = outside(unwrapAnimView(buttonContainer.get(animator)), session.shadeRootView);
        session.clockDateView =
                outside(unwrapAnimView(clockDateContainer.get(animator)), session.shadeRootView);
        session.headerView = unwrapAnimView(header.get(animator));
        session.plmnView = unwrapAnimView(plmn.get(animator));
        session.qsButtonsContainer = (View) qsButtonsContainer.get(animator);
    }

    /** Returns null when {@code ancestor} already carries the view, so it is not moved twice. */
    private static View outside(View view, View ancestor) {
        if (view == null || view == ancestor) return null;
        ViewParent parent = view.getParent();
        while (parent instanceof View parentView) {
            if (parentView == ancestor) return null;
            parent = parentView.getParent();
        }
        return view;
    }

    private View unwrapAnimView(Object animView) throws ReflectiveOperationException {
        if (animView == null) {
            return null;
        }
        if (animView instanceof View view) {
            return view;
        }
        View view = (View) animViewField.get(animView);
        if (view != null) {
            return view;
        }
        return (View) animViewGetView.invoke(animView);
    }

    float resolvePanelWidth(HorizontalSwipeSession session) {
        int width = 0;
        if (session.panelRootView != null) {
            width = session.panelRootView.getWidth();
        }
        if (width <= 0 && session.qsRootView != null) {
            ViewParent parent = session.qsRootView.getParent();
            if (parent instanceof View parentView) {
                width = parentView.getWidth();
            }
            if (width <= 0) {
                width = session.qsRootView.getWidth();
            }
        }
        if (width <= 0 && session.shadeRootView != null) {
            width = session.shadeRootView.getWidth();
        }
        if (width <= 0 && session.qsRootView != null && session.qsRootView.getResources() != null) {
            width = session.qsRootView.getResources().getDisplayMetrics().widthPixels;
        }
        return (float) Math.max(width, 0);
    }

    Float readSlideFraction(Object adapter) throws ReflectiveOperationException {
        return adapter == null ? null : readFlow(adapterSlideFractionFlow.get(adapter));
    }

    private Float readFlow(Object slideFractionFlow) throws ReflectiveOperationException {
        if (slideFractionFlow == null) return null;
        Object value = stateFlowGetValue.invoke(slideFractionFlow);
        return value instanceof Number number ? number.floatValue() : null;
    }

    Float readSlideFraction(HorizontalSwipeSession session) throws ReflectiveOperationException {
        return readFlow(session.slideFractionFlow);
    }

    void writeSlideFraction(Object adapter, float fraction) throws ReflectiveOperationException {
        if (adapter == null) return;
        Float current = readSlideFraction(adapter);
        if (current == null || current != fraction) setSlideFraction.invoke(adapter, fraction);
    }

    /** True only when it is certain; Samsung settles its pop-over layout differently. */
    boolean isKnownFullPanel(Object animator) throws ReflectiveOperationException {
        return popOverEnabled != null && !(boolean) popOverEnabled.invoke(displayMode.get(animator));
    }

    void invokeClearAnimationState(Object animator) throws ReflectiveOperationException {
        clearAnimationState.invoke(animator);
    }

    /**
     * Ensures ancestor views up to {@code stopBefore} and {@code ComposeView} children inside
     * {@code qsRootView} are drawable, saving their exact prior values in {@code session} before
     * modifying any property. Called once per swipe.
     */
    void prepareDrawables(HorizontalSwipeSession session) {
        ensureAncestorsDrawable(session, session.qsRootView, session.panelRootView);
        ensureComposeChildrenDrawable(session, session.qsRootView);
        ensureAncestorsDrawable(session, session.shadeRootView, session.panelRootView);
    }

    private void ensureAncestorsDrawable(
            HorizontalSwipeSession session, View view, View stopBefore) {
        if (view == null) {
            return;
        }
        ViewParent parent = view.getParent();
        int depth = 0;
        while (parent instanceof View parentView && parentView != stopBefore && depth < 8) {
            session.ensureDrawable(parentView, this);
            parent = parentView.getParent();
            depth++;
        }
    }

    private void ensureComposeChildrenDrawable(HorizontalSwipeSession session, View qsRootView) {
        if (!(qsRootView instanceof ViewGroup group)) {
            return;
        }
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = group.getChildAt(i);
            if (child == null) {
                continue;
            }
            session.ensureDrawable(child, this);
            if (((composeViewType != null && composeViewType.isInstance(child))
                    || "androidx.compose.ui.platform.ComposeView".equals(child.getClass().getName()))
                    && child instanceof ViewGroup composeGroup) {
                for (int j = 0; j < composeGroup.getChildCount(); j++) {
                    View inner = composeGroup.getChildAt(j);
                    if (inner != null) {
                        session.ensureDrawable(inner, this);
                    }
                }
            }
        }
    }

    // Direct View calls. Samsung's QSAnimView setters do the same, but also capture a stack trace and
    // format a timestamp for a debug dump each time an opacity crosses 0, 0.5 or 1.

    @Override
    public int getVisibility(View target) {
        return target.getVisibility();
    }

    @Override
    public void setVisibility(View target, int visibility) {
        target.setVisibility(visibility);
    }

    @Override
    public float getAlpha(View target) {
        return target.getAlpha();
    }

    @Override
    public void setAlpha(View target, float alpha) {
        target.setAlpha(alpha);
    }

    @Override
    public float getTranslationX(View target) {
        return target.getTranslationX();
    }

    @Override
    public void setTranslationX(View target, float translationX) {
        target.setTranslationX(translationX);
    }

    static Class<?> optionalClass(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException ignored) {
            return null;
        }
    }

    static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field value = type.getDeclaredField(name);
        value.setAccessible(true);
        return value;
    }

    private static Field optionalField(Class<?> type, String name, Class<?> expectedType) {
        if (type == null) {
            return null;
        }
        try {
            Field value = field(type, name);
            return expectedType == null || value.getType() == expectedType ? value : null;
        } catch (NoSuchFieldException | SecurityException ignored) {
            return null;
        }
    }

    static Method method(Class<?> type, String name, Class<?>... args)
            throws NoSuchMethodException {
        Method value = type.getDeclaredMethod(name, args);
        value.setAccessible(true);
        return value;
    }

    static Method optionalMethod(Class<?> type, String name, Class<?>... args) {
        try {
            return method(type, name, args);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }
}
