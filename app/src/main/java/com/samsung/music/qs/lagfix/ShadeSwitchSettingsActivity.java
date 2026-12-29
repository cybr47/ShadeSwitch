package com.samsung.music.qs.lagfix;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Module settings, opened from LSPosed.
 *
 * <p>Controls stay disabled until LSPosed connects and the stored values are loaded. Nothing is cached
 * locally, so a stale value can never overwrite a confirmed one. Each change is written off the main
 * thread and read back; if that fails the control returns to the last confirmed value.
 */
public final class ShadeSwitchSettingsActivity extends Activity {
    private static final ExecutorService PREFS_EXECUTOR =
            Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "ShadeSwitch-RemotePrefs");
                thread.setDaemon(true);
                return thread;
            });

    private static volatile XposedService boundService;
    private static volatile ShadeSwitchSettingsActivity activeActivity;
    private static boolean listenerRegistered;

    private static final XposedServiceHelper.OnServiceListener SERVICE_LISTENER =
            new XposedServiceHelper.OnServiceListener() {
                @Override
                public void onServiceBind(XposedService service) {
                    boundService = service;
                    ShadeSwitchSettingsActivity activity = activeActivity;
                    if (activity != null) {
                        activity.mainHandler.post(() -> activity.loadRemotePreferencesAsync(service));
                    }
                }

                @Override
                public void onServiceDied(XposedService service) {
                    if (boundService == service) {
                        boundService = null;
                    }
                    ShadeSwitchSettingsActivity activity = activeActivity;
                    if (activity != null) {
                        activity.mainHandler.post(activity::onXposedServiceDied);
                    }
                }
            };

    private static boolean restartPending;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private SettingsColors colors;
    private SharedPreferences remotePrefs;
    private int operationToken;
    private boolean saving;

    // Last values confirmed by LSPosed.
    private boolean vertical;
    private boolean hideRow;
    private String style = ShadeSwitchPrefs.STYLE_SLIDE;

    private StylePreview preview;
    private StopSlider slider;
    private final TextView[] stopNames = new TextView[3];
    private SwitchRow verticalRow, hideRowRow;
    private TextView styleReason, notice;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activeActivity = this;
        colors = new SettingsColors(this);
        buildContent();
        showConfirmed(false);
        showNotice(getString(R.string.lsposed_service_waiting), false, false);

        ensureServiceListenerRegistered();
        XposedService existing = boundService;
        if (existing != null) loadRemotePreferencesAsync(existing);
    }

    @Override
    protected void onDestroy() {
        operationToken++;
        if (activeActivity == this) activeActivity = null;
        super.onDestroy();
    }

    private static synchronized void ensureServiceListenerRegistered() {
        if (!listenerRegistered) {
            listenerRegistered = true;
            XposedServiceHelper.registerListener(SERVICE_LISTENER);
        }
    }

    private boolean gone() {
        return isFinishing() || isDestroyed();
    }

    private void loadRemotePreferencesAsync(XposedService service) {
        if (gone() || service == null) return;
        int token = ++operationToken;
        remotePrefs = null;
        saving = false;
        showConfirmed(false);
        PREFS_EXECUTOR.execute(() -> {
            try {
                SharedPreferences prefs = service.getRemotePreferences(ShadeSwitchPrefs.PREFS_GROUP);
                boolean loadedVertical = ShadeSwitchPrefs.readVerticalSwipe(prefs);
                boolean loadedHideRow = prefs.getBoolean(ShadeSwitchPrefs.KEY_HIDE_QUICK_QS_ROW, false);
                String loadedStyle = ShadeSwitchPrefs.readStyle(prefs);
                mainHandler.post(() -> {
                    if (gone() || token != operationToken || boundService != service) return;
                    remotePrefs = prefs;
                    vertical = loadedVertical;
                    hideRow = loadedHideRow;
                    style = loadedStyle;
                    showConfirmed(false);
                    if (restartPending) {
                        showNotice(getString(R.string.restart_systemui_to_apply), false, false);
                    } else {
                        notice.setVisibility(View.INVISIBLE);
                    }
                });
            } catch (Throwable error) {
                mainHandler.post(() -> {
                    if (gone() || token != operationToken) return;
                    showNotice(getString(R.string.lsposed_prefs_load_failed), true, false);
                });
            }
        });
    }

    private void onXposedServiceDied() {
        if (gone()) return;
        operationToken++;
        remotePrefs = null;
        saving = false;
        showConfirmed(false);
        showNotice(getString(R.string.lsposed_service_disconnected), true, true);
    }

    private void save(String key, Object desired, Object previous) {
        SharedPreferences prefs = remotePrefs;
        if (prefs == null || saving || desired.equals(previous)) return;
        int token = ++operationToken;
        saving = true; // Taps are ignored until LSPosed answers; dimming everything would flicker.
        PREFS_EXECUTOR.execute(() -> {
            ShadeSwitchPrefs.SaveResult result = ShadeSwitchPrefs.commit(prefs, key, desired, previous);
            mainHandler.post(() -> onSaved(token, key, result));
        });
    }

    private void onSaved(int token, String key, ShadeSwitchPrefs.SaveResult result) {
        if (gone() || token != operationToken) return;
        saving = false;
        boolean styleChange = ShadeSwitchPrefs.KEY_HORIZONTAL_STYLE.equals(key);
        if (styleChange) {
            style = ShadeSwitchPrefs.normalizeStyle((String) result.value);
        } else if (ShadeSwitchPrefs.KEY_VERTICAL_SWIPE.equals(key)) {
            vertical = (Boolean) result.value;
        } else {
            hideRow = (Boolean) result.value;
        }
        showConfirmed(true);
        if (!result.success) {
            showNotice(result.message, true, true);
            return;
        }
        // Gestures are chosen when SystemUI starts; a style is picked up by the running module.
        restartPending |= !styleChange;
        showNotice(getString(restartPending
                ? R.string.restart_systemui_to_apply : R.string.style_applies_next_swipe), false, true);
    }

    private void showConfirmed(boolean animate) {
        boolean ready = remotePrefs != null;
        verticalRow.setChecked(vertical, animate);
        hideRowRow.setChecked(hideRow, animate);
        showStyle(style, animate);
        verticalRow.setEnabled(ready);
        hideRowRow.setEnabled(ready);
        boolean choosable = ready && !vertical;
        preview.setEnabled(choosable);
        slider.setEnabled(choosable);
        for (TextView name : stopNames) {
            name.setAlpha(choosable ? 1f : SwitchRow.DISABLED_ALPHA);
        }
        styleReason.setVisibility(ready && vertical ? View.VISIBLE : View.GONE);
    }

    private void showStyle(String value, boolean animate) {
        int stop = ShadeSwitchPrefs.styleIndex(value);
        slider.setChosen(stop, animate);
        showStopName(stop);
    }

    private void showStopName(int stop) {
        preview.setStyle(PanelStyle.forPreference(ShadeSwitchPrefs.styleAt(stop)));
        for (int i = 0; i < stopNames.length; i++) {
            stopNames[i].setTextColor(i == stop ? colors.primary : colors.secondaryText);
            stopNames[i].setTypeface(i == stop ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private void showNotice(String message, boolean isError, boolean toast) {
        notice.setText(message);
        notice.setTextColor(isError ? colors.error : colors.primary);
        notice.setVisibility(View.VISIBLE);
        if (toast) Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void buildContent() {
        int side = dp(24);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(colors.background);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom);
            return WindowInsets.CONSUMED;
        });

        TextView title = label(R.string.app_name, 32, colors.text);
        title.setAccessibilityHeading(true);
        add(page, title, side, 40, 0);
        notice = label(R.string.lsposed_service_waiting, 14, colors.primary);
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(page, notice, side, 8, 0);

        addSection(page, R.string.section_overlap, side);
        preview = new StylePreview(this, colors);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(200), dp(184));
        previewParams.gravity = Gravity.CENTER_HORIZONTAL;
        previewParams.topMargin = dp(8);
        page.addView(preview, previewParams);
        CharSequence[] names = {getText(R.string.style_slide), getText(R.string.style_reduced),
                getText(R.string.style_stock)};
        slider = new StopSlider(this, colors, getText(R.string.section_overlap), names,
                new StopSlider.Listener() {
                    @Override
                    public void onPreview(int stop) {
                        showStopName(stop);
                    }

                    @Override
                    public void onChosen(int stop) {
                        chooseStyle(ShadeSwitchPrefs.styleAt(stop));
                    }
                });
        add(page, slider, side, 16, 0);
        LinearLayout nameRow = new LinearLayout(this);
        // The slider already announces its value.
        nameRow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        int[] gravity = {Gravity.START, Gravity.CENTER_HORIZONTAL, Gravity.END};
        for (int i = 0; i < names.length; i++) {
            stopNames[i] = label(0, 14, colors.secondaryText);
            stopNames[i].setText(names[i]);
            stopNames[i].setGravity(gravity[i]);
            nameRow.addView(stopNames[i], new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        add(page, nameRow, side, 4, 0);
        styleReason = label(R.string.style_unavailable, 14, colors.secondaryText);
        add(page, styleReason, side, 4, 0);

        addSection(page, R.string.section_gesture, side);
        verticalRow = new SwitchRow(this, colors,
                R.string.vertical_swipe_title, R.string.vertical_swipe_summary, side);
        page.addView(verticalRow, fillWidth());

        addSection(page, R.string.together_style, side);
        hideRowRow = new SwitchRow(this, colors,
                R.string.hide_quick_qs_title, R.string.hide_quick_qs_summary, side);
        LinearLayout.LayoutParams last = fillWidth();
        last.bottomMargin = dp(24);
        page.addView(hideRowRow, last);

        verticalRow.setOnClickListener(view ->
                toggle(verticalRow, ShadeSwitchPrefs.KEY_VERTICAL_SWIPE, vertical));
        hideRowRow.setOnClickListener(view ->
                toggle(hideRowRow, ShadeSwitchPrefs.KEY_HIDE_QUICK_QS_ROW, hideRow));
        setContentView(scroll);
    }

    private void chooseStyle(String desired) {
        if (saving || remotePrefs == null) {
            showStyle(style, true);
            return;
        }
        showStyle(desired, true);
        save(ShadeSwitchPrefs.KEY_HORIZONTAL_STYLE, desired, style);
    }

    private void toggle(SwitchRow row, String key, boolean confirmed) {
        if (saving || remotePrefs == null) return;
        row.setChecked(!confirmed, true);
        save(key, !confirmed, confirmed);
    }

    private void addSection(LinearLayout page, int textRes, int side) {
        TextView section = label(textRes, 14, colors.primary);
        section.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        section.setAccessibilityHeading(true);
        add(page, section, side, 32, 4);
    }

    private TextView label(int textRes, float sp, int color) {
        TextView view = new TextView(this);
        if (textRes != 0) view.setText(textRes);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        return view;
    }

    private void add(LinearLayout page, View view, int side, int topDp, int bottomDp) {
        LinearLayout.LayoutParams params = fillWidth();
        params.setMargins(side, dp(topDp), side, dp(bottomDp));
        page.addView(view, params);
    }

    private static LinearLayout.LayoutParams fillWidth() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
