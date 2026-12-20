package me.dreamvoid.mtweaks.xposed.google;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import li.lingfeng.ltweaks.lib.XposedLoad;
import me.dreamvoid.mtweaks.R;
import me.dreamvoid.mtweaks.prefs.PackageNames;
import me.dreamvoid.mtweaks.prefs.Prefs;
import me.dreamvoid.mtweaks.utils.Logger;
import me.dreamvoid.mtweaks.xposed.core.FeatureModule;
import me.dreamvoid.mtweaks.xposed.core.Reflect;

/**
 * 启用“文件”的 LauncherActivity 别名，使其在桌面显示图标。
 */
@XposedLoad(packages = PackageNames.GOOGLE_DOCUMENTS_UI,
        prefs = {},
        uiKeys = "key_documentsui_show_launcher_icon")
public class XposedDocumentsUiShowLauncherIcon extends FeatureModule {

    private static final String LAUNCHER_ALIAS = "com.android.documentsui.LauncherActivity";

    @Override
    protected void onLoad() {
        // 必须始终加载，关闭开关时才能把组件状态恢复为默认。
        findAndHookMethod("android.app.Application", "onCreate", new Class<?>[0], chain -> {
            Object result = chain.proceed();
            Object app = chain.getThisObject();
            if (app instanceof Context context) {
                applyLauncherIconState(context);
            }
            return result;
        });
        Context context = currentApplication();
        if (context != null) {
            applyLauncherIconState(context);
        }
        Logger.i("Hooked Application#onCreate for DocumentsUI launcher icon");
    }

    private Context currentApplication() {
        try {
            Class<?> activityThread = findClass("android.app.ActivityThread");
            Object app = Reflect.callStaticMethod(activityThread, "currentApplication");
            if (app instanceof Context context) {
                return context;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void applyLauncherIconState(Context context) {
        try {
            boolean enabled = Prefs.getBoolean(R.string.key_documentsui_show_launcher_icon, false);
            int desired = enabled
                    ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
            ComponentName component = new ComponentName(
                    PackageNames.GOOGLE_DOCUMENTS_UI, LAUNCHER_ALIAS);
            PackageManager packageManager = context.getPackageManager();
            int current = packageManager.getComponentEnabledSetting(component);
            if (current == desired) {
                return;
            }
            packageManager.setComponentEnabledSetting(
                    component, desired, PackageManager.DONT_KILL_APP);
            Logger.i("Set DocumentsUI launcher alias state to " + desired);
        } catch (Throwable e) {
            Logger.w("Can't update DocumentsUI launcher alias state: " + e);
        }
    }
}
