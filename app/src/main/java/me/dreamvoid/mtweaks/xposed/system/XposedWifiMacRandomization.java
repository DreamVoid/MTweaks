package me.dreamvoid.mtweaks.xposed.system;

import android.content.Context;
import android.content.res.Resources;
import android.os.Build;
import android.provider.Settings;
import android.widget.Spinner;
import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedInterface.Hooker;
import li.lingfeng.ltweaks.lib.XposedLoad;
import me.dreamvoid.mtweaks.R;
import me.dreamvoid.mtweaks.prefs.PackageNames;
import me.dreamvoid.mtweaks.utils.Logger;
import me.dreamvoid.mtweaks.xposed.core.FeatureModule;
import me.dreamvoid.mtweaks.xposed.core.Reflect;
import me.dreamvoid.mtweaks.xposed.google.iconpack.ModuleStrings;

import java.lang.reflect.Field;

/**
 * 为 WLAN 隐私设置增加“使用每次连接随机分配的 MAC”选项。
 */
@XposedLoad(packages = {PackageNames.ANDROID, PackageNames.ANDROID_SETTINGS}, prefs = "key_wifi_mac_randomization_always")
public class XposedWifiMacRandomization extends FeatureModule {

    // 100 避开 WifiConfiguration 与 WifiEntry 的现有取值，作为仅由本模块识别的内部值。
    private static final int MAC_SETTING_PER_CONNECTION = 100;
    private static final int MAC_SETTING_DEVICE = 0;
    private static final int MAC_SETTING_PER_NETWORK = 1;

    private static final int PREF_INDEX_PER_CONNECTION = 0;
    private static final int PREF_INDEX_PER_NETWORK = 1;
    private static final int PREF_INDEX_DEVICE = 2;
    private static final String[] PRIVACY_VALUES = {"100", "1", "0"};
    private static final String[] PRIVACY_ENTRIES_FALLBACK = {
            "使用每次连接随机分配的 MAC",
            "使用每个网络随机分配的 MAC",
            "使用设备 MAC"
    };

    private int mEntriesResId;
    private int mValuesResId;
    private volatile String[] mPrivacyEntries;
    private volatile Context mHostContext;
    private volatile int mConnectedStateConnected = 2;
    private int mRandomizedMacTitleResId;
    private int mRandomizedMacDisconnectedTitleResId;
    private volatile boolean mWifiServerHooksInstalled;

