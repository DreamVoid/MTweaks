package me.dreamvoid.mtweaks.xposed.system;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import li.lingfeng.ltweaks.lib.XposedLoad;
import me.dreamvoid.mtweaks.prefs.PackageNames;
import me.dreamvoid.mtweaks.utils.Logger;
import me.dreamvoid.mtweaks.xposed.core.FeatureModule;
import me.dreamvoid.mtweaks.xposed.core.Reflect;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 在状态栏滑动调节屏幕亮度。
 */
@XposedLoad(packages = PackageNames.SYSTEMUI, prefs = "key_system_status_bar_brightness_control")
public class XposedStatusBarBrightness extends FeatureModule {

    private static final String STATUS_BAR_WINDOW_VIEW = "com.android.systemui.statusbar.window.StatusBarWindowView";
    private static final String SHADE_INTERACTOR = "com.android.systemui.shade.domain.interactor.ShadeInteractorImpl";
    private static final String[] LONG_PRESS_CONSUMERS = {
            "com.android.systemui.shade.ShadeSurfaceImpl",
            "com.android.systemui.shade.NotificationPanelViewController"
    };
    private static final float BRIGHTNESS_CONTROL_PADDING = 0.15f;
    private static final long BRIGHTNESS_CONTROL_LONG_PRESS_TIMEOUT = 750;
    private static final int BRIGHTNESS_CONTROL_HORIZONTAL_SLOP_MULTIPLIER = 4;
    private static final int BRIGHTNESS_CONTROL_EXTENDED_HORIZONTAL_SLOP_MULTIPLIER = 6;
    private static final float BRIGHTNESS_CONTROL_STRICT_DIRECTION_RATIO = 3f;
    // HLG 亮度曲线，和系统亮度滑块使用的 BrightnessUtils 保持一致。
    private static final float HLG_R = 0.5f;
    private static final float HLG_A = 0.17883277f;
    private static final float HLG_B = 0.28466892f;
    private static final float HLG_C = 0.55991073f;

    private Handler mHandler;
    private ExecutorService mExecutor;
    private DisplayManager mDisplayManager;
    private Runnable mLongPressRunnable;
    private boolean mArmed;
    private boolean mActive;
    private boolean mSuppressStatusBarLongPress;
    private volatile boolean mFailureLogged;
    private int mLastBrightnessSetting = -1;
    private int mOriginalBrightnessSetting = -1;
    private float mBrightnessMinimum;
    private float mBrightnessMaximum = 1f;
    private int mInitialTouchX;
    private int mInitialTouchY;
    private int mTouchSlop;
    private int mStatusBarHeight;
    private int mStatusBarHeightId = -1;
    private int mDisplayId = -1;

