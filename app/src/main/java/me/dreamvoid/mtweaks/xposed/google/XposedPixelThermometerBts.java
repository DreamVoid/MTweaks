package me.dreamvoid.mtweaks.xposed.google;

import li.lingfeng.ltweaks.lib.XposedLoad;
import me.dreamvoid.mtweaks.prefs.PackageNames;
import me.dreamvoid.mtweaks.utils.Logger;
import me.dreamvoid.mtweaks.xposed.core.FeatureModule;
import me.dreamvoid.mtweaks.xposed.core.Hooks;

/**
 * 强制启用 Pixel 温度计的体温计功能。
 */
@XposedLoad(packages = { PackageNames.PIXEL_HEALTH },
        prefs = "key_pixel_thermometer_force_bts")
public class XposedPixelThermometerBts extends FeatureModule {

    private static final String DEVICE_CONFIG_CLASS = "android.provider.DeviceConfig";
    private static final String SHARED_PREFERENCES_IMPL_CLASS = "android.app.SharedPreferencesImpl";
    private static final String SYSTEM_PROPERTIES_CLASS = "android.os.SystemProperties";

    private static final String DEVICE_CONFIG_NAMESPACE = "device_personalization_services";
    private static final String BTS_ENABLED_FLAG = "Thermometer__bts_enabled";
    private static final String BTS_ACTIVATED_PREF = "is_bts_activated";

    private static final String BUILD_ID_PROPERTY = "ro.build.id";
    private static final String BLOCKED_BUILD_ID_MARKER = "UD1A";
    private static final String REPLACEMENT_BUILD_ID_MARKER = "UU1A";

    @Override
    protected void onLoad() {
        hookBtsFlag();
        hookBtsActivatedPreference();
        hookBuildId();
    }

    // 应用创建特性对象时会缓存这个 DeviceConfig 开关。
    private void hookBtsFlag() {
        try {
            Class<?> deviceConfig = findClass(DEVICE_CONFIG_CLASS);
            Hooks.findAndHookMethod(deviceConfig, "getBoolean",
                    new Class<?>[]{ String.class, String.class, boolean.class }, chain -> {
                        String namespace = (String) chain.getArg(0);
                        String flag = (String) chain.getArg(1);
                        if (DEVICE_CONFIG_NAMESPACE.equals(namespace)
                                && BTS_ENABLED_FLAG.equals(flag)) {
                            return true;
                        }
                        return chain.proceed();
                    });
            Logger.i("Force enabled DeviceConfig flag " + BTS_ENABLED_FLAG);
        } catch (Throwable e) {
            Logger.w("Can't hook DeviceConfig#getBoolean: " + e);
        }
    }

    // 这个偏好决定应用是否启用 BTSActivity 并报告功能可用；不要写入，
    // 关闭开关并重启应用即可恢复隐藏状态。
    private void hookBtsActivatedPreference() {
        try {
            Class<?> preferences = findClass(SHARED_PREFERENCES_IMPL_CLASS);
            Hooks.findAndHookMethod(preferences, "getBoolean",
                    new Class<?>[]{ String.class, boolean.class }, chain -> {
                        if (BTS_ACTIVATED_PREF.equals(chain.getArg(0))) {
                            return true;
                        }
                        return chain.proceed();
                    });
            Logger.i("Force enabled preference " + BTS_ACTIVATED_PREF);
        } catch (Throwable e) {
            Logger.w("Can't hook SharedPreferencesImpl#getBoolean: " + e);
        }
    }

    // 部分版本通过 ro.build.id 中的 UD1A 关闭该功能。
    private void hookBuildId() {
        try {
            Class<?> systemProperties = findClass(SYSTEM_PROPERTIES_CLASS);
            Hooks.findAndHookMethod(systemProperties, "get",
                    new Class<?>[]{ String.class, String.class }, chain -> {
                        Object result = chain.proceed();
                        if (result instanceof String value
                                && BUILD_ID_PROPERTY.equals(chain.getArg(0))
                                && value.contains(BLOCKED_BUILD_ID_MARKER)) {
                            return value.replace(BLOCKED_BUILD_ID_MARKER,
                                    REPLACEMENT_BUILD_ID_MARKER);
                        }
                        return result;
                    });
            Logger.i("Neutralized UD1A build id gate");
        } catch (Throwable e) {
            Logger.w("Can't hook SystemProperties#get: " + e);
        }
    }
}
