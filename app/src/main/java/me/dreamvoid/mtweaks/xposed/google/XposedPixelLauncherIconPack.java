package me.dreamvoid.mtweaks.xposed.google;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageItemInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListPopupWindow;
import android.widget.TextView;
import li.lingfeng.ltweaks.lib.XposedLoad;
import me.dreamvoid.mtweaks.R;
import me.dreamvoid.mtweaks.prefs.PackageNames;
import me.dreamvoid.mtweaks.utils.Logger;
import me.dreamvoid.mtweaks.xposed.core.FeatureModule;
import me.dreamvoid.mtweaks.xposed.core.Reflect;
import me.dreamvoid.mtweaks.xposed.google.iconpack.*;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Replaces Pixel Launcher app icons with icons from the selected installed icon pack.
 */
@XposedLoad(packages = {PackageNames.PIXEL_LAUNCHER}, prefs = "key_pixel_launcher_icon_pack")
public class XposedPixelLauncherIconPack extends FeatureModule {

    private static final String ICON_PROVIDER = "com.android.launcher3.icons.IconProvider";
    private static final String SETTINGS_FRAGMENT = "com.google.android.apps.nexuslauncher.settings.MySettingsFragment";
    private static final String PREF_KEY = "mtweaks_icon_pack_pref";

    private static volatile String sRenderedTheme;
    private static volatile long sLastThemeRefresh;
    private static volatile float sLastTouchX = -1f;
    private static volatile float sLastTouchY = -1f;
    private static volatile long sLastTouchTime;

    @Override
    protected void onLoad() {
        hookIconProvider();
        hookThemeChange();
        hookSettingsFragment();
    }

    private void hookIconProvider() {
        try {
            Class<?> provider = findClass(ICON_PROVIDER);
            Class<?> packageItemInfo = findClass("android.content.pm.PackageItemInfo");
            findAndHookMethod(provider, "getIcon", new Class<?>[]{packageItemInfo, ApplicationInfo.class, int.class}, chain -> {
                Drawable replacement = null;
                try {
                    replacement = replaceIcon(chain.getThisObject(), (PackageItemInfo) chain.getArg(0), (Integer) chain.getArg(2));
                } catch (Throwable e) {
                    Logger.w("Can't load icon from icon pack: " + e);
                }
                return replacement != null ? replacement : chain.proceed();
            });
            findAndHookMethod(provider, "getStateForApp", new Class<?>[]{ApplicationInfo.class}, chain -> {
                Object result = chain.proceed();
                try {
                    if (result != null) {
                        Context context = (Context) Reflect.getObjectField(chain.getThisObject(), "mContext");
                        String pack = IconPackPrefs.get(context);
                        String state = "mtweaks_icon_pack=" + pack;
                        if (!pack.isEmpty()) {
                            String signature = ThemeSignature.of(context);
                            if (sRenderedTheme == null) {
                                sRenderedTheme = signature;
                            }
                            state += ";theme=" + signature;
                        }
                        return Reflect.callMethod(result, "withAdditionalValues", (Object) new String[]{state});
                    }
                } catch (Throwable e) {
                    Logger.w("Can't update icon freshness: " + e);
                }
                return result;
            });
            Logger.i("Hooked Pixel Launcher icon pack");
        } catch (Throwable e) {
            Logger.w("Can't hook Pixel Launcher icon provider: " + e);
        }
    }

