package me.dreamvoid.mtweaks.xposed.system;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.util.Pair;
import li.lingfeng.ltweaks.lib.XposedLoad;
import me.dreamvoid.mtweaks.prefs.PackageNames;
import me.dreamvoid.mtweaks.utils.Utils;

/**
 * 在应用信息页添加跳转应用商店的菜单。
 */
@XposedLoad(packages = PackageNames.ANDROID_SETTINGS,
        prefs = "key_app_info_go_market")
public class XposedAppInfoGoMarket extends XposedAppInfo {

    // 与设置页「在应用商店中查看」的措辞一致。
    private static final String MENU_VIEW_IN_MARKET = "在应用市场中查看";

    @Override
    protected Pair<String, Integer>[] newMenuNames() {
        return new Pair[]{
                Pair.create(MENU_VIEW_IN_MARKET, 1010)
        };
    }

    @Override
    protected void onMenuItemSelected(CharSequence menuName, ApplicationInfo info) {
        Activity activity = activity();
        if (activity == null || !MENU_VIEW_IN_MARKET.contentEquals(menuName)) {
            return;
        }
        Utils.openAppInMarket(activity, info.packageName);
    }
}