    @Override
    protected void onLoad() {
        mHandler = new Handler(Looper.getMainLooper());
        mExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "MTweaksBrightness");
            thread.setDaemon(true);
            return thread;
        });
        hookStatusBarTouch();
        hookStatusBarLongPress();
    }

    private void hookStatusBarTouch() {
        Class<?> viewGroup;
        try {
            viewGroup = findClass("android.view.ViewGroup");
        } catch (Throwable e) {
            Logger.w("StatusBarBrightness: ViewGroup not found: " + e);
            return;
        }
        int hooks = hookAllMethods(viewGroup, "dispatchTouchEvent", chain -> {
            Object self = chain.getThisObject();
            Object arg = chain.getArg(0);
            if (!(self instanceof View view) || !(arg instanceof MotionEvent event)
                    || !STATUS_BAR_WINDOW_VIEW.equals(view.getClass().getName())) {
                return chain.proceed();
            }
            if (handleTouch(view, event)) {
                return true;
            }
            Object result = chain.proceed();
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                resetGesture();
            }
            return result;
        }).size();
        if (hooks == 0) {
            Logger.w("StatusBarBrightness: ViewGroup.dispatchTouchEvent not hooked");
        } else {
            Logger.i("StatusBarBrightness: hooked ViewGroup.dispatchTouchEvent for " + STATUS_BAR_WINDOW_VIEW);
        }
    }

    private void hookStatusBarLongPress() {
        try {
            Class<?> interactor = findClass(SHADE_INTERACTOR);
            int hooks = hookAllMethods(interactor, "expandNotificationsShade", chain -> {
                Object reason = chain.getArg(0);
                if (mSuppressStatusBarLongPress && reason instanceof String text
                        && text.contains("onStatusBarLongPressed")) {
                    return null;
                }
                return chain.proceed();
            }).size();
            if (hooks == 0) {
                Logger.w("StatusBarBrightness: expandNotificationsShade not found in " + SHADE_INTERACTOR);
            } else {
                Logger.i("StatusBarBrightness: hooked " + SHADE_INTERACTOR + ".expandNotificationsShade");
            }
        } catch (Throwable e) {
            Logger.w("StatusBarBrightness: " + SHADE_INTERACTOR + " not found: " + e);
        }
        for (String className : LONG_PRESS_CONSUMERS) {
            try {
                Class<?> clazz = findClass(className);
                int hooks = hookAllMethods(clazz, "onStatusBarLongPress", chain -> {
                    if (mSuppressStatusBarLongPress) {
                        return null;
                    }
                    return chain.proceed();
                }).size();
                if (hooks == 0) {
                    Logger.w("StatusBarBrightness: onStatusBarLongPress not found in " + className);
                } else {
                    Logger.i("StatusBarBrightness: hooked " + className + ".onStatusBarLongPress");
                }
            } catch (Throwable e) {
                Logger.w("StatusBarBrightness: " + className + " not found: " + e);
            }
        }
    }

    private boolean handleTouch(View view, MotionEvent event) {
        if (mHandler == null) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            mStatusBarHeight = getStatusBarHeight(view.getContext());
            resetGesture();
            if (event.getPointerCount() != 1
                    || event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER
                    || !view.isShown()
                    || view.getWindowVisibility() != View.VISIBLE
                    || view.getWidth() <= 0
                    || mStatusBarHeight <= 0
                    || event.getY() < 0
                    || event.getY() >= mStatusBarHeight) {
                return false;
            }
            mArmed = true;
            mSuppressStatusBarLongPress = true;
            mInitialTouchX = (int) event.getX();
            mInitialTouchY = (int) event.getY();
            mTouchSlop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
            refreshBrightnessRange(view);
            mOriginalBrightnessSetting = getBrightnessSetting(view.getContext());
            mLongPressRunnable = () -> onLongPress(view);
            mHandler.postDelayed(mLongPressRunnable, BRIGHTNESS_CONTROL_LONG_PRESS_TIMEOUT);
            return false;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            if (mActive) {
                restoreBrightness();
            }
            resetGesture();
            return false;
        }
        if (!mArmed) {
            return false;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            int x = (int) event.getX();
            int y = (int) event.getY();
            if (mActive) {
                adjustBrightness(view, x);
                return true;
            }
            int dx = Math.abs(x - mInitialTouchX);
            int dy = Math.abs(y - mInitialTouchY);
            // 只有明显向下拉出状态栏且纵向占优时才交给通知栏，小的下移不取消亮度手势。
            if (dy > mStatusBarHeight && dy > dx) {
                mArmed = false;
                mSuppressStatusBarLongPress = false;
                cancelLongPress();
                return false;
            }
            // 横滑达到一定距离后再进入亮度调节；如果有明显下移，必须横向远多于纵向。
            boolean verticalClean = dy <= mTouchSlop;
            boolean decisiveHorizontal = dx > mTouchSlop * BRIGHTNESS_CONTROL_EXTENDED_HORIZONTAL_SLOP_MULTIPLIER
                    && dx > dy * BRIGHTNESS_CONTROL_STRICT_DIRECTION_RATIO;
            if (dx > mTouchSlop * BRIGHTNESS_CONTROL_HORIZONTAL_SLOP_MULTIPLIER
                    && (verticalClean || decisiveHorizontal)) {
                mActive = true;
                cancelLongPress();
                adjustBrightness(view, x);
                return true;
            }
            // 明显的竖向移动只取消长按，不取消整个亮度手势。
            if (dy > mTouchSlop * 3) {
                cancelLongPress();
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean consume = mActive;
            if (mActive) {
                if (action == MotionEvent.ACTION_UP) {
                    // 用抬手位置再做一次，避免最后一次 MOVE 落后于手指。
                    adjustBrightness(view, (int) event.getX());
                    persistBrightness(view.getContext());
                } else {
                    restoreBrightness();
                }
            }
            resetGesture();
            return consume;
        }
        return false;
    }

    private void onLongPress(View view) {
        if (mHandler == null || !mArmed || mActive) {
            return;
        }
        if (!view.isAttachedToWindow()) {
            resetGesture();
            return;
        }
        mActive = true;
        mSuppressStatusBarLongPress = true;
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        adjustBrightness(view, mInitialTouchX);
    }

    private void adjustBrightness(View view, int x) {
        if (mDisplayManager == null) {
            mDisplayManager = view.getContext().getSystemService(DisplayManager.class);
        }
        if (mDisplayManager == null) {
            return;
        }
        if (mDisplayId < 0) {
            Display display = view.getDisplay();
            mDisplayId = display != null ? display.getDisplayId() : Display.DEFAULT_DISPLAY;
        }
        int width = view.getWidth();
        if (width <= 0) {
            return;
        }
        float raw = (float) x / width;
        float padded = Math.min(1f - BRIGHTNESS_CONTROL_PADDING,
                Math.max(BRIGHTNESS_CONTROL_PADDING, raw));
        float value = (padded - BRIGHTNESS_CONTROL_PADDING) / (1f - 2f * BRIGHTNESS_CONTROL_PADDING);
        value = Math.max(0f, Math.min(1f, value));
        setBrightness(value);
    }

    private void refreshBrightnessRange(View view) {
        mBrightnessMinimum = 0f;
        mBrightnessMaximum = 1f;
        if (Build.VERSION.SDK_INT < 34) {
            return;
        }
        Display display = view.getDisplay();
        if (display == null) {
            return;
        }
        try {
            Object info = Reflect.callMethod(display, "getBrightnessInfo");
            if (info != null) {
                float minimum = (Float) Reflect.getObjectField(info, "brightnessMinimum");
                float maximum = (Float) Reflect.getObjectField(info, "brightnessMaximum");
                if (maximum > minimum) {
                    mBrightnessMinimum = minimum;
                    mBrightnessMaximum = maximum;
                }
            }
        } catch (Throwable ignored) {
            // 读不到范围时使用 0~1，至少保持可用。
        }
    }

    private void setBrightness(float gamma) {
        // 亮度滑块使用 setTemporaryBrightness，和滑动亮度条一样能立即反馈。
        float normalized = Math.max(0f, Math.min(1f, gamma));
        float ret;
        if (normalized <= HLG_R) {
            ret = (normalized / HLG_R) * (normalized / HLG_R);
        } else {
            ret = (float) Math.exp((normalized - HLG_C) / HLG_A) + HLG_B;
        }
        ret = Math.max(0f, Math.min(12f, ret)) / 12f;
        float linear = mBrightnessMinimum + (mBrightnessMaximum - mBrightnessMinimum) * ret;
        // SCREEN_BRIGHTNESS 的 1~255 对应亮度 (value - 1) / 254，
        // 滑动与持久化必须使用同一量化值，否则松手会差 1/254。
        int step = Math.max(0, Math.min(254, Math.round(linear * 254f)));
        mLastBrightnessSetting = step + 1;
        linear = step / 254f;
        try {
            Reflect.callMethod(mDisplayManager, "setTemporaryBrightness", mDisplayId, linear);
        } catch (Throwable e) {
            logFailure("setTemporaryBrightness", e);
            if (Build.VERSION.SDK_INT >= 37) {
                try {
                    mDisplayManager.setBrightness(mDisplayId, gamma * 100f,
                            DisplayManager.BRIGHTNESS_UNIT_PERCENTAGE);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private int getBrightnessSetting(Context context) {
        try {
            return Settings.System.getInt(context.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS, -1);
        } catch (Throwable e) {
            return -1;
        }
    }

    private void restoreBrightness() {
        if (mOriginalBrightnessSetting <= 0 || mDisplayManager == null) {
            return;
        }
        float linear = (mOriginalBrightnessSetting - 1) / 254f;
        linear = Math.max(mBrightnessMinimum, Math.min(mBrightnessMaximum, linear));
        try {
            Reflect.callMethod(mDisplayManager, "setTemporaryBrightness", mDisplayId, linear);
        } catch (Throwable ignored) {
        }
    }

    private void persistBrightness(Context context) {
        if (mLastBrightnessSetting < 0) {
            return;
        }
        putSetting(context, Settings.System.SCREEN_BRIGHTNESS, mLastBrightnessSetting);
    }

    private int getStatusBarHeight(Context context) {
        if (mStatusBarHeight <= 0) {
            if (mStatusBarHeightId < 0) {
                mStatusBarHeightId = context.getResources().getIdentifier(
                        "status_bar_height", "dimen", "android");
            }
            if (mStatusBarHeightId > 0) {
                mStatusBarHeight = context.getResources().getDimensionPixelSize(mStatusBarHeightId);
            }
        }
        return mStatusBarHeight;
    }

    private void putSetting(Context context, String key, int value) {
        ExecutorService executor = mExecutor;
        if (executor == null) {
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    Settings.System.putInt(context.getContentResolver(), key, value);
                } catch (Throwable e) {
                    logFailure("putSetting " + key, e);
                }
            });
        } catch (Throwable ignored) {
            // 模块卸载后 executor 已关闭。
        }
    }

    private void cancelLongPress() {
        if (mLongPressRunnable != null && mHandler != null) {
            mHandler.removeCallbacks(mLongPressRunnable);
        }
        mLongPressRunnable = null;
    }

    private void resetGesture() {
        mArmed = false;
        mActive = false;
        mSuppressStatusBarLongPress = false;
        mLastBrightnessSetting = -1;
        mOriginalBrightnessSetting = -1;
        cancelLongPress();
    }

    private void logFailure(String operation, Throwable e) {
        if (mFailureLogged) {
            return;
        }
        mFailureLogged = true;
        Logger.w("StatusBarBrightness: " + operation + " failed: " + e);
    }

    @Override
    protected void onUnload() {
        resetGesture();
        mHandler = null;
        ExecutorService executor = mExecutor;
        mExecutor = null;
        if (executor != null) {
            executor.shutdownNow();
        }
        mDisplayManager = null;
    }
}