    private void hookThemeChange() {
        try {
            Class<?> launcher = findClass("com.android.launcher3.uioverrides.QuickstepLauncher");
            findAndHookMethod(launcher, "onConfigurationChanged", new Class<?>[]{Configuration.class}, chain -> {
                Object result = chain.proceed();
                if (chain.getThisObject() instanceof Context context) {
                    new Handler(Looper.getMainLooper()).postDelayed(() -> refreshIfThemeChanged(context, false), 500);
                }
                return result;
            });
            findAndHookMethod(launcher, "onResume", new Class<?>[0], chain -> {
                Object result = chain.proceed();
                if (chain.getThisObject() instanceof Context context) {
                    new Handler(Looper.getMainLooper()).postDelayed(() -> refreshIfThemeChanged(context, true), 500);
                }
                return result;
            });
        } catch (Throwable e) {
            Logger.w("Can't hook launcher configuration change: " + e);
        }
        try {
            Class<?> themeManager = findClass("com.android.launcher3.graphics.ThemeManager");
            findAndHookMethod(themeManager, "verifyIconState", new Class<?>[0], chain -> {
                Object result = chain.proceed();
                try {
                    if (Reflect.getObjectField(chain.getThisObject(), "context") instanceof Context context) {
                        refreshIfThemeChanged(context, false);
                    }
                } catch (Throwable e) {
                    Logger.w("Can't read theme manager context: " + e);
                }
                return result;
            });
        } catch (Throwable e) {
            Logger.w("Can't hook theme manager: " + e);
        }
    }

    private static void refreshIfThemeChanged(Context context, boolean force) {
        try {
            if (IconPackPrefs.get(context).isEmpty()) {
                sRenderedTheme = ThemeSignature.of(context);
                return;
            }
            String signature = ThemeSignature.of(context);
            String rendered = sRenderedTheme;
            if (rendered == null) {
                sRenderedTheme = signature;
                return;
            }
            if (rendered.equals(signature)) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            if (!force && now - sLastThemeRefresh < 1000) {
                return;
            }
            sLastThemeRefresh = now;
            Logger.i("Theme colors changed, refreshing icons");
            LauncherAccess.refresh(context);
            if (force) {
                sRenderedTheme = signature;
            }
        } catch (Throwable e) {
            Logger.w("Can't refresh icons after theme change: " + e);
        }
    }

    private void hookSettingsFragment() {
        try {
            Class<?> fragment = findClass(SETTINGS_FRAGMENT);
            findAndHookMethod(fragment, "onCreatePreferences", new Class<?>[]{Bundle.class, String.class}, chain -> {
                Object result = chain.proceed();
                try {
                    if (chain.getArg(1) == null) {
                        injectSettings(chain.getThisObject());
                    }
                } catch (Throwable e) {
                    Logger.w("Can't inject icon pack setting: " + e);
                }
                return result;
            });
        } catch (Throwable e) {
            Logger.w("Can't hook Pixel Launcher settings: " + e);
        }
    }

    private Drawable replaceIcon(Object provider, PackageItemInfo info, int density) {
        if (!(info instanceof ComponentInfo) || info.name == null) {
            return null;
        }
        Context context = (Context) Reflect.getObjectField(provider, "mContext");
        String pack = IconPackPrefs.get(context);
        if (pack.isEmpty()) {
            return null;
        }
        String className = info.name;
        if (className.startsWith(".")) {
            className = info.packageName + className;
        }
        Drawable icon = IconPackManager.getIcon(context, pack, new ComponentName(info.packageName, className), density);
        if (icon == null) {
            return null;
        }
        Drawable monochrome = IconPackManager.getMonochromeIcon(context, pack, info.packageName, density);
        return addMonochromeLayer(icon, monochrome);
    }

    private static Drawable addMonochromeLayer(Drawable icon, Drawable monochrome) {
        if (monochrome == null || !(icon instanceof AdaptiveIconDrawable adaptive)) {
            return icon;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (adaptive.getMonochrome() == null) {
                Drawable background = adaptive.getBackground();
                Drawable foreground = adaptive.getForeground();
                if (background != null && foreground != null) {
                    float extra = AdaptiveIconDrawable.getExtraInsetFraction();
                    float inset = extra / ((extra * 2.0f) + 1.0f);
                    return new AdaptiveIconDrawable(background, foreground, new InsetDrawable(new InsetDrawable(monochrome.mutate(), 0.2f), inset));
                }
            }
        }
        return icon;
    }

