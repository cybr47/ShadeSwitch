package com.samsung.music.qs.lagfix;

import android.content.SharedPreferences;

/**
 * Shared constants and Remote Preferences commit verification logic for ShadeSwitch's settings UI
 * and SystemUI hook entry point.
 */
public final class ShadeSwitchPrefs {
    /** Remote preferences group name shared between the settings app and SystemUI hook entry point. */
    public static final String PREFS_GROUP = "shade_switch";

    /**
     * Preference key controlling panel-switching gesture mode:
     * <ul>
     *   <li>{@code false} (default): horizontal swipes, drawn in the chosen style.
     *   <li>{@code true}: the area-increase header-only vertical pull (notification/QS header and date row),
     *       with horizontal panel switching disabled.
     * </ul>
     */
    public static final String KEY_VERTICAL_SWIPE = "vertical_swipe_to_switch_panels";

    /** Hides the compact tile row on Samsung's Together notification panel. */
    public static final String KEY_HIDE_QUICK_QS_ROW = "hide_quick_qs_row";

    /** How much the pages overlap in a horizontal swipe, from none to Samsung's own amount. */
    public static final String KEY_HORIZONTAL_STYLE = "horizontal_style";
    public static final String STYLE_SLIDE = "slide";
    /** Stored as "one_ui" since 3.0, so that choice is kept. */
    public static final String STYLE_REDUCED = "one_ui";
    public static final String STYLE_STOCK = "stock";
    /** In slider order. */
    private static final String[] STYLES = {STYLE_SLIDE, STYLE_REDUCED, STYLE_STOCK};

    /** Off ({@code false}) by default: selects stock Samsung horizontal swipe and animation. */
    public static final boolean DEFAULT_VERTICAL_SWIPE = false;

    /** Notice shown if LSPosed's XposedService binder disconnects. */
    public static final String SERVICE_DISCONNECTED_NOTICE =
            "LSPosed disconnected. Reopen this screen from LSPosed.";

    /** Prefix for remote preference write failures. */
    public static final String SAVE_FAILED_NOTICE =
            "Couldn\u2019t save. Try again.";

    private ShadeSwitchPrefs() {
    }

    /** Result of writing one preference; {@code value} is what is confirmed to be stored. */
    static final class SaveResult {
        final boolean success;
        final Object value;
        final String message;

        SaveResult(boolean success, Object value, String message) {
            this.success = success;
            this.value = value;
            this.message = message;
        }
    }

    /** Missing and unknown values mean Slide, so older installs and typos stay on the default. */
    static String normalizeStyle(String value) {
        return styleAt(styleIndex(value));
    }

    static String styleAt(int index) {
        return STYLES[index];
    }

    static int styleIndex(String value) {
        for (int i = 0; i < STYLES.length; i++) {
            if (STYLES[i].equals(value)) return i;
        }
        return 0;
    }

    static String readStyle(SharedPreferences remotePrefs) {
        try {
            return normalizeStyle(remotePrefs.getString(KEY_HORIZONTAL_STYLE, STYLE_SLIDE));
        } catch (ClassCastException wrongType) {
            return STYLE_SLIDE;
        }
    }

    static boolean readVerticalSwipe(SharedPreferences remotePrefs) {
        return remotePrefs.getBoolean(KEY_VERTICAL_SWIPE, DEFAULT_VERTICAL_SWIPE);
    }

    /**
     * Saves one Boolean or String with {@link SharedPreferences.Editor#commit()} and reads it back.
     *
     * @param remotePrefs null when LSPosed is disconnected
     * @param previous    the last confirmed value, put back if the write fails
     */
    static SaveResult commit(SharedPreferences remotePrefs, String key, Object desired, Object previous) {
        if (remotePrefs == null) {
            return new SaveResult(false, previous, SERVICE_DISCONNECTED_NOTICE);
        }
        try {
            if (!write(remotePrefs, key, desired)) {
                // libxposed changes its local copy before asking LSPosed to store it, so a failed
                // commit leaves the wrong value in memory. Put the confirmed one back.
                try {
                    write(remotePrefs, key, previous);
                } catch (Throwable ignored) {
                    // The caller reverts the control either way.
                }
                return new SaveResult(false, previous, SAVE_FAILED_NOTICE);
            }
            Object stored = desired instanceof Boolean wanted
                    ? (Object) remotePrefs.getBoolean(key, !wanted)
                    : remotePrefs.getString(key, null);
            return desired.equals(stored)
                    ? new SaveResult(true, desired, null)
                    : new SaveResult(false, stored == null ? previous : stored, SAVE_FAILED_NOTICE);
        } catch (Throwable error) {
            String detail = error.getMessage();
            return new SaveResult(false, previous, detail == null || detail.isEmpty()
                    ? SAVE_FAILED_NOTICE : SAVE_FAILED_NOTICE + " (" + detail + ")");
        }
    }

    private static boolean write(SharedPreferences remotePrefs, String key, Object value) {
        SharedPreferences.Editor editor = remotePrefs.edit();
        if (value instanceof Boolean flag) {
            editor.putBoolean(key, flag);
        } else {
            editor.putString(key, (String) value);
        }
        return editor.commit();
    }
}
