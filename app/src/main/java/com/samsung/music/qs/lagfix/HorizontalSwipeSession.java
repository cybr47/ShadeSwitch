package com.samsung.music.qs.lagfix;

import android.view.View;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * One horizontal panel swipe: the views it moves, resolved once, and the properties those views had
 * before it touched them. While no session is active the module leaves every view alone.
 */
final class HorizontalSwipeSession {
    /** Keeps the save, change and restore lifecycle testable without Android views. */
    interface PropertyAccess<T> {
        int getVisibility(T target);
        void setVisibility(T target, int visibility);
        float getAlpha(T target);
        void setAlpha(T target, float alpha);
        float getTranslationX(T target);
        void setTranslationX(T target, float translationX);
    }

    private static final class SavedState<T> {
        final T target;
        final int visibility;
        float alpha;
        float translationX;

        SavedState(T target, PropertyAccess<T> access) {
            this.target = target;
            visibility = access.getVisibility(target);
            alpha = access.getAlpha(target);
            translationX = access.getTranslationX(target);
        }

        void restore(PropertyAccess<T> access) {
            if (access.getVisibility(target) != visibility) access.setVisibility(target, visibility);
            if (access.getAlpha(target) != alpha) access.setAlpha(target, alpha);
            if (access.getTranslationX(target) != translationX) {
                access.setTranslationX(target, translationX);
            }
        }
    }

    private final IdentityHashMap<Object, SavedState<?>> savedByTarget = new IdentityHashMap<>();
    private final List<SavedState<?>> savedInOrder = new ArrayList<>();
    private boolean active;
    private boolean slideFractionPinned;
    private Float priorSlideFraction;

    // Resolved once per swipe by HorizontalTransitionPanels.bindSession.
    Object splitHelper;
    Object composeAdapter;
    Object slideFractionFlow;
    View panelRootView;
    View qsRootView;
    View shadeRootView;
    /** Null when the view sits inside the notification list and therefore already moves with it. */
    View buttonView;
    View clockDateView;
    View headerView;
    View plmnView;
    View qsButtonsContainer;
    boolean reversed;
    /** Fixed for the whole swipe. */
    PanelStyle style = PanelStyle.SLIDE;
    /** The frame on screen, and how many this swipe has drawn. */
    final PanelStyle.Frame frame = new PanelStyle.Frame();
    int frames;

    void begin(PanelStyle style) {
        active = true;
        this.style = style;
        slideFractionPinned = false;
        priorSlideFraction = null;
        frames = 0;
        savedByTarget.clear();
        savedInOrder.clear();
    }

    boolean isActive() {
        return active;
    }

    boolean isSlideFractionPinned() {
        return slideFractionPinned;
    }

    void markSlideFractionPinned(Float prior) {
        if (slideFractionPinned) return;
        priorSlideFraction = prior;
        slideFractionPinned = true;
    }

    /**
     * The Compose fraction to leave behind: the settled value when Samsung has reached a panel,
     * otherwise whatever it was before this swipe pinned it. Null when it was never pinned.
     */
    Float slideFractionAfterEnd(int panelState) {
        if (!slideFractionPinned) return null;
        if (panelState == HorizontalTransitionMath.QS_STATE
                || panelState == HorizontalTransitionMath.SHADE_STATE) {
            return HorizontalTransitionMath.settledSlideFraction(panelState);
        }
        return priorSlideFraction == null
                ? HorizontalTransitionMath.COMPOSE_SLIDE_FRACTION_VISIBLE
                : HorizontalTransitionMath.clamp01(priorSlideFraction);
    }

    private <T> SavedState<T> saveIfAbsent(T target, PropertyAccess<T> access) {
        @SuppressWarnings("unchecked")
        SavedState<T> saved = (SavedState<T>) savedByTarget.get(target);
        if (saved == null) {
            saved = new SavedState<>(target, access);
            savedByTarget.put(target, saved);
            savedInOrder.add(saved);
        }
        return saved;
    }

    /** Makes a container drawable in place, recording its state only if something has to change. */
    <T> void ensureDrawable(T target, PropertyAccess<T> access) {
        if (target == null || !active) return;
        boolean hidden = access.getVisibility(target) != View.VISIBLE;
        boolean faded = access.getAlpha(target) != 1.0f;
        boolean moved = access.getTranslationX(target) != 0.0f;
        if (!hidden && !faded && !moved) return;
        saveIfAbsent(target, access);
        if (hidden) access.setVisibility(target, View.VISIBLE);
        if (faded) access.setAlpha(target, 1.0f);
        if (moved) access.setTranslationX(target, 0.0f);
    }

    /** Places one page view for this frame. */
    <T> void applyPage(T target, float translationX, float alpha, PropertyAccess<T> access) {
        if (target == null || !active) return;
        saveIfAbsent(target, access);
        if (access.getVisibility(target) != View.VISIBLE) access.setVisibility(target, View.VISIBLE);
        if (access.getTranslationX(target) != translationX) access.setTranslationX(target, translationX);
        if (access.getAlpha(target) != alpha) access.setAlpha(target, alpha);
    }

    /** Holds a view shared by both pages still. */
    <T> void keepStationary(T target, PropertyAccess<T> access) {
        if (target == null || !active || access.getTranslationX(target) == 0.0f) return;
        saveIfAbsent(target, access);
        access.setTranslationX(target, 0.0f);
    }

    /**
     * Makes {@link #restoreAndEnd} leave a page view at the values Samsung's own settle code is
     * about to set, instead of the ones from before the swipe. Each view then changes once rather
     * than twice in the settle frame.
     */
    <T> void settleAt(T target, float alpha, PropertyAccess<T> access) {
        if (target == null || !active) return;
        SavedState<T> saved = saveIfAbsent(target, access);
        saved.alpha = alpha;
        saved.translationX = 0.0f;
    }

    /** Puts every touched view back, newest first, and ends the session. */
    @SuppressWarnings("unchecked")
    <T> void restoreAndEnd(PropertyAccess<T> access) {
        if (!active) return;
        active = false;
        for (int i = savedInOrder.size() - 1; i >= 0; i--) {
            ((SavedState<T>) savedInOrder.get(i)).restore(access);
        }
        savedInOrder.clear();
        savedByTarget.clear();
        slideFractionPinned = false;
    }
}