    private void injectSettings(Object fragment) throws Throwable {
        Object screen = Reflect.callMethod(fragment, "getPreferenceScreen");
        if (screen == null || Reflect.callMethod(screen, "findPreference", PREF_KEY) != null) {
            return;
        }
        Context context = (Context) Reflect.callMethod(fragment, "getContext");
        if (context == null) {
            return;
        }

        List<IconPackInfo> packs;
        try {
            packs = IconPackScanner.scan(context);
        } catch (Throwable e) {
            packs = Collections.emptyList();
        }

        List<IconPackInfo> items = new ArrayList<>(packs.size() + 1);
        items.add(new IconPackInfo("", ModuleStrings.get(context, R.string.pref_pixel_launcher_icon_pack_system, "系统图标")));
        items.addAll(packs);

        String current = IconPackPrefs.get(context);
        if (labelFor(items, current) == null) {
            current = "";
            IconPackPrefs.set(context, "");
        }

        ClassLoader loader = fragment.getClass().getClassLoader();
        if (loader == null) {
            loader = context.getClassLoader();
        }
        Class<?> preferenceClass = Class.forName("androidx.preference.Preference", false, loader);
        Object preference = Reflect.newInstance(preferenceClass, context, null);
        String title = ModuleStrings.get(context, R.string.pref_pixel_launcher_icon_pack, "图标包");
        Reflect.callMethod(preference, "setKey", PREF_KEY);
        Reflect.callMethod(preference, "setTitle", title);
        Reflect.callMethod(preference, "setOrder", 0);
        Reflect.callMethod(preference, "setSummary", labelFor(items, current));
        Reflect.findField(preferenceClass, "mPersistent").setBoolean(preference, false);

        Field clickField = Reflect.findField(preferenceClass, "mOnClickListener");
        Object clickListener = Proxy.newProxyInstance(loader, new Class<?>[]{clickField.getType()}, (proxy, method, args) -> {
            String name = method.getName();
            switch (name) {
                case "onPreferenceClick" -> {
                    showPackMenu(fragment, context, preference, items, title);
                    return true;
                }
                case "toString" -> {
                    return "MTweaksIconPackClickListener";
                }
                case "hashCode" -> {
                    return System.identityHashCode(proxy);
                }
                case "equals" -> {
                    return proxy == args[0];
                }
                default -> {
                    return null;
                }
            }
        });
        clickField.set(preference, clickListener);
        Reflect.callMethod(screen, "addPreference", preference);
        trackTouches(fragment, title, 0);
        Logger.i("Added icon pack setting");
    }

