package com.samsung.music.qs.lagfix;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public final class ShadeSwitchPrefsTest {
    /** Behaves like libxposed: the local copy changes even when the commit is refused. */
    private static final class Store {
        final Map<String, Object> values = new HashMap<>();
        boolean refuseCommit;
        final SharedPreferences preferences;

        Store() {
            SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(
                    SharedPreferences.Editor.class.getClassLoader(),
                    new Class<?>[]{SharedPreferences.Editor.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "putBoolean", "putString" -> {
                            values.put((String) args[0], args[1]);
                            yield proxy;
                        }
                        case "commit" -> !refuseCommit;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            preferences = (SharedPreferences) Proxy.newProxyInstance(
                    SharedPreferences.class.getClassLoader(),
                    new Class<?>[]{SharedPreferences.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getBoolean" -> (Boolean) values.getOrDefault((String) args[0], args[1]);
                        case "getString" -> (String) values.getOrDefault((String) args[0], args[1]);
                        case "edit" -> editor;
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private final Store store = new Store();

    @Test
    public void storedNamesNeverChange() {
        assertEquals("shade_switch", ShadeSwitchPrefs.PREFS_GROUP);
        assertEquals("vertical_swipe_to_switch_panels", ShadeSwitchPrefs.KEY_VERTICAL_SWIPE);
        assertEquals("hide_quick_qs_row", ShadeSwitchPrefs.KEY_HIDE_QUICK_QS_ROW);
        assertEquals("horizontal_style", ShadeSwitchPrefs.KEY_HORIZONTAL_STYLE);
    }

    @Test
    public void newInstallUsesHorizontalSlide() {
        assertFalse(ShadeSwitchPrefs.readVerticalSwipe(store.preferences));
        assertEquals("slide", ShadeSwitchPrefs.readStyle(store.preferences));
    }

    @Test
    public void updatingKeepsExistingSettingsAndStartsOnSlide() {
        store.values.put("vertical_swipe_to_switch_panels", true);
        store.values.put("hide_quick_qs_row", true);
        assertTrue(ShadeSwitchPrefs.readVerticalSwipe(store.preferences));
        assertTrue(store.preferences.getBoolean(ShadeSwitchPrefs.KEY_HIDE_QUICK_QS_ROW, false));
        assertEquals("slide", ShadeSwitchPrefs.readStyle(store.preferences));
    }

    @Test
    public void unknownStylesFallBackToSlide() {
        for (Object stored : new Object[]{"glass", "", "ONE_UI", true}) {
            store.values.put(ShadeSwitchPrefs.KEY_HORIZONTAL_STYLE, stored);
            assertEquals("slide", ShadeSwitchPrefs.readStyle(store.preferences));
        }
        assertSame(PanelStyle.SLIDE, PanelStyle.forPreference(null));
        assertSame(PanelStyle.SLIDE, PanelStyle.forPreference("glass"));
    }

    @Test
    public void sliderOrderRunsFromNoOverlapToStock() {
        assertEquals("slide", ShadeSwitchPrefs.styleAt(0));
        assertEquals("one_ui", ShadeSwitchPrefs.styleAt(1));
        assertEquals("stock", ShadeSwitchPrefs.styleAt(2));
        for (int i = 0; i < 3; i++) {
            assertEquals(i, ShadeSwitchPrefs.styleIndex(ShadeSwitchPrefs.styleAt(i)));
        }
        // "one_ui" was saved by 3.0 and must keep meaning the same animation.
        assertSame(PanelStyle.REDUCED, PanelStyle.forPreference("one_ui"));
        assertSame(PanelStyle.STOCK, PanelStyle.forPreference("stock"));
    }

    @Test
    public void settingsAreSavedIndependently() {
        assertTrue(ShadeSwitchPrefs.commit(store.preferences,
                ShadeSwitchPrefs.KEY_VERTICAL_SWIPE, true, false).success);
        assertTrue(ShadeSwitchPrefs.commit(store.preferences,
                ShadeSwitchPrefs.KEY_HORIZONTAL_STYLE, "one_ui", "slide").success);
        assertTrue(ShadeSwitchPrefs.readVerticalSwipe(store.preferences));
        assertEquals("one_ui", ShadeSwitchPrefs.readStyle(store.preferences));
        assertFalse(store.preferences.getBoolean(ShadeSwitchPrefs.KEY_HIDE_QUICK_QS_ROW, false));
    }

    @Test
    public void refusedSaveRevertsToTheConfirmedValue() {
        store.values.put(ShadeSwitchPrefs.KEY_HORIZONTAL_STYLE, "slide");
        store.refuseCommit = true;
        ShadeSwitchPrefs.SaveResult result = ShadeSwitchPrefs.commit(store.preferences,
                ShadeSwitchPrefs.KEY_HORIZONTAL_STYLE, "one_ui", "slide");
        assertFalse(result.success);
        assertEquals("slide", result.value);
        assertEquals("slide", ShadeSwitchPrefs.readStyle(store.preferences));
    }

    @Test
    public void disconnectedServiceSavesNothing() {
        ShadeSwitchPrefs.SaveResult result =
                ShadeSwitchPrefs.commit(null, ShadeSwitchPrefs.KEY_VERTICAL_SWIPE, true, false);
        assertFalse(result.success);
        assertEquals(false, result.value);
    }
}
