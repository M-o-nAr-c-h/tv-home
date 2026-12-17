package com.home.tvlauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Every launchable app on the box, alphabetically, in a scrollable grid. */
public class AllAppsActivity extends Activity {

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        android.view.View before = getCurrentFocus();
        return KeySound.after(this, e, before, super.dispatchKeyEvent(e));
    }
    private List<String> built;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int pad = Tiles.dp(this, 64);

        ScrollView sv = new WholeTiles.Column(this);
        sv.setBackgroundColor(0xFF0B0F17);
        sv.setClipChildren(false);
        sv.setClipToPadding(false);
        sv.setFillViewport(true);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, Tiles.dp(this, 40), pad, Tiles.dp(this, 48));
        col.setClipChildren(false);
        col.setClipToPadding(false);

        TextView title = new TextView(this);
        title.setText("All apps");
        title.setTextColor(Color.WHITE);
        Ui.size(title, 34);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = Tiles.dp(this, 24);
        col.addView(title, tlp);

        List<View> tiles = new ArrayList<>();
        int w = Tiles.dp(this, 150), h = Tiles.dp(this, 84);
        built = launchablePackages();
        for (String pkg : built) {
            View t = Tiles.appTile(this, pkg, w, h);
            if (t != null) { AppMenuActivity.attach(t, pkg); tiles.add(t); }
        }
        col.addView(Tiles.grid(this, tiles, 5, Tiles.dp(this, 20)));

        sv.addView(col);
        setContentView(sv);
        if (!tiles.isEmpty()) tiles.get(0).requestFocus();
    }

    private List<String> launchablePackages() {
        PackageManager pm = getPackageManager();
        Map<String, String> byPkg = new LinkedHashMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || byPkg.containsKey(pkg)) continue;
                byPkg.put(pkg, String.valueOf(ri.loadLabel(pm)));
            }
        }
        List<Map.Entry<String, String>> entries = new ArrayList<>(byPkg.entrySet());
        Collections.sort(entries, (a, b) -> a.getValue().compareToIgnoreCase(b.getValue()));
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : entries) out.add(e.getKey());
        return out;
    }

    private final android.content.BroadcastReceiver packages = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) {
            if (built != null && !built.equals(launchablePackages())) recreate();
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        android.content.IntentFilter f = new android.content.IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addDataScheme("package");
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(packages, f, android.content.Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(packages, f);
    }

    @Override
    protected void onStop() {
        super.onStop();
        try { unregisterReceiver(packages); } catch (IllegalArgumentException ignored) { }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // an app was uninstalled (or installed) while this screen was open: rebuild the grid
        if (built != null && !built.equals(launchablePackages())) recreate();
    }
}
