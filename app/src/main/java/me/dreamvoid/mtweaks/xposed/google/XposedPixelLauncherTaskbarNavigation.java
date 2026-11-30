package me.dreamvoid.mtweaks.xposed.google;

import li.lingfeng.ltweaks.lib.XposedLoad;
import me.dreamvoid.mtweaks.R;
import me.dreamvoid.mtweaks.prefs.PackageNames;
import me.dreamvoid.mtweaks.prefs.Prefs;
import me.dreamvoid.mtweaks.utils.Logger;
import me.dreamvoid.mtweaks.xposed.core.FeatureModule;

/**
 * 控制 Pixel 启动器是否显示任务栏。
 */
@XposedLoad(packages = {PackageNames.PIXEL_LAUNCHER}, prefs = {},
        uiKeys = "key_pixel_launcher_taskbar_navigation")
public class XposedPixelLauncherTaskbarNavigation extends FeatureModule {

    private static final int MODE_DEFAULT = 0;
    private static final int MODE_FORCE_ENABLE = 1;
    private static final int MODE_FORCE_DISABLE = 2;

    private static final String LAUNCHER_DISPLAY_INFO = "com.android.launcher3.display.LauncherDisplayInfo";
    private static final String WINDOW_BOUNDS = "com.android.launcher3.util.WindowBounds";
    private static final String WINDOW_MANAGER_PROXY = "com.android.launcher3.util.window.WindowManagerProxy";
    private static final String PER_DISPLAY_TASKBAR_RESOURCE = "com.android.launcher3.taskbar.PerDisplayTaskbarResource";

    @Override
    protected void onLoad() {
        int mode = readMode();
        if (mode == MODE_DEFAULT) {
            return;
        }
        boolean forceEnable = mode == MODE_FORCE_ENABLE;
        forceLargeScreenMode(forceEnable);
        forceTaskbarDrawnInProcess(forceEnable);
        if (forceEnable) {
            forceTaskbarEnabled();
        }
    }

    private int readMode() {
        String value = Prefs.getString(R.string.key_pixel_launcher_taskbar_navigation, "0");
        if ("1".equals(value)) {
            return MODE_FORCE_ENABLE;
        }
        if ("2".equals(value)) {
            return MODE_FORCE_DISABLE;
        }
        return MODE_DEFAULT;
    }

    private void forceLargeScreenMode(boolean largeScreen) {
        try {
            Class<?> windowBounds = findClass(WINDOW_BOUNDS);
            findAndHookMethod(LAUNCHER_DISPLAY_INFO, "isLargeScreen",
                    new Class<?>[]{windowBounds}, chain -> largeScreen);
            Logger.i("Forced Pixel Launcher isLargeScreen=" + largeScreen);
        } catch (Throwable e) {
            Logger.w("Can't hook LauncherDisplayInfo#isLargeScreen: " + e);
        }
    }

    private void forceTaskbarDrawnInProcess(boolean drawnInProcess) {
        try {
            findAndHookMethod(WINDOW_MANAGER_PROXY, "isTaskbarDrawnInProcess",
                    new Class<?>[0], chain -> drawnInProcess);
            Logger.i("Forced WindowManagerProxy isTaskbarDrawnInProcess=" + drawnInProcess);
        } catch (Throwable e) {
            Logger.w("Can't hook WindowManagerProxy#isTaskbarDrawnInProcess: " + e);
        }
    }

    private void forceTaskbarEnabled() {
        try {
            findAndHookMethod(PER_DISPLAY_TASKBAR_RESOURCE, "isTaskbarEnabled",
                    new Class<?>[0], chain -> true);
            Logger.i("Forced PerDisplayTaskbarResource isTaskbarEnabled=true");
        } catch (Throwable e) {
            Logger.w("Can't hook PerDisplayTaskbarResource#isTaskbarEnabled: " + e);
        }
    }
}