    @Override
    protected void onLoad() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            Logger.w("WifiMacRandomization: Android 12+ required");
            return;
        }
        if (context().systemServer()) {
            loadSystemServer();
        } else if (PackageNames.ANDROID_SETTINGS.equals(context().packageName())) {
            loadSettings();
        }
    }

    private void loadSystemServer() {
        ClassLoader systemServerLoader = systemServerClassLoader();
        if (installWifiServerHooks(systemServerLoader)) {
            return;
        }
        ClassLoader wifiLoader = findWifiClassLoaderFromFactory(systemServerLoader);
        if (wifiLoader != null && installWifiServerHooks(wifiLoader)) {
            return;
        }
        wifiLoader = findWifiClassLoader(systemServerLoader);
        if (wifiLoader != null && installWifiServerHooks(wifiLoader)) {
            return;
        }
        try {
            Class<?> cls = Reflect.findClass("com.android.server.SystemServiceManager", systemServerLoader);
            int hooks = hookAllMethods(cls, "startServiceFromJar", this::hookStartServiceFromJar).size();
            if (hooks == 0) {
                Logger.w("WifiMacRandomization: no SystemServiceManager.startServiceFromJar found");
            } else {
                Logger.i("WifiMacRandomization: waiting for WifiService class loader");
            }
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: can't hook SystemServiceManager: " + e);
        }
    }

    private ClassLoader systemServerClassLoader() {
        ClassLoader classLoader = loader();
        if (canLoadClass(classLoader, "com.android.server.SystemServiceManager")) {
            return classLoader;
        }
        ClassLoader systemClassLoader = ClassLoader.getSystemClassLoader();
        if (canLoadClass(systemClassLoader, "com.android.server.SystemServiceManager")) {
            return systemClassLoader;
        }
        return classLoader;
    }

    private static boolean canLoadClass(ClassLoader classLoader, String className) {
        if (classLoader == null) {
            return false;
        }
        try {
            Class.forName(className, false, classLoader);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean installWifiServerHooks(ClassLoader classLoader) {
        if (mWifiServerHooksInstalled) {
            return true;
        }
        synchronized (this) {
            if (mWifiServerHooksInstalled) {
                return true;
            }
            Class<?> cls;
            try {
                cls = Reflect.findClass("com.android.server.wifi.WifiConfigManager", classLoader);
            } catch (Throwable ignored) {
                return false;
            }
            try {
                int hooks = 0;
                hooks += hookAllMethods(cls, "shouldUseEnhancedRandomization", this::hookShouldUseNonPersistent).size();
                hooks += hookAllMethods(cls, "shouldUseNonPersistentRandomization", this::hookShouldUseNonPersistent).size();
                hooks += hookAllMethods(cls, "getRandomizedMacAndUpdateIfNeeded", this::hookGetRandomizedMacAndUpdateIfNeeded).size();
                if (hooks == 0) {
                    Logger.w("WifiMacRandomization: no WifiConfigManager methods found");
                    return false;
                }
                mWifiServerHooksInstalled = true;
                Logger.i("WifiMacRandomization: hooked " + hooks + " WifiConfigManager method(s)");
                return true;
            } catch (Throwable e) {
                Logger.w("WifiMacRandomization: can't hook WifiConfigManager: " + e);
                return false;
            }
        }
    }

    private Object hookStartServiceFromJar(Chain chain) throws Throwable {
        Object result = chain.proceed();
        if (!mWifiServerHooksInstalled && result != null
                && "com.android.server.wifi.WifiService".equals(result.getClass().getName())) {
            ClassLoader classLoader = result.getClass().getClassLoader();
            if (classLoader != null) {
                installWifiServerHooks(classLoader);
            }
        }
        return result;
    }

    private ClassLoader findWifiClassLoaderFromFactory(ClassLoader systemServerLoader) {
        try {
            Class<?> factory = Reflect.findClass(
                    "com.android.internal.os.SystemServerClassLoaderFactory", systemServerLoader);
            String path = "/apex/com.android.wifi/javalib/service-wifi.jar";
            try {
                return (ClassLoader) Reflect.callStaticMethod(
                        factory, "getOrCreateClassLoader", path, systemServerLoader, false);
            } catch (Throwable ignored) {
                return (ClassLoader) Reflect.callStaticMethod(
                        factory, "getOrCreateClassLoader", path, systemServerLoader, true);
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private ClassLoader findWifiClassLoader(ClassLoader systemServerLoader) {
        try {
            Class<?> systemServiceManagerClass = Reflect.findClass(
                    "com.android.server.SystemServiceManager", systemServerLoader);
            Class<?> localServicesClass = Reflect.findClass(
                    "com.android.server.LocalServices", systemServerLoader);
            Object manager = Reflect.callStaticMethod(localServicesClass, "getService", systemServiceManagerClass);
            if (manager != null) {
                Object services = Reflect.getObjectField(manager, "mServices");
                if (services instanceof Iterable<?>) {
                    for (Object service : (Iterable<?>) services) {
                        if (service != null
                                && "com.android.server.wifi.WifiService".equals(service.getClass().getName())) {
                            return service.getClass().getClassLoader();
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Object hookShouldUseNonPersistent(Chain chain) throws Throwable {
        if (isAlwaysRandomConfig(chain.getArg(0))) {
            return true;
        }
        return chain.proceed();
    }

    private Object hookGetRandomizedMacAndUpdateIfNeeded(Chain chain) throws Throwable {
        Object config = chain.getArg(0);
        if (isAlwaysRandomConfig(config)) {
            try {
                Reflect.setObjectField(config, "randomizedMacExpirationTimeMs", 0L);
                Reflect.setObjectField(config, "randomizedMacLastModifiedTimeMs", 0L);
            } catch (Throwable e) {
                Logger.w("WifiMacRandomization: failed to reset randomized MAC time: " + e);
            }
        }
        return chain.proceed();
    }

    private void loadSettings() {
        resolveResourceIds();
        hookPrivacyArrays();
        hookPrivacyController();
        hookWifiConfigController();
        hookStandardWifiEntry();
        hookDetailController();
    }

    private void resolveResourceIds() {
        try {
            Class<?> rArray = findClass("com.android.settings.R$array");
            Field entries = Reflect.findFieldIfExists(rArray, "wifi_privacy_entries");
            if (entries != null) {
                mEntriesResId = entries.getInt(null);
            }
            Field values = Reflect.findFieldIfExists(rArray, "wifi_privacy_values");
            if (values != null) {
                mValuesResId = values.getInt(null);
            }
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: can't resolve settings arrays: " + e);
        }
    }

    private void hookPrivacyArrays() {
        if (mEntriesResId == 0 || mValuesResId == 0) {
            Logger.w("WifiMacRandomization: settings privacy arrays not found");
            return;
        }
        try {
            Hooker hooker = chain -> {
                Resources resources = (Resources) chain.getThisObject();
                int id = ((Number) chain.getArg(0)).intValue();
                if (id == mEntriesResId && isSettingsResource(resources, id)) {
                    return privacyEntries();
                }
                if (id == mValuesResId && isSettingsResource(resources, id)) {
                    return PRIVACY_VALUES;
                }
                return chain.proceed();
            };
            findAndHookMethod("android.content.res.Resources", "getStringArray",
                    new Class<?>[]{int.class}, hooker);
            findAndHookMethod("android.content.res.Resources", "getTextArray",
                    new Class<?>[]{int.class}, hooker);
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: can't hook settings resources: " + e);
        }
    }

    private boolean isSettingsResource(Resources resources, int id) {
        try {
            return PackageNames.ANDROID_SETTINGS.equals(resources.getResourcePackageName(id));
        } catch (Throwable ignored) {
            return true;
        }
    }

    private String[] privacyEntries() {
        String[] entries = mPrivacyEntries;
        if (entries != null) {
            return entries;
        }
        Context context = hostContext();
        if (context == null) {
            return PRIVACY_ENTRIES_FALLBACK;
        }
        entries = new String[]{
                ModuleStrings.get(context, R.string.wifi_mac_random_per_connection,
                        PRIVACY_ENTRIES_FALLBACK[0]),
                ModuleStrings.get(context, R.string.wifi_mac_random_per_network,
                        PRIVACY_ENTRIES_FALLBACK[1]),
                ModuleStrings.get(context, R.string.wifi_mac_device,
                        PRIVACY_ENTRIES_FALLBACK[2])
        };
        mPrivacyEntries = entries;
        return entries;
    }

    private Context hostContext() {
        Context context = mHostContext;
        if (context != null) {
            return context;
        }
        try {
            Class<?> activityThread = findClass("android.app.ActivityThread");
            Object application = Reflect.callStaticMethod(activityThread, "currentApplication");
            if (application instanceof Context) {
                context = (Context) application;
                mHostContext = context;
            }
        } catch (Throwable ignored) {
        }
        return context;
    }

    private void hookPrivacyController() {
        try {
            Class<?> cls = findClass("com.android.settings.wifi.details2.WifiPrivacyPreferenceController2");
            hookAllMethods(cls, "translateWifiEntryPrivacyToPrefValue",
                    chain -> privacyToPrefIndex(((Number) chain.getArg(0)).intValue()));
            hookAllMethods(cls, "translatePrefValueToWifiConfigSetting",
                    chain -> prefIndexToSetting(((Number) chain.getArg(0)).intValue()));
            hookAllMethods(cls, "translateMacRandomizedValueToPrefValue",
                    chain -> valueToPrefIndex(((Number) chain.getArg(0)).intValue()));
            hookAllMethods(cls, "translatePrefValueToMacRandomizedValue",
                    chain -> prefIndexToSetting(((Number) chain.getArg(0)).intValue()));
            hookAllMethods(cls, "getWifiEntryPrivacy", this::hookGetWifiEntryPrivacy);
            hookAllMethods(cls, "updateState", this::hookPrivacyUpdateState);
            hookAllMethods(cls, "onPreferenceChange", this::hookPrivacyOnPreferenceChange);
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: can't hook WifiPrivacyPreferenceController2: " + e);
        }
    }

    private Object hookGetWifiEntryPrivacy(Chain chain) throws Throwable {
        if (isAlwaysRandomConfig(chain.getArg(0))) {
            return MAC_SETTING_PER_CONNECTION;
        }
        return chain.proceed();
    }

    private Object hookPrivacyUpdateState(Chain chain) throws Throwable {
        Object result = chain.proceed();
        Object preference = chain.getArg(0);
        boolean selectable = true;
        try {
            selectable = !Boolean.FALSE.equals(Reflect.callMethod(preference, "isSelectable"));
        } catch (Throwable ignored) {
        }
        if (selectable) {
            try {
                Object value = Reflect.callMethod(preference, "getValue");
                if (value instanceof String) {
                    setPrivacySummary(preference, (String) value);
                }
            } catch (Throwable ignored) {
            }
        }
        return result;
    }

    private Object hookPrivacyOnPreferenceChange(Chain chain) throws Throwable {
        Object result = chain.proceed();
        try {
            if (!Boolean.FALSE.equals(result) && chain.getArg(1) instanceof String) {
                setPrivacySummary(chain.getArg(0), (String) chain.getArg(1));
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private void setPrivacySummary(Object preference, String value) {
        CharSequence[] entries = (CharSequence[]) Reflect.callMethod(preference, "getEntries");
        if (entries == null || entries.length < 3) {
            return;
        }
        int index = "100".equals(value) ? PREF_INDEX_PER_CONNECTION
                : "0".equals(value) ? PREF_INDEX_DEVICE : PREF_INDEX_PER_NETWORK;
        Reflect.callMethod(preference, "setSummary", entries[index]);
    }

    private void hookWifiConfigController() {
        try {
            Class<?> cls = findClass("com.android.settings.wifi.WifiConfigController2");
            int hooks = 0;
            hooks += hookAllMethods(cls, "initWifiConfigController2", this::hookInitWifiConfigController).size();
            hooks += hookAllMethods(cls, "getConfig", this::hookGetConfig).size();
            if (hooks == 0) {
                Logger.w("WifiMacRandomization: no WifiConfigController2 methods found");
            } else {
                Logger.i("WifiMacRandomization: hooked " + hooks + " WifiConfigController2 method(s)");
            }
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: can't hook WifiConfigController2: " + e);
        }
    }

    private Object hookInitWifiConfigController(Chain chain) throws Throwable {
        Object result = chain.proceed();
        try {
            Object controller = chain.getThisObject();
            Spinner spinner = getPrivacySpinner(controller);
            if (spinner == null) {
                return result;
            }
            Object entry = Reflect.getObjectField(controller, "mWifiEntry");
            int index = selectedPrefIndexForEntry(entry, controller);
            if (index >= 0 && index < spinner.getAdapter().getCount()) {
                spinner.setSelection(index);
            }
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: init config controller failed: " + e);
        }
        return result;
    }

    private Object hookGetConfig(Chain chain) throws Throwable {
        Object result = chain.proceed();
        try {
            if (result == null) {
                return null;
            }
            Spinner spinner = getPrivacySpinner(chain.getThisObject());
            if (spinner == null) {
                return result;
            }
            int position = spinner.getSelectedItemPosition();
            if (position >= 0 && position < 3) {
                Reflect.setObjectField(result, "macRandomizationSetting", prefIndexToSetting(position));
            }
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: getConfig failed: " + e);
        }
        return result;
    }

    private Spinner getPrivacySpinner(Object controller) {
        Object spinner = Reflect.getObjectField(controller, "mPrivacySettingsSpinner");
        if (!(spinner instanceof Spinner)) {
            return null;
        }
        Spinner privacySpinner = (Spinner) spinner;
        if (privacySpinner.getAdapter() == null || privacySpinner.getAdapter().getCount() < 3) {
            return null;
        }
        return privacySpinner;
    }

    private int selectedPrefIndexForEntry(Object entry, Object controller) {
        if (entry != null) {
            try {
                if (Boolean.TRUE.equals(Reflect.callMethod(entry, "isSaved"))) {
                    Object config = Reflect.callMethod(entry, "getWifiConfiguration");
                    if (config != null) {
                        return settingToPrefIndex(getMacSetting(config));
                    }
                    Object privacy = Reflect.callMethod(entry, "getPrivacy");
                    if (privacy instanceof Number) {
                        return privacyToPrefIndex(((Number) privacy).intValue());
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return defaultPrefIndex(controller);
    }

    private int defaultPrefIndex(Object controller) {
        try {
            Context context = (Context) Reflect.getObjectField(controller, "mContext");
            if (context != null && isNonPersistentDeveloperSettingEnabled(context)) {
                return PREF_INDEX_PER_CONNECTION;
            }
        } catch (Throwable ignored) {
        }
        return PREF_INDEX_PER_NETWORK;
    }

    private boolean isNonPersistentDeveloperSettingEnabled(Context context) {
        String key = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? "non_persistent_mac_randomization_force_enabled"
                : "enhanced_mac_randomization_force_enabled";
        try {
            return Settings.Global.getInt(context.getContentResolver(), key, 0) != 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void hookStandardWifiEntry() {
        try {
            Class<?> cls = findClass("com.android.wifitrackerlib.StandardWifiEntry");
            int hooks = 0;
            hooks += hookAllMethods(cls, "getPrivacy", this::hookGetPrivacy).size();
            hooks += hookAllMethods(cls, "setPrivacy", this::hookSetPrivacy).size();
            hooks += hookAllMethods(cls, "getMacAddress", this::hookGetMacAddress).size();
            if (hooks == 0) {
                Logger.w("WifiMacRandomization: no StandardWifiEntry methods found");
            } else {
                Logger.i("WifiMacRandomization: hooked " + hooks + " StandardWifiEntry method(s)");
            }
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: can't hook StandardWifiEntry: " + e);
        }
    }

    private Object hookGetPrivacy(Chain chain) throws Throwable {
        if (isAlwaysRandomEntry(chain.getThisObject())) {
            return MAC_SETTING_PER_CONNECTION;
        }
        return chain.proceed();
    }

    private Object hookSetPrivacy(Chain chain) throws Throwable {
        int privacy = ((Number) chain.getArg(0)).intValue();
        if (privacy != MAC_SETTING_PER_CONNECTION && privacy != 1 && privacy != MAC_SETTING_DEVICE) {
            return chain.proceed();
        }
        try {
            Object entry = chain.getThisObject();
            Object canSet = Reflect.callMethod(entry, "canSetPrivacy");
            if (!Boolean.TRUE.equals(canSet)) {
                return null;
            }
            Object config = getTargetWifiConfig(entry);
            if (config == null) {
                return null;
            }
            int setting = privacy == MAC_SETTING_PER_CONNECTION ? MAC_SETTING_PER_CONNECTION
                    : privacy == 1 ? MAC_SETTING_PER_NETWORK : MAC_SETTING_DEVICE;
            Reflect.setObjectField(config, "macRandomizationSetting", setting);
            Object wifiManager = Reflect.getObjectField(entry, "mWifiManager");
            if (wifiManager != null) {
                Reflect.callMethod(wifiManager, "save", config, null);
            }
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: setPrivacy failed: " + e);
        }
        return null;
    }

    private Object hookGetMacAddress(Chain chain) throws Throwable {
        Object entry = chain.getThisObject();
        Object config = getTargetWifiConfig(entry);
        if (!isAlwaysRandomConfig(config)) {
            return chain.proceed();
        }
        try {
            Object wifiInfo = Reflect.getObjectField(entry, "mWifiInfo");
            if (wifiInfo != null) {
                Object mac = Reflect.callMethod(wifiInfo, "getMacAddress");
                if (mac instanceof String && !((String) mac).isEmpty()
                        && !"02:00:00:00:00:00".equals(mac)) {
                    return mac;
                }
            }
            Object randomizedMac = Reflect.callMethod(config, "getRandomizedMacAddress");
            return randomizedMac != null ? randomizedMac.toString() : null;
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: getMacAddress failed: " + e);
            return null;
        }
    }

    private void hookDetailController() {
        try {
            Class<?> wifiEntryClass = findClass("com.android.wifitrackerlib.WifiEntry");
            Field connectedField = Reflect.findFieldIfExists(wifiEntryClass, "CONNECTED_STATE_CONNECTED");
            if (connectedField != null) {
                try {
                    mConnectedStateConnected = connectedField.getInt(null);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> rString = findClass("com.android.settings.R$string");
            Field connectedTitle = Reflect.findFieldIfExists(rString,
                    "wifi_advanced_randomized_mac_address_title");
            if (connectedTitle != null) {
                mRandomizedMacTitleResId = connectedTitle.getInt(null);
            }
            Field disconnectedTitle = Reflect.findFieldIfExists(rString,
                    "wifi_advanced_randomized_mac_address_disconnected_title");
            if (disconnectedTitle != null) {
                mRandomizedMacDisconnectedTitleResId = disconnectedTitle.getInt(null);
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> cls = findClass("com.android.settings.wifi.details2.WifiDetailPreferenceController2");
            int hooks = hookAllMethods(cls, "getMacAddressTitle", this::hookGetMacAddressTitle).size();
            if (hooks == 0) {
                Logger.w("WifiMacRandomization: no WifiDetailPreferenceController2 methods found");
            } else {
                Logger.i("WifiMacRandomization: hooked " + hooks + " WifiDetailPreferenceController2 method(s)");
            }
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: can't hook WifiDetailPreferenceController2: " + e);
        }
    }

    private Object hookGetMacAddressTitle(Chain chain) throws Throwable {
        Object result = chain.proceed();
        try {
            Object controller = chain.getThisObject();
            Object entry = Reflect.getObjectField(controller, "mWifiEntry");
            if (!isAlwaysRandomEntry(entry)) {
                return result;
            }
            boolean connected = false;
            Object state = Reflect.callMethod(entry, "getConnectedState");
            if (state instanceof Number) {
                connected = ((Number) state).intValue() == mConnectedStateConnected;
            }
            int resId = connected ? mRandomizedMacTitleResId : mRandomizedMacDisconnectedTitleResId;
            return resId > 0 ? resId : result;
        } catch (Throwable e) {
            Logger.w("WifiMacRandomization: getMacAddressTitle failed: " + e);
            return result;
        }
    }

    private static boolean isAlwaysRandomEntry(Object entry) {
        return entry != null && isAlwaysRandomConfig(getTargetWifiConfig(entry));
    }

    private static boolean isAlwaysRandomConfig(Object config) {
        return config != null && getMacSetting(config) == MAC_SETTING_PER_CONNECTION;
    }

    private static int getMacSetting(Object config) {
        try {
            return ((Number) Reflect.getObjectField(config, "macRandomizationSetting")).intValue();
        } catch (Throwable ignored) {
            return 3;
        }
    }

    private static Object getTargetWifiConfig(Object entry) {
        try {
            return Reflect.getObjectField(entry, "mTargetWifiConfig");
        } catch (Throwable ignored) {
            try {
                return Reflect.callMethod(entry, "getWifiConfiguration");
            } catch (Throwable ignoredAgain) {
                return null;
            }
        }
    }

    private static int privacyToPrefIndex(int privacy) {
        if (privacy == MAC_SETTING_PER_CONNECTION) {
            return PREF_INDEX_PER_CONNECTION;
        }
        if (privacy == 1) {
            return PREF_INDEX_PER_NETWORK;
        }
        return PREF_INDEX_DEVICE;
    }

    private static int settingToPrefIndex(int setting) {
        if (setting == MAC_SETTING_PER_CONNECTION) {
            return PREF_INDEX_PER_CONNECTION;
        }
        if (setting == MAC_SETTING_DEVICE) {
            return PREF_INDEX_DEVICE;
        }
        return PREF_INDEX_PER_NETWORK;
    }

    private static int valueToPrefIndex(int value) {
        if (value == MAC_SETTING_PER_CONNECTION) {
            return PREF_INDEX_PER_CONNECTION;
        }
        if (value == MAC_SETTING_DEVICE) {
            return PREF_INDEX_DEVICE;
        }
        return PREF_INDEX_PER_NETWORK;
    }

    private static int prefIndexToSetting(int index) {
        if (index == PREF_INDEX_PER_CONNECTION) {
            return MAC_SETTING_PER_CONNECTION;
        }
        if (index == PREF_INDEX_PER_NETWORK) {
            return MAC_SETTING_PER_NETWORK;
        }
        return MAC_SETTING_DEVICE;
    }
}
