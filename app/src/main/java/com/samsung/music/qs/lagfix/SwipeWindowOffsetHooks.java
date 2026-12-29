package com.samsung.music.qs.lagfix;

import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Stops Quick Settings from recomposing on every swipe frame.
 *
 * <p>Samsung's {@code EditableContainer} stores its window position in Compose state from an
 * {@code onGloballyPositioned} callback (and logs a line each time). The position is only needed for
 * dragging tiles in edit mode, but sliding the page changes it every frame, which recomposes the
 * container. Skipping the callback while the page is off its resting place keeps the last resting
 * position; returning to that place moves the page again, so Compose reports it once more.
 */
final class SwipeWindowOffsetHooks {
    private SwipeWindowOffsetHooks() {
    }

    static void install(SamsungMusicWavesHook module, ClassLoader loader, BooleanSupplier pageDisplaced,
            List<XposedInterface.HookHandle> handles) {
        try {
            // The name is compiler generated, so also check at run time that the argument really is a
            // layout position. That is what makes this callback safe to skip.
            Class<?> callback = Class.forName("com.android.systemui.samsung.quicksetting.ui.base.editable."
                    + "EditableContainerKt$$ExternalSyntheticLambda5", false, loader);
            Class<?> coordinates = Class.forName(
                    "androidx.compose.ui.layout.LayoutCoordinates", false, loader);
            Object unit = HorizontalTransitionPanels.field(
                    Class.forName("kotlin.Unit", true, loader), "INSTANCE").get(null);
            Method invoke = HorizontalTransitionPanels.method(callback, "invoke", Object.class);
            handles.add(module.hook(invoke).setId("qs-window-offset-coalescer").intercept(chain ->
                    pageDisplaced.getAsBoolean() && coordinates.isInstance(chain.getArg(0))
                            ? unit : chain.proceed()));
            module.note("Quick Settings position coalescer installed");
        } catch (Throwable error) {
            module.warn("Quick Settings position coalescer unavailable; the panel animation still works",
                    error);
        }
    }
}
