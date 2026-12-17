package com.home.tvlauncher;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

/**
 * An optional app widget from another app, shown view-only on the home screen. It appears only when config.json
 * names one ("widget": "package/.Provider"), that app is installed, and the launcher may bind it (granted once with
 * `adb shell appwidget grantbind --package com.home.tvlauncher`). Otherwise there is simply no widget.
 */
final class WidgetSlot {
    private static final int HOST_ID = 0x7448;
    private static AppWidgetHost host;
    /** The widget view now on screen; the host keeps every view it made, so this one is let go of its screen. */
    private static View shown;

    private WidgetSlot() { }

    private static AppWidgetHost host(Context c) {
        if (host == null) host = new AppWidgetHost(c.getApplicationContext(), HOST_ID);
        return host;
    }

    /** Live updates from the widget's app while the home screen is showing. */
    static void start(Context c) {
        try { host(c).startListening(); } catch (RuntimeException e) { Log.w("TVHome", "widget host: " + e); }
    }

    static void stop(Context c) {
        try { host(c).stopListening(); } catch (RuntimeException ignored) { }
    }

    /**
     * The old screen is going: take the widget off it (else the host's copy keeps the whole old screen in memory),
     * and give back the widget's id if config.json no longer names one.
     */
    static void release(Context c, Config config) {
        detach();
        if (config == null || !config.widget.isEmpty()) return;
        SharedPreferences p = c.getSharedPreferences("state", Context.MODE_PRIVATE);
        int id = p.getInt("widget_id", -1);
        if (id == -1) return;
        try { host(c).deleteAppWidgetId(id); } catch (RuntimeException ignored) { }
        p.edit().remove("widget_id").apply();
    }

    private static void detach() {
        if (shown != null && shown.getParent() instanceof ViewGroup) ((ViewGroup) shown.getParent()).removeView(shown);
        shown = null;
    }

    /** The configured widget as a view that never takes focus, or null when there is none to show. */
    static View create(Activity a, Config config) {
        detach();
        if (config.widget.isEmpty()) return null;
        ComponentName cn = ComponentName.unflattenFromString(config.widget);
        if (cn == null) return null;
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(a);
            AppWidgetProviderInfo info = null;
            for (AppWidgetProviderInfo i : m.getInstalledProviders()) if (cn.equals(i.provider)) info = i;
            if (info == null) return null; // that app isn't installed (or has no such widget)
            AppWidgetHost h = host(a);
            SharedPreferences p = a.getSharedPreferences("state", Context.MODE_PRIVATE);
            int id = p.getInt("widget_id", -1);
            AppWidgetProviderInfo bound = id == -1 ? null : m.getAppWidgetInfo(id);
            if (id != -1 && (bound == null || !cn.equals(bound.provider))) { h.deleteAppWidgetId(id); id = -1; }
            if (id == -1) {
                id = h.allocateAppWidgetId();
                if (!m.bindAppWidgetIdIfAllowed(id, cn)) {
                    h.deleteAppWidgetId(id);
                    Log.w("TVHome", "widget not allowed: run appwidget grantbind for this launcher");
                    return null;
                }
                p.edit().putInt("widget_id", id).apply();
            }
            AppWidgetHostView v = h.createView(a.getApplicationContext(), id, info);
            v.setPadding(0, 0, 0, 0);
            v.setFocusable(false);
            v.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            shown = v;
            return v;
        } catch (RuntimeException e) {
            Log.w("TVHome", "widget: " + e);
            return null;
        }
    }
}
