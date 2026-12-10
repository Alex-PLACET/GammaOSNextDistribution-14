/*
 * GammaOS Resolution Quick Settings Tile
 *
 * Toggles the built-in display between its native resolution and 720p
 * (short side 720 px), scaling density by the same factor so the UI keeps
 * its size. Uses the same window manager overrides as `wm size` / `wm density`,
 * which persist across reboots.
 */

package com.android.systemui.qs.tiles;

import static com.android.internal.logging.MetricsLogger.VIEW_UNKNOWN;

import android.content.Intent;
import android.graphics.Point;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.os.UserHandle;
import android.service.quicksettings.Tile;
import android.util.Log;
import android.view.Display;
import android.view.IWindowManager;
import android.view.View;
import android.view.WindowManagerGlobal;

import androidx.annotation.Nullable;

import com.android.internal.logging.MetricsLogger;
import com.android.systemui.R;
import com.android.systemui.dagger.qualifiers.Background;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.plugins.ActivityStarter;
import com.android.systemui.plugins.FalsingManager;
import com.android.systemui.plugins.qs.QSTile.BooleanState;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.QsEventLogger;
import com.android.systemui.qs.logging.QSLogger;
import com.android.systemui.qs.tileimpl.QSTileImpl;
import com.android.systemui.qs.tileimpl.QSTileImpl.ResourceIcon;

import javax.inject.Inject;

public class GammaResolutionTile extends QSTileImpl<BooleanState> {

    public static final String TILE_SPEC = "gammaresolution";

    private static final String TAG = "GammaResolutionTile";
    private static final int LOW_SHORT_SIDE = 720;

    private final IWindowManager mWm = WindowManagerGlobal.getWindowManagerService();

    @Inject
    public GammaResolutionTile(
            QSHost host,
            QsEventLogger qsEventLogger,
            @Background Looper backgroundLooper,
            @Main Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger
    ) {
        super(host, qsEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger);
    }

    @Override
    public BooleanState newTileState() {
        return new BooleanState();
    }

    @Override
    protected void handleSetListening(boolean listening) {
        super.handleSetListening(listening);
        if (listening) refreshState();
    }

    /** True when a size override smaller than the panel is active. */
    private boolean isLowRes() {
        try {
            Point initial = new Point(), base = new Point();
            mWm.getInitialDisplaySize(Display.DEFAULT_DISPLAY, initial);
            mWm.getBaseDisplaySize(Display.DEFAULT_DISPLAY, base);
            return Math.min(base.x, base.y) < Math.min(initial.x, initial.y);
        } catch (RemoteException e) {
            return false;
        }
    }

    @Override
    protected void handleClick(@Nullable View view) {
        try {
            if (isLowRes()) {
                mWm.clearForcedDisplaySize(Display.DEFAULT_DISPLAY);
                mWm.clearForcedDisplayDensityForUser(Display.DEFAULT_DISPLAY, UserHandle.USER_CURRENT);
            } else {
                Point initial = new Point();
                mWm.getInitialDisplaySize(Display.DEFAULT_DISPLAY, initial);
                int shortSide = Math.min(initial.x, initial.y);
                if (shortSide <= LOW_SHORT_SIDE) return; // panel already 720p or lower
                int w = Math.round((float) initial.x * LOW_SHORT_SIDE / shortSide);
                int h = Math.round((float) initial.y * LOW_SHORT_SIDE / shortSide);
                int density = Math.round((float) mWm.getInitialDisplayDensity(Display.DEFAULT_DISPLAY)
                        * LOW_SHORT_SIDE / shortSide);
                mWm.setForcedDisplaySize(Display.DEFAULT_DISPLAY, w, h);
                mWm.setForcedDisplayDensityForUser(Display.DEFAULT_DISPLAY, density,
                        UserHandle.USER_CURRENT);
            }
        } catch (RemoteException e) {
            Log.e(TAG, "Failed to change display size", e);
        }
        refreshState();
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        final boolean low = isLowRes();
        state.label = mContext.getString(R.string.quick_settings_resolution_label);
        state.secondaryLabel = low ? "720p" : "1080p";
        state.icon = ResourceIcon.get(low ? R.drawable.ic_add_circle : R.drawable.ic_qs_circle);
        state.value = !low;
        state.state = low ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE;
        state.contentDescription = state.label + " " + state.secondaryLabel;
    }

    @Override
    public Intent getLongClickIntent() {
        // Long-press: per-game resolution picker (default handleLongClick starts it).
        return new Intent().setClassName("com.gammaos.resolution",
                "com.gammaos.resolution.GameResolutionActivity");
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_resolution_label);
    }

    @Override
    public int getMetricsCategory() {
        return VIEW_UNKNOWN;
    }
}
