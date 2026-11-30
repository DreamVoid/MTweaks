package me.dreamvoid.mtweaks.xposed.core;

import android.os.Process;

/**
 * 仅对用户安装应用生效的功能基类。
 */
public abstract class XposedCommon extends FeatureModule {
    protected boolean isUserInstalledApp() {
        int uid = Process.myUid();
        return uid >= Process.FIRST_APPLICATION_UID && uid <= Process.LAST_APPLICATION_UID;
    }
}
