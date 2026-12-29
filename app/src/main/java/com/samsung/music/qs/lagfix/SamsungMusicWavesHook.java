package com.samsung.music.qs.lagfix;

import android.content.SharedPreferences;
import android.util.Log;
import io.github.libxposed.api.XposedModule;

/**
 * Module entry point.
 *
 * Vertical swipe OFF (default): horizontal panel switching in the chosen animation style. Samsung
 * keeps gesture recognition, timing and panel state.
 *
 * Vertical swipe ON: the original area-increase NoSwipePanelHooks (header-only vertical pulls, with
 * horizontal panel switching disabled).
 *
 * Hiding the Together quick-QS row is an independent preference.
 */
public final class SamsungMusicWavesHook extends XposedModule {
    private boolean targetProcess;
    private boolean installed;
    private volatile PanelStyle style = PanelStyle.SLIDE;
    /** Held for the life of SystemUI: the framework sends changes to this instance. */
    private SharedPreferences stylePreferences;
    private SharedPreferences.OnSharedPreferenceChangeListener styleListener;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        targetProcess = "com.android.systemui".equals(param.getProcessName());
        if (BuildConfig.DEBUG) {
            debug("Module loaded: process=" + param.getProcessName()
                    + "; target=" + targetProcess + "; version=" + BuildConfig.VERSION_NAME
                    + "; framework=" + getFrameworkName() + " " + getFrameworkVersion()
                    + "; api=" + getApiVersion(), null);
        }
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        if (BuildConfig.DEBUG && "com.android.systemui".equals(param.getPackageName())) {
            debug("SystemUI package loaded: target=" + targetProcess, null);
        }
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (!targetProcess || installed
                || !"com.android.systemui".equals(param.getPackageName())) {
            return;
        }
        installed = true;
        boolean vertical = readPreference(ShadeSwitchPrefs.KEY_VERTICAL_SWIPE);
        boolean hideQuickQs = readPreference(ShadeSwitchPrefs.KEY_HIDE_QUICK_QS_ROW);

        note("Loaded in SystemUI, module version " + BuildConfig.VERSION_NAME
                + " (" + BuildConfig.BUILD_TYPE + ", gestures="
                + (vertical ? "header-only-vertical" : "horizontal")
                + ", hideQuickQsRow=" + hideQuickQs + ")");

        ClassLoader loader = param.getClassLoader();
        if (vertical) {
            // EXACT original implementation from area-increase, not tgtr's
            // notification-body interception or custom header animation.
            NoSwipePanelHooks.install(this, loader);
        } else {
            followStylePreference();
            HorizontalPanelTransitionHooks.install(this, loader, () -> style);
        }

        if (hideQuickQs) {
            TogetherQuickQsHooks.install(this, loader);
        }

        // The legacy area-increase wave-sampling hooks are deliberately omitted
        // for a clean Samsung rendering baseline. Coarsening the waveform's
        // spatial sampling does not increase display frame rate.
    }

    /**
     * LSPosed pushes changes to preferences read inside SystemUI, so a new style applies to the next
     * swipe. If a framework does not, the style read here stays until SystemUI restarts.
     */
    private void followStylePreference() {
        try {
            stylePreferences = getRemotePreferences(ShadeSwitchPrefs.PREFS_GROUP);
            styleListener = (prefs, key) -> {
                if (ShadeSwitchPrefs.KEY_HORIZONTAL_STYLE.equals(key)) readStyle(prefs);
            };
            stylePreferences.registerOnSharedPreferenceChangeListener(styleListener);
            readStyle(stylePreferences);
        } catch (Throwable error) {
            warn("Unable to follow the animation style preference", error);
        }
    }

    private void readStyle(SharedPreferences prefs) {
        String value = ShadeSwitchPrefs.readStyle(prefs);
        style = PanelStyle.forPreference(value);
        note("Animation style: " + value);
    }

    private boolean readPreference(String key) {
        try {
            SharedPreferences prefs = getRemotePreferences(ShadeSwitchPrefs.PREFS_GROUP);
            if (prefs != null) return prefs.getBoolean(key, false);
        } catch (Throwable error) {
            warn("Unable to read remote preference " + key, error);
        }
        return false;
    }

    void debug(String message, Throwable error) {
        if (BuildConfig.DEBUG) log(Log.INFO, "ShadeSwitch", message, error);
    }

    void note(String message) {
        log(Log.INFO, "ShadeSwitch", message, null);
    }

    void warn(String message, Throwable error) {
        log(Log.WARN, "ShadeSwitch", message, error);
    }
}
