package com.android.systemui.qs.tileimpl;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;

import com.android.internal.logging.MetricsLogger;
import com.android.systemui.animation.Expandable;
import com.android.systemui.plugins.ActivityStarter;
import com.android.systemui.plugins.FalsingManager;
import com.android.systemui.plugins.qs.QSTile;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.QsEventLoggerImpl;
import com.android.systemui.qs.logging.QSLogger;

public abstract class QSTileImpl<TState extends QSTile.State> {

    public final QSHost mHost;
    public final Context mContext;
    public final H mHandler;
    public final Handler mUiHandler;

    public QSTileImpl(
            QSHost host,
            QsEventLoggerImpl uiEventLogger,
            Looper backgroundLooper,
            Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger) {
        mHost = host;
        mContext = null;
        mHandler = null;
        mUiHandler = mainHandler;
    }

    public abstract TState newTileState();

    public abstract void handleClick(Expandable expandable);

    public abstract void handleUpdateState(TState state, Object arg);

    public abstract Intent getLongClickIntent();

    public abstract CharSequence getTileLabel();

    public void handleLongClick(Expandable expandable) {
    }

    public void handleSecondaryClick(Expandable expandable) {
    }

    public void handleSetListening(boolean listening) {
    }

    public void handleInitialize() {
    }

    public void handleDestroy() {
    }

    public boolean isAvailable() {
        return true;
    }

    public final void refreshState() {
    }

    public final void refreshState(Object arg) {
    }

    public String getTileSpec() {
        return null;
    }

    public void setTileSpec(String tileSpec) {
    }

    public TState getState() {
        return null;
    }

    public class H extends Handler {
    }

    public static class DrawableIcon extends QSTile.Icon {
        public DrawableIcon(Drawable drawable) {
        }

        @Override
        public Drawable getDrawable(Context context) {
            return null;
        }
    }
}