    private static void trackTouches(Object fragment, CharSequence title, int attempt) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                if (Reflect.callMethod(fragment, "getView") instanceof ViewGroup group) {
                    View titleView = findTitleView(group, android.R.id.title, title);
                    if (titleView != null) {
                        installTouchTracker(findRowFromTitle(titleView));
                        return;
                    }
                }
            } catch (Throwable e) {
                Logger.w("Can't track settings touch: " + e);
                return;
            }
            if (attempt < 40) {
                trackTouches(fragment, title, attempt + 1);
            }
        }, attempt == 0 ? 0 : 50);
    }

    private static void installTouchTracker(View view) {
        view.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                sLastTouchX = event.getRawX();
                sLastTouchY = event.getRawY();
                sLastTouchTime = SystemClock.uptimeMillis();
            }
            return false;
        });
    }

    private void showPackMenu(Object fragment, Context context, Object preference, List<IconPackInfo> items, CharSequence title) {
        View anchor = findPreferenceRow(fragment, title);
        if (anchor == null) {
            return;
        }
        String current = IconPackPrefs.get(context);
        int selected = 0;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).packageName().equals(current)) {
                selected = i;
                break;
            }
        }

        installTouchTracker(anchor);
        BaseAdapter adapter = createMenuAdapter(context, items, current);
        int menuWidth = measureMenuWidth(adapter, dp(context, 112), dp(context, 280));
        int[] anchorLocation = new int[2];
        anchor.getLocationOnScreen(anchorLocation);
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        int margin = dp(context, 8);
        float touchX = sLastTouchX;
        float touchY = sLastTouchY;
        boolean hasTouch = touchX >= anchorLocation[0]
                && touchX <= anchorLocation[0] + anchor.getWidth()
                && touchY >= anchorLocation[1]
                && touchY <= anchorLocation[1] + anchor.getHeight()
                && SystemClock.uptimeMillis() - sLastTouchTime < 1000;
        int tapX = hasTouch ? Math.round(touchX) : 0;
        int tapY = hasTouch ? Math.round(touchY) : 0;
        int menuLeft;
        if (hasTouch) {
            int availableRight = screenWidth - margin - tapX;
            int availableLeft = tapX - margin;
            if (availableRight >= menuWidth) {
                menuLeft = tapX;
            } else if (availableLeft >= menuWidth) {
                menuLeft = tapX - menuWidth;
            } else if (availableRight >= availableLeft) {
                menuLeft = screenWidth - margin - menuWidth;
            } else {
                menuLeft = margin;
            }
        } else {
            menuLeft = anchorLocation[0] + (anchor.getWidth() - menuWidth) / 2;
        }
        if (menuLeft + menuWidth > screenWidth - margin) {
            menuLeft = screenWidth - margin - menuWidth;
        }
        if (menuLeft < margin) {
            menuLeft = margin;
        }
        int anchorBottom = anchorLocation[1] + anchor.getHeight();
        int menuTop = hasTouch ? tapY + margin : anchorBottom + margin;

        ListPopupWindow popup = new ListPopupWindow(context);
        popup.setAnchorView(anchor);
        popup.setModal(true);
        popup.setDropDownGravity(Gravity.START);
        popup.setWidth(menuWidth);
        popup.setHorizontalOffset(menuLeft - anchorLocation[0]);
        popup.setVerticalOffset(menuTop - anchorBottom);
        if (hasTouch && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            int epicenterX = tapX - anchorLocation[0];
            int epicenterY = tapY - anchorLocation[1];
            popup.setEpicenterBounds(new Rect(epicenterX, epicenterY, epicenterX, epicenterY));
        }
        popup.setBackgroundDrawable(createMenuBackground(context));
        popup.setAdapter(adapter);
        popup.setSelection(selected);
        popup.setOnItemClickListener((parent, view, position, id) -> {
            popup.dismiss();
            IconPackInfo item = items.get(position);
            if (item.packageName().equals(IconPackPrefs.get(context))) {
                return;
            }
            IconPackPrefs.set(context, item.packageName());
            sRenderedTheme = ThemeSignature.of(context);
            try {
                Reflect.callMethod(preference, "setSummary", item.label());
            } catch (Throwable e) {
                Logger.w("Can't update icon pack summary: " + e);
            }
            LauncherAccess.refresh(context);
        });
        popup.show();
    }

    private static View findPreferenceRow(Object fragment, CharSequence title) {
        try {
            Object root = Reflect.callMethod(fragment, "getView");
            if (root instanceof ViewGroup group) {
                View titleView = findTitleView(group, android.R.id.title, title);
                if (titleView != null) {
                    return findRowFromTitle(titleView);
                }
                return group;
            }
            if (root instanceof View view) {
                return view;
            }
        } catch (Throwable e) {
            Logger.w("Can't find icon pack preference row: " + e);
        }
        return null;
    }

    private static View findRowFromTitle(View titleView) {
        View row = titleView;
        ViewParent parent = row.getParent();
        while (parent instanceof View parentView && !isRecyclerView(parentView)) {
            row = parentView;
            parent = row.getParent();
        }
        return row;
    }

    private static boolean isRecyclerView(View view) {
        return view.getClass().getName().endsWith("RecyclerView");
    }

    private static View findTitleView(ViewGroup group, int id, CharSequence text) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getId() == id && child instanceof TextView textView && TextUtils.equals(textView.getText(), text)) {
                return child;
            }
            if (child instanceof ViewGroup childGroup) {
                View found = findTitleView(childGroup, id, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static BaseAdapter createMenuAdapter(Context context, List<IconPackInfo> items, String selectedPackage) {
        ColorStateList primary = ColorStateList.valueOf(resolveColorResource(context, "materialColorOnSurface", resolveColor(context, android.R.attr.textColorPrimary, 0xFFE3E3E3)));
        ColorStateList secondary = ColorStateList.valueOf(resolveColorResource(context, "materialColorOnSurfaceVariant", resolveColor(context, android.R.attr.textColorSecondary, 0x99E3E3E3)));
        int selectedContainer = resolveColorResource(context, "materialColorPrimary", resolveColor(context, android.R.attr.colorAccent, 0xFFD0BCFF));
        ColorStateList selectedText = ColorStateList.valueOf(resolveColorResource(context, "materialColorOnPrimary", resolveColor(context, android.R.attr.textColorPrimary, 0xFF381E72)));
        int outerPadding = dp(context, 4);
        int itemPaddingH = dp(context, 12);
        int itemPaddingV = dp(context, 10);
        int minWidth = dp(context, 112);
        int minHeight = dp(context, 48);
        int checkMargin = dp(context, 12);
        return new BaseAdapter() {
            @Override
            public int getCount() {
                return items.size();
            }

            @Override
            public Object getItem(int position) {
                return items.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                IconPackInfo item = items.get(position);
                boolean selected = item.packageName().equals(selectedPackage);

                FrameLayout outer = new FrameLayout(context);
                outer.setPadding(outerPadding, outerPadding, outerPadding, outerPadding);

                LinearLayout content = new LinearLayout(context);
                content.setOrientation(LinearLayout.HORIZONTAL);
                content.setGravity(Gravity.CENTER_VERTICAL);
                content.setPadding(itemPaddingH, itemPaddingV, itemPaddingH, itemPaddingV);
                content.setMinimumWidth(minWidth);
                content.setMinimumHeight(minHeight);
                if (selected) {
                    content.setBackground(createSelectedBackground(context, selectedContainer));
                }

                LinearLayout textColumn = new LinearLayout(context);
                textColumn.setOrientation(LinearLayout.VERTICAL);
                TextView title = new TextView(context);
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                title.setTextColor(selected ? selectedText : primary);
                title.setText(item.label());
                textColumn.addView(title);
                if (!item.packageName().isEmpty()) {
                    TextView packageName = new TextView(context);
                    packageName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    packageName.setTextColor(selected ? selectedText : secondary);
                    packageName.setText(item.packageName());
                    textColumn.addView(packageName);
                }
                content.addView(textColumn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                if (selected) {
                    TextView check = new TextView(context);
                    check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
                    check.setTextColor(selectedText);
                    check.setText("✓");
                    check.setGravity(Gravity.CENTER);
                    LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    checkParams.setMarginStart(checkMargin);
                    content.addView(check, checkParams);
                }

                outer.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return outer;
            }
        };
    }

    private static int measureMenuWidth(BaseAdapter adapter, int minWidth, int maxWidth) {
        int width = minWidth;
        for (int i = 0; i < adapter.getCount(); i++) {
            View view = adapter.getView(i, null, null);
            view.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            width = Math.max(width, view.getMeasuredWidth());
        }
        return Math.min(width, maxWidth);
    }

    private static Drawable createMenuBackground(Context context) {
        int surface = resolveColorResource(context, "materialColorSurfaceContainerHighest",
                resolveColorResource(context, "materialColorSurfaceContainerHigh",
                        resolveColor(context, android.R.attr.colorBackgroundFloating, 0xFF2B2B2B)));
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(context, 8));
        background.setColor(surface);
        return background;
    }

    private static Drawable createSelectedBackground(Context context, int color) {
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(context, 8));
        background.setColor(color);
        return background;
    }

    private static int resolveColorResource(Context context, String name, int fallback) {
        int resId = context.getResources().getIdentifier(name, "color", context.getPackageName());
        if (resId != 0) {
            try {
                return context.getColor(resId);
            } catch (Throwable ignored) {
            }
        }
        return fallback;
    }

    private static int resolveColor(Context context, int attr, int fallback) {
        TypedValue value = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, value, true)) {
            if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return value.data;
            }
            if (value.resourceId != 0) {
                try {
                    return context.getColor(value.resourceId);
                } catch (Throwable ignored) {
                }
            }
        }
        return fallback;
    }

    private static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static CharSequence labelFor(List<IconPackInfo> items, String packageName) {
        for (IconPackInfo item : items) {
            if (item.packageName().equals(packageName)) {
                return item.label();
            }
        }
        return null;
    }
}
