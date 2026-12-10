/*
 * GammaOS per-game resolution picker.
 *
 * Lists launchable apps with their icons; a search field filters the list.
 * Tapping an app cycles its render resolution (native, ~900p, ~720p, 540p)
 * through GameManager's custom game mode downscaling. "Set shown apps"
 * applies one resolution to every app currently shown (bulk action).
 * Picked apps are kept in Settings.Global "gammaos_scaled_packages"
 * ("pkg:scale,..."), which GameManagerService also reads to accept apps that
 * do not declare themselves as games. A change applies the next time the
 * app starts, so changed apps are stopped.
 */

package com.gammaos.resolution;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.GameManager;
import android.app.GameModeConfiguration;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class GameResolutionActivity extends Activity {

    private static final String KEY = "gammaos_scaled_packages";
    private static final float[] SCALES = {1f, 0.85f, 0.65f, 0.5f};
    private static final String[] NAMES = {"Native", "~900p", "~720p", "540p"};

    private static final class App {
        final String pkg;
        final String label;
        final ResolveInfo info;
        Drawable icon; // loaded on first display

        App(String pkg, String label, ResolveInfo info) {
            this.pkg = pkg;
            this.label = label;
            this.info = info;
        }
    }

    private final List<App> mAll = new ArrayList<>();
    private final List<App> mShown = new ArrayList<>();
    private Map<String, Float> mScales;
    private BaseAdapter mAdapter;
    private int mIconPx;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Per-game resolution");
        mIconPx = dp(40);

        PackageManager pm = getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(launcher, 0)) {
            String pkg = ri.activityInfo.packageName;
            boolean dup = false;
            for (App a : mAll) dup |= a.pkg.equals(pkg);
            if (!dup) mAll.add(new App(pkg, ri.loadLabel(pm).toString(), ri));
        }
        mAll.sort((a, b) -> a.label.compareToIgnoreCase(b.label));
        mShown.addAll(mAll);
        mScales = load();

        EditText search = new EditText(this);
        search.setHint("Search apps");
        search.setSingleLine(true);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                filter(s.toString());
            }
        });

        Button bulk = new Button(this);
        bulk.setText("Set shown apps…");
        bulk.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Set " + mShown.size() + " shown apps to")
                .setItems(NAMES, (d, which) -> apply(new ArrayList<>(mShown), which))
                .show());

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setPadding(dp(8), dp(8), dp(8), 0);
        top.addView(search, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(bulk);

        ListView list = new ListView(this);
        mAdapter = new BaseAdapter() {
            @Override public int getCount() { return mShown.size(); }
            @Override public Object getItem(int pos) { return mShown.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                return bindRow(mShown.get(pos), convert);
            }
        };
        list.setAdapter(mAdapter);
        list.setOnItemClickListener((parent, view, pos, id) -> {
            App app = mShown.get(pos);
            apply(List.of(app), (indexOf(mScales.get(app.pkg)) + 1) % SCALES.length);
        });

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(top);
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private View bindRow(App app, View convert) {
        LinearLayout row = (LinearLayout) convert;
        if (row == null) {
            row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(8), dp(16), dp(8));
            ImageView icon = new ImageView(this);
            row.addView(icon, new LinearLayout.LayoutParams(mIconPx, mIconPx));
            TextView label = new TextView(this);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            label.setPadding(dp(16), 0, 0, 0);
            row.addView(label, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView scale = new TextView(this);
            scale.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            row.addView(scale);
        }
        if (app.icon == null) app.icon = app.info.loadIcon(getPackageManager());
        ((ImageView) row.getChildAt(0)).setImageDrawable(app.icon);
        ((TextView) row.getChildAt(1)).setText(app.label);
        ((TextView) row.getChildAt(2)).setText(NAMES[indexOf(mScales.get(app.pkg))]);
        return row;
    }

    private void filter(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        mShown.clear();
        for (App a : mAll) {
            if (q.isEmpty() || a.label.toLowerCase(Locale.ROOT).contains(q)
                    || a.pkg.toLowerCase(Locale.ROOT).contains(q)) {
                mShown.add(a);
            }
        }
        mAdapter.notifyDataSetChanged();
    }

    /** Sets every app in {@code apps} to resolution {@code idx} (index into SCALES). */
    private void apply(Collection<App> apps, int idx) {
        GameManager gm = getSystemService(GameManager.class);
        ActivityManager am = getSystemService(ActivityManager.class);
        List<String> changed = new ArrayList<>();
        for (App a : apps) {
            if (indexOf(mScales.get(a.pkg)) != idx) changed.add(a.pkg);
        }
        if (changed.isEmpty()) return;

        if (idx == 0) {
            // Reset while the apps still count as games, then forget them.
            for (String pkg : changed) gm.setGameMode(pkg, GameManager.GAME_MODE_STANDARD);
            for (String pkg : changed) mScales.remove(pkg);
            save(mScales);
        } else {
            for (String pkg : changed) mScales.put(pkg, SCALES[idx]);
            save(mScales); // first, so GameManagerService accepts the apps
            GameModeConfiguration config =
                    new GameModeConfiguration.Builder().setScalingFactor(SCALES[idx]).build();
            for (String pkg : changed) {
                gm.updateCustomGameModeConfiguration(pkg, config);
                gm.setGameMode(pkg, GameManager.GAME_MODE_CUSTOM);
            }
        }
        for (String pkg : changed) am.forceStopPackage(pkg);
        mAdapter.notifyDataSetChanged();
    }

    private Map<String, Float> load() {
        Map<String, Float> map = new LinkedHashMap<>();
        String raw = Settings.Global.getString(getContentResolver(), KEY);
        if (raw == null || raw.isEmpty()) return map;
        for (String entry : raw.split(",")) {
            int i = entry.lastIndexOf(':');
            if (i <= 0) continue;
            try {
                map.put(entry.substring(0, i), Float.parseFloat(entry.substring(i + 1)));
            } catch (NumberFormatException ignored) {
            }
        }
        return map;
    }

    private void save(Map<String, Float> map) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Float> e : map.entrySet()) {
            if (sb.length() > 0) sb.append(',');
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        Settings.Global.putString(getContentResolver(), KEY, sb.toString());
    }

    private static int indexOf(Float scale) {
        if (scale == null) return 0;
        for (int i = 0; i < SCALES.length; i++) {
            if (Math.abs(SCALES[i] - scale) < 0.01f) return i;
        }
        return 0;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
