package me.dreamvoid.mtweaks.xposed.system;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.service.quicksettings.Tile;
import android.widget.Switch;

import com.android.internal.logging.MetricsLogger;
import com.android.systemui.animation.Expandable;
import com.android.systemui.plugins.ActivityStarter;
import com.android.systemui.plugins.FalsingManager;
import com.android.systemui.plugins.qs.QSTile;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.QsEventLoggerImpl;
import com.android.systemui.qs.logging.QSLogger;
import com.android.systemui.qs.tileimpl.QSTileImpl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;

@SuppressLint("WakelockTimeout")
@SuppressWarnings("deprecation")
public class CaffeineTile extends QSTileImpl<QSTile.BooleanState> {

    private static final String WAKE_LOCK_TAG = "MTweaks:Caffeine";
    private static final int[] DURATIONS_SECONDS = {5 * 60, 10 * 60, 30 * 60, -1};
    private static final int INFINITE_DURATION_INDEX = DURATIONS_SECONDS.length - 1;
    private static final long CLICK_CYCLE_WINDOW_MS = 5000L;
    private static final long TICK_INTERVAL_MS = 1000L;
    private static final Set<CaffeineTile> ACTIVE_TILES =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private final PowerManager.WakeLock mWakeLock;
    private final QSTile.Icon mIcon;
    private final CharSequence mLabel;
    private final CharSequence mContentDescriptionOn;
    private final CharSequence mContentDescriptionOff;
    private final String mInfiniteLabel;
    private final BroadcastReceiver mScreenOffReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                stopCountdownAndRelease();
                refreshState();
            }
        }
    };
    private final Runnable mCountdownTick = new Runnable() {
        @Override
        public void run() {
            onCountdownTick();
        }
    };

    private boolean mReceiverRegistered;
    private boolean mCountdownActive;
    private boolean mInfinite;
    private long mEndTimeElapsed;
    private long mLastClickTime = -1L;
    private int mDurationIndex;

    public CaffeineTile(
            QSHost host,
            QsEventLoggerImpl uiEventLogger,
            Looper backgroundLooper,
            Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger,
            Drawable icon,
            CharSequence label,
            CharSequence contentDescriptionOn,
            CharSequence contentDescriptionOff,
            String infiniteLabel) {
        super(host, uiEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger);
        mWakeLock = mContext.getSystemService(PowerManager.class).newWakeLock(
                PowerManager.FULL_WAKE_LOCK, WAKE_LOCK_TAG);
        mWakeLock.setReferenceCounted(false);
        mIcon = new DrawableIcon(icon);
        mLabel = label;
        mContentDescriptionOn = contentDescriptionOn;
        mContentDescriptionOff = contentDescriptionOff;
        mInfiniteLabel = infiniteLabel;
        ACTIVE_TILES.add(this);
    }

    public static void shutdownAll() {
        List<CaffeineTile> tiles;
        synchronized (ACTIVE_TILES) {
            tiles = new ArrayList<>(ACTIVE_TILES);
        }
        for (CaffeineTile tile : tiles) {
            tile.shutdownInternal();
        }
        ACTIVE_TILES.clear();
    }

    @Override
    public QSTile.BooleanState newTileState() {
        return new QSTile.BooleanState();
    }

    @Override
    public void handleInitialize() {
        super.handleInitialize();
        if (mReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mContext.registerReceiver(mScreenOffReceiver, filter, null, mHandler,
                    Context.RECEIVER_NOT_EXPORTED);
        } else {
            mContext.registerReceiver(mScreenOffReceiver, filter, null, mHandler);
        }
        mReceiverRegistered = true;
    }

    @Override
    public void handleDestroy() {
        shutdownInternal();
        super.handleDestroy();
    }

    @Override
    public void handleSetListening(boolean listening) {
    }

    @Override
    public void handleClick(Expandable expandable) {
        long now = SystemClock.elapsedRealtime();
        if (mWakeLock.isHeld() && mLastClickTime != -1L
                && now - mLastClickTime < CLICK_CYCLE_WINDOW_MS) {
            mDurationIndex++;
            if (mDurationIndex >= DURATIONS_SECONDS.length) {
                mDurationIndex = -1;
                stopCountdownAndRelease();
            } else {
                startCountdown(DURATIONS_SECONDS[mDurationIndex]);
                if (!mWakeLock.isHeld()) {
                    mWakeLock.acquire();
                }
            }
        } else if (mWakeLock.isHeld()) {
            stopCountdownAndRelease();
        } else {
            mWakeLock.acquire();
            mDurationIndex = 0;
            startCountdown(DURATIONS_SECONDS[mDurationIndex]);
        }
        mLastClickTime = SystemClock.elapsedRealtime();
        refreshState();
    }

    @Override
    public void handleLongClick(Expandable expandable) {
        if (mWakeLock.isHeld()) {
            if (mDurationIndex == INFINITE_DURATION_INDEX) {
                return;
            }
        } else {
            mWakeLock.acquire();
        }
        mDurationIndex = INFINITE_DURATION_INDEX;
        startCountdown(DURATIONS_SECONDS[INFINITE_DURATION_INDEX]);
        refreshState();
    }

    @Override
    public Intent getLongClickIntent() {
        return null;
    }

    @Override
    public CharSequence getTileLabel() {
        return mLabel;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public void handleUpdateState(QSTile.BooleanState state, Object arg) {
        state.value = mWakeLock.isHeld();
        state.icon = mIcon;
        state.label = mLabel;
        state.handlesLongClick = true;
        state.expandedAccessibilityClassName = Switch.class.getName();
        if (state.value) {
            state.secondaryLabel = formatRemainingTime();
            state.contentDescription = mContentDescriptionOn;
            state.state = Tile.STATE_ACTIVE;
        } else {
            state.secondaryLabel = null;
            state.contentDescription = mContentDescriptionOff;
            state.state = Tile.STATE_INACTIVE;
        }
    }

    private void startCountdown(int durationSeconds) {
        stopCountdown();
        if (durationSeconds == -1) {
            mInfinite = true;
            mEndTimeElapsed = -1L;
            return;
        }
        mInfinite = false;
        mEndTimeElapsed = SystemClock.elapsedRealtime() + durationSeconds * 1000L;
        mCountdownActive = true;
        if (mHandler != null) {
            mHandler.postDelayed(mCountdownTick, TICK_INTERVAL_MS);
        }
    }

    private void stopCountdown() {
        mCountdownActive = false;
        if (mHandler != null) {
            mHandler.removeCallbacks(mCountdownTick);
        }
    }

    private void stopCountdownAndRelease() {
        stopCountdown();
        mInfinite = false;
        mEndTimeElapsed = -1L;
        if (mWakeLock != null && mWakeLock.isHeld()) {
            mWakeLock.release();
        }
    }

    private void onCountdownTick() {
        if (!mCountdownActive || mInfinite) {
            return;
        }
        long remainingMs = mEndTimeElapsed - SystemClock.elapsedRealtime();
        if (remainingMs <= 0) {
            stopCountdownAndRelease();
            refreshState();
            return;
        }
        refreshState();
        if (mHandler != null) {
            mHandler.postDelayed(mCountdownTick, Math.min(TICK_INTERVAL_MS, remainingMs));
        }
    }

    private String formatRemainingTime() {
        if (mInfinite) {
            return mInfiniteLabel;
        }
        long remainingMs = mEndTimeElapsed - SystemClock.elapsedRealtime();
        if (remainingMs < 0) {
            remainingMs = 0;
        }
        int seconds = (int) ((remainingMs + 999L) / 1000L);
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60 % 60, seconds % 60);
    }

    private void shutdownInternal() {
        stopCountdownAndRelease();
        if (mReceiverRegistered) {
            mReceiverRegistered = false;
            try {
                mContext.unregisterReceiver(mScreenOffReceiver);
            } catch (Throwable ignored) {
            }
        }
        ACTIVE_TILES.remove(this);
    }
}
