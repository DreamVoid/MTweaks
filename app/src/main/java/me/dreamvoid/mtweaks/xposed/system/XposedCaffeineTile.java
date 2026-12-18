package me.dreamvoid.mtweaks.xposed.system;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;

import dalvik.system.PathClassLoader;
import li.lingfeng.ltweaks.lib.XposedLoad;
import me.dreamvoid.mtweaks.R;
import me.dreamvoid.mtweaks.prefs.PackageNames;
import me.dreamvoid.mtweaks.prefs.Prefs;
import me.dreamvoid.mtweaks.utils.Logger;
import me.dreamvoid.mtweaks.xposed.core.FeatureModule;
import me.dreamvoid.mtweaks.xposed.core.Hooks;
import me.dreamvoid.mtweaks.xposed.core.Reflect;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@XposedLoad(packages = PackageNames.SYSTEMUI, prefs = {}, uiKeys = "key_display_caffeine_tile")
public class XposedCaffeineTile extends FeatureModule {

    private static final String TILE_SPEC = "caffeine";
    private static final String TILE_CLASS_NAME = "me.dreamvoid.mtweaks.xposed.system.CaffeineTile";
    private static final String TILE_IMPL_CLASS = "com.android.systemui.qs.tileimpl.QSTileImpl";
    private static final String CURRENT_TILES_INTERACTOR =
            "com.android.systemui.qs.pipeline.domain.interactor.CurrentTilesInteractorImpl";
    private static final String EDIT_TILES_INTERACTOR =
            "com.android.systemui.qs.panels.domain.interactor.EditTilesListInteractor";
    private static final String EDIT_TILES_MODEL =
            "com.android.systemui.qs.panels.domain.model.EditTilesModel";
    private static final String EDIT_TILE_DATA_CLASS =
            "com.android.systemui.qs.panels.shared.model.EditTileData";
    private static final String TILE_SPEC_CLASS =
            "com.android.systemui.qs.pipeline.shared.TileSpec";
    private static final String TILE_SPEC_COMPANION =
            "com.android.systemui.qs.pipeline.shared.TileSpec$Companion";
    private static final String CONTENT_DESCRIPTION_CLASS =
            "com.android.systemui.common.shared.model.ContentDescription";
    private static final String CONTENT_DESCRIPTION_LOADED_CLASS =
            "com.android.systemui.common.shared.model.ContentDescription$Loaded";
    private static final String ICON_CLASS =
            "com.android.systemui.common.shared.model.Icon";
    private static final String ICON_LOADED_CLASS =
            "com.android.systemui.common.shared.model.Icon$Loaded";
    private static final String TEXT_CLASS =
            "com.android.systemui.common.shared.model.Text";
    private static final String TEXT_LOADED_CLASS =
            "com.android.systemui.common.shared.model.Text$Loaded";
    private static final String TILE_CATEGORY_CLASS =
            "com.android.systemui.qs.shared.model.TileCategory";
    private static final String[] TILE_FACTORY_CLASSES = {
            "com.android.systemui.qs.tileimpl.LegacyQSFactoryImpl",
            "com.android.systemui.qs.tileimpl.QSFactoryImpl"
    };
    private static final int MSG_INITIALIZE = 12;
    private static final int MSG_STALE = 11;
    private static final int MSG_DESTROY = 7;
    private static final int MAX_POLLS = 120;
    private static final int MAX_ADD_ATTEMPTS = 5;
    private static final long POLL_INTERVAL_MS = 500L;

    private volatile Object[] mTileDeps;
    private volatile Object mInteractor;
    private volatile Context mHostContext;
    private volatile Class<?> mTileClass;
    private volatile boolean mUnloaded;
    private volatile boolean mLayoutConfirmed;
    private volatile boolean mInLayoutSync;

    private final Runnable mLayoutSyncRunnable = new Runnable() {
        @Override
        public void run() {
            synchronized (XposedCaffeineTile.this) {
                mLayoutSyncScheduled = false;
            }
            syncTileLayout();
        }
    };

    private boolean mLayoutSyncScheduled;
    private int mPolls;
    private int mLayoutAttempts;
    private boolean mSyncFailureLogged;
    private boolean mEditFailureLogged;
    private boolean mDepsFailureLogged;
    private boolean mContextFailureLogged;
    private Handler mMainHandler;
    private Resources mModuleResources;

    @Override
    protected void onLoad() {
        mMainHandler = new Handler(Looper.getMainLooper());
        hookTileImplConstructor();
        for (String className : TILE_FACTORY_CLASSES) {
            hookTileFactory(className);
        }
        hookCurrentTilesInteractor();
        hookEditPanel();
    }

    @Override
    protected void onUnload() {
        mUnloaded = true;
        Handler handler = mMainHandler;
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
        synchronized (this) {
            mLayoutSyncScheduled = false;
        }
        Class<?> tileClass = mTileClass;
        if (tileClass != null) {
            try {
                Reflect.callStaticMethod(tileClass, "shutdownAll");
            } catch (Throwable e) {
                Logger.w("CaffeineTile: can't shutdown tiles: " + e);
            }
        }
        mTileDeps = null;
        mInteractor = null;
        mHostContext = null;
        mTileClass = null;
        mModuleResources = null;
        mMainHandler = null;
    }

    private void hookTileImplConstructor() {
        try {
            Class<?> tileImpl = findClass(TILE_IMPL_CLASS);
            int hooks = 0;
            for (Constructor<?> constructor : tileImpl.getDeclaredConstructors()) {
                if (constructor.getParameterCount() != 9) {
                    continue;
                }
                Hooks.hook(constructor, chain -> {
                    Object[] deps = new Object[9];
                    for (int i = 0; i < deps.length; i++) {
                        deps[i] = chain.getArg(i);
                    }
                    captureTileDeps(deps);
                    return chain.proceed();
                });
                hooks++;
            }
            if (hooks == 0) {
                Logger.w("CaffeineTile: QSTileImpl constructor not found");
            }
        } catch (Throwable e) {
            Logger.w("CaffeineTile: can't hook QSTileImpl constructor: " + e);
        }
    }

    private void captureTileDeps(Object[] deps) {
        if (mUnloaded) {
            return;
        }
        if (mTileDeps == null) {
            mTileDeps = deps;
        }
        if (mHostContext == null && deps.length > 0) {
            captureHostContext(deps[0]);
        }
    }

    private void captureHostContext(Object host) {
        if (host == null || mHostContext != null) {
            return;
        }
        try {
            Object context = Reflect.getObjectField(host, "context");
            if (context instanceof Context ctx) {
                mHostContext = ctx;
            }
        } catch (Throwable ignored) {
        }
    }

    private void hookTileFactory(String className) {
        Class<?> factory;
        try {
            factory = findClass(className);
        } catch (Throwable e) {
            return;
        }
        int hooks = 0;
        for (Method method : factory.getDeclaredMethods()) {
            if (!"createTile".equals(method.getName())
                    || method.getParameterCount() != 1
                    || method.getParameterTypes()[0] != String.class) {
                continue;
            }
            try {
                Hooks.hook(method, chain -> {
                    Object arg0 = chain.getArg(0);
                    if (!(arg0 instanceof String spec) || !TILE_SPEC.equals(spec)) {
                        return chain.proceed();
                    }
                    if (!Prefs.getBoolean(R.string.key_display_caffeine_tile, false)) {
                        return null;
                    }
                    Object tile = createCaffeineTile(chain.getThisObject());
                    if (tile != null) {
                        return tile;
                    }
                    return chain.proceed();
                });
                hooks++;
            } catch (Throwable e) {
                Logger.w("CaffeineTile: can't hook " + className + ".createTile: " + e);
            }
        }
        if (hooks > 0) {
            Logger.i("CaffeineTile: hooked " + className + ".createTile (" + hooks + ")");
        }
    }

    private void hookCurrentTilesInteractor() {
        try {
            Class<?> interactorClass = findClass(CURRENT_TILES_INTERACTOR);
            int hooks = 0;
            for (Constructor<?> constructor : interactorClass.getDeclaredConstructors()) {
                try {
                    Hooks.hook(constructor, chain -> {
                        Object result = chain.proceed();
                        onInteractorAvailable(chain.getThisObject());
                        return result;
                    });
                    hooks++;
                } catch (Throwable e) {
                    Logger.w("CaffeineTile: can't hook interactor constructor: " + e);
                }
            }
            try {
                hooks += hookAllMethods(interactorClass, "getCurrentTilesSpecs", chain -> {
                    onInteractorAvailable(chain.getThisObject());
                    return chain.proceed();
                }).size();
                hooks += hookAllMethods(interactorClass, "createTile", chain -> {
                    if (mInteractor == null) {
                        onInteractorAvailable(chain.getThisObject());
                    }
                    return chain.proceed();
                }).size();
            } catch (Throwable e) {
                Logger.w("CaffeineTile: can't hook CurrentTilesInteractorImpl methods: " + e);
            }
            if (hooks == 0) {
                Logger.w("CaffeineTile: CurrentTilesInteractorImpl hook points not found");
            }
        } catch (Throwable e) {
            Logger.w("CaffeineTile: can't hook CurrentTilesInteractorImpl: " + e);
        }
    }

    private void hookEditPanel() {
        try {
            Class<?> editInteractor = findClass(EDIT_TILES_INTERACTOR);
            int hooks = hookAllMethods(editInteractor, "getTilesToEdit", chain -> {
                Object result = chain.proceed();
                if (!mUnloaded && result != null
                        && EDIT_TILES_MODEL.equals(result.getClass().getName())
                        && Prefs.getBoolean(R.string.key_display_caffeine_tile, false)) {
                    injectEditTile(result);
                }
                return result;
            }).size();
            if (hooks > 0) {
                Logger.i("CaffeineTile: hooked QS edit panel (" + hooks + ")");
            }
        } catch (Throwable e) {
            Logger.w("CaffeineTile: can't hook QS edit panel: " + e);
        }
    }

    private void onInteractorAvailable(Object interactor) {
        if (interactor == null || mUnloaded) {
            return;
        }
        if (mInteractor == null) {
            mInteractor = interactor;
        }
        if (mInLayoutSync) {
            return;
        }
        scheduleLayoutSync(0L);
    }

    private synchronized void scheduleLayoutSync(long delayMs) {
        if (mUnloaded || mLayoutConfirmed || mLayoutSyncScheduled || mMainHandler == null) {
            return;
        }
        mLayoutSyncScheduled = true;
        mMainHandler.postDelayed(mLayoutSyncRunnable, delayMs);
    }

    private void syncTileLayout() {
        if (mUnloaded || mLayoutConfirmed) {
            return;
        }
        Object interactor = mInteractor;
        if (interactor == null) {
            return;
        }
        if (++mPolls > MAX_POLLS) {
            if (!mSyncFailureLogged) {
                mSyncFailureLogged = true;
                Logger.w("CaffeineTile: gave up waiting for QS tile list");
            }
            return;
        }
        boolean enabled = Prefs.getBoolean(R.string.key_display_caffeine_tile, false);
        mInLayoutSync = true;
        try {
            List<?> specs;
            try {
                Object value = Reflect.callMethod(interactor, "getCurrentTilesSpecs");
                if (!(value instanceof List<?> list)) {
                    scheduleLayoutSync(POLL_INTERVAL_MS);
                    return;
                }
                specs = list;
            } catch (Throwable e) {
                if (!mSyncFailureLogged) {
                    mSyncFailureLogged = true;
                    Logger.w("CaffeineTile: can't read current QS tiles: " + e);
                }
                scheduleLayoutSync(POLL_INTERVAL_MS);
                return;
            }
            if (specs.isEmpty()) {
                scheduleLayoutSync(POLL_INTERVAL_MS);
                return;
            }
            boolean present = containsCaffeineSpec(specs);
            if (enabled == present) {
                mLayoutConfirmed = true;
                return;
            }
            if (mLayoutAttempts >= MAX_ADD_ATTEMPTS) {
                if (!mSyncFailureLogged) {
                    mSyncFailureLogged = true;
                    Logger.w("CaffeineTile: QS tile layout not updated after "
                            + mLayoutAttempts + " attempts");
                }
                return;
            }
            try {
                List<Object> newSpecs = new ArrayList<>(specs.size() + 1);
                for (Object spec : specs) {
                    if (!enabled && TILE_SPEC.equals(specOf(spec))) {
                        continue;
                    }
                    newSpecs.add(spec);
                }
                if (enabled) {
                    Object caffeineSpec = createTileSpec();
                    if (caffeineSpec == null) {
                        return;
                    }
                    newSpecs.add(caffeineSpec);
                }
                Reflect.callMethod(interactor, "setTiles", newSpecs);
                mLayoutAttempts++;
                Logger.i("CaffeineTile: requesting QS tile "
                        + (enabled ? "addition" : "removal") + " (" + mLayoutAttempts + ")");
            } catch (Throwable e) {
                mLayoutAttempts++;
                Logger.w("CaffeineTile: can't update QS tile layout: " + e);
            }
            scheduleLayoutSync(POLL_INTERVAL_MS);
        } finally {
            mInLayoutSync = false;
        }
    }

    private static boolean containsCaffeineSpec(List<?> specs) {
        for (Object spec : specs) {
            if (TILE_SPEC.equals(specOf(spec))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsEditTile(List<?> entries) {
        for (Object entry : entries) {
            try {
                Object tileSpec = Reflect.getObjectField(entry, "tileSpec");
                if (TILE_SPEC.equals(specOf(tileSpec))) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static String specOf(Object tileSpec) {
        if (tileSpec == null) {
            return null;
        }
        try {
            Object value = Reflect.getObjectField(tileSpec, "spec");
            if (value instanceof String spec) {
                return spec;
            }
        } catch (Throwable ignored) {
        }
        try {
            Object value = Reflect.callMethod(tileSpec, "getSpec");
            if (value instanceof String spec) {
                return spec;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Object createTileSpec() {
        try {
            Class<?> companion = findClass(TILE_SPEC_COMPANION);
            return Reflect.callStaticMethod(companion, "create", TILE_SPEC);
        } catch (Throwable e) {
            if (!mSyncFailureLogged) {
                mSyncFailureLogged = true;
                Logger.w("CaffeineTile: can't create TileSpec: " + e);
            }
            return null;
        }
    }

    private Object createCaffeineTile(Object factory) {
        if (mUnloaded || !Prefs.getBoolean(R.string.key_display_caffeine_tile, false)) {
            return null;
        }
        if (!ensureTileDependencies(factory)) {
            if (!mDepsFailureLogged) {
                mDepsFailureLogged = true;
                Logger.w("CaffeineTile: can't obtain QSTileImpl dependencies");
            }
            return null;
        }
        Class<?> tileClass = getTileClass();
        if (tileClass == null) {
            return null;
        }
        Context context = getHostContext();
        if (context == null) {
            Logger.w("CaffeineTile: no SystemUI context for tile creation");
            return null;
        }
        try {
            Resources resources = moduleResources(context);
            Drawable icon = loadIcon(resources, context);
            if (icon == null) {
                Logger.w("CaffeineTile: no icon for tile creation");
                return null;
            }
            String label = resources.getString(R.string.caffeine_tile_label);
            String on = resources.getString(R.string.caffeine_tile_accessibility_on);
            String off = resources.getString(R.string.caffeine_tile_accessibility_off);
            String infinite = resources.getString(R.string.caffeine_tile_infinite);
            Object[] deps = mTileDeps;
            if (deps == null || deps.length != 9) {
                return null;
            }
            Object[] args = new Object[14];
            System.arraycopy(deps, 0, args, 0, 9);
            args[9] = icon;
            args[10] = label;
            args[11] = on;
            args[12] = off;
            args[13] = infinite;
            Constructor<?> constructor = null;
            for (Constructor<?> candidate : tileClass.getDeclaredConstructors()) {
                if (candidate.getParameterCount() == 14) {
                    constructor = candidate;
                    break;
                }
            }
            if (constructor == null) {
                Logger.w("CaffeineTile: tile constructor not found");
                return null;
            }
            constructor.setAccessible(true);
            Object tile = constructor.newInstance(args);
            // 复刻 LegacyQSFactoryImpl.createTile 对新建图块的收尾处理。
            Object handlerObj = Reflect.getObjectField(tile, "mHandler");
            if (!(handlerObj instanceof Handler handler)) {
                Logger.w("CaffeineTile: tile handler unavailable");
                return null;
            }
            handler.sendEmptyMessage(MSG_INITIALIZE);
            handler.sendEmptyMessage(MSG_STALE);
            Reflect.callMethod(tile, "setTileSpec", TILE_SPEC);
            return tile;
        } catch (Throwable e) {
            Logger.w("CaffeineTile: can't create tile: " + e);
            return null;
        }
    }

    private boolean ensureTileDependencies(Object factory) {
        if (mTileDeps != null) {
            return true;
        }
        try {
            Object dependencyFactory = factory;
            try {
                Field legacyField = Reflect.findFieldIfExists(factory.getClass(), "legacyQsFactory");
                if (legacyField != null) {
                    Object legacy = legacyField.get(factory);
                    if (legacy != null) {
                        dependencyFactory = legacy;
                    }
                }
            } catch (Throwable ignored) {
            }
            Object host = null;
            try {
                Field lazyField = Reflect.findFieldIfExists(dependencyFactory.getClass(), "qsHostLazy");
                if (lazyField != null) {
                    Object lazy = lazyField.get(dependencyFactory);
                    if (lazy != null) {
                        host = Reflect.callMethod(lazy, "get");
                    }
                }
            } catch (Throwable ignored) {
            }
            if (host != null) {
                captureHostContext(host);
            }
            Object tileMapObj = null;
            for (String fieldName : new String[]{"tileMap", "mTileMap"}) {
                try {
                    Field field = Reflect.findFieldIfExists(dependencyFactory.getClass(), fieldName);
                    if (field != null) {
                        tileMapObj = field.get(dependencyFactory);
                        if (tileMapObj != null) {
                            break;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            if (!(tileMapObj instanceof Map<?, ?> tileMap)) {
                return false;
            }
            for (Object provider : tileMap.values()) {
                if (provider == null || mTileDeps != null) {
                    continue;
                }
                try {
                    Object dummy = Reflect.callMethod(provider, "get");
                    if (dummy != null) {
                        destroyDummyTile(dummy);
                    }
                } catch (Throwable e) {
                    Logger.w("CaffeineTile: tile dependency provider failed: " + e);
                }
            }
        } catch (Throwable e) {
            Logger.w("CaffeineTile: can't resolve tile dependencies: " + e);
        }
        return mTileDeps != null;
    }

    private void destroyDummyTile(Object dummy) {
        try {
            Reflect.callMethod(dummy, "destroy");
            return;
        } catch (Throwable ignored) {
        }
        try {
            Object handler = Reflect.getObjectField(dummy, "mHandler");
            if (handler instanceof Handler h) {
                h.sendEmptyMessage(MSG_DESTROY);
            }
        } catch (Throwable ignored) {
        }
    }

    private Class<?> getTileClass() {
        Class<?> tileClass = mTileClass;
        if (tileClass != null) {
            return tileClass;
        }
        synchronized (this) {
            if (mTileClass != null) {
                return mTileClass;
            }
            try {
                ApplicationInfo info = Reflect.framework().getModuleApplicationInfo();
                String apkPath = info != null ? info.sourceDir : null;
                if (apkPath == null) {
                    Logger.w("CaffeineTile: module APK path unavailable");
                    return null;
                }
                PathClassLoader childLoader = new PathClassLoader(apkPath, loader());
                tileClass = Class.forName(TILE_CLASS_NAME, true, childLoader);
                mTileClass = tileClass;
                return tileClass;
            } catch (Throwable e) {
                Logger.w("CaffeineTile: can't load tile class: " + e);
                return null;
            }
        }
    }

    private Context getHostContext() {
        Context context = mHostContext;
        if (context != null) {
            return context;
        }
        Object interactor = mInteractor;
        if (interactor != null) {
            try {
                Object flow = Reflect.getObjectField(interactor, "userContext");
                Object value = Reflect.callMethod(flow, "getValue");
                if (value instanceof Context ctx) {
                    mHostContext = ctx;
                    return ctx;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private void injectEditTile(Object model) {
        try {
            Object stockTilesObj = Reflect.getObjectField(model, "stockTiles");
            if (!(stockTilesObj instanceof List<?> stockTiles)) {
                return;
            }
            if (containsEditTile(stockTiles)) {
                return;
            }
            Context context = getHostContext();
            if (context == null) {
                if (!mContextFailureLogged) {
                    mContextFailureLogged = true;
                    Logger.w("CaffeineTile: no SystemUI context for edit panel");
                }
                return;
            }
            Resources resources = moduleResources(context);
            Drawable icon = loadIcon(resources, context);
            if (icon == null) {
                Logger.w("CaffeineTile: no icon for edit panel");
                return;
            }
            String label = resources.getString(R.string.caffeine_tile_label);
            Object entry = createEditTileData(icon, label);
            if (entry == null) {
                return;
            }
            @SuppressWarnings("unchecked")
            List<Object> mutableStock = (List<Object>) stockTiles;
            boolean added = false;
            try {
                mutableStock.add(entry);
                added = true;
            } catch (RuntimeException ignored) {
            }
            if (!added) {
                List<Object> copy = new ArrayList<>(mutableStock);
                copy.add(entry);
                Reflect.setObjectField(model, "stockTiles", copy);
            }
            Logger.i("CaffeineTile: added tile to QS edit panel");
        } catch (Throwable e) {
            if (!mEditFailureLogged) {
                mEditFailureLogged = true;
                Logger.w("CaffeineTile: can't add edit panel entry: " + e);
            }
        }
    }

    private Object createEditTileData(Drawable icon, String label) throws Exception {
        Class<?> tileSpecClass = findClass(TILE_SPEC_CLASS);
        Class<?> companionClass = findClass(TILE_SPEC_COMPANION);
        Object tileSpec = Reflect.callStaticMethod(companionClass, "create", TILE_SPEC);
        Class<?> contentDescriptionClass = findClass(CONTENT_DESCRIPTION_CLASS);
        Class<?> contentDescriptionLoadedClass = findClass(CONTENT_DESCRIPTION_LOADED_CLASS);
        Constructor<?> cdConstructor = contentDescriptionLoadedClass.getDeclaredConstructor(String.class);
        cdConstructor.setAccessible(true);
        Object contentDescription = cdConstructor.newInstance(label);
        Class<?> iconClass = findClass(ICON_CLASS);
        Class<?> iconLoadedClass = findClass(ICON_LOADED_CLASS);
        Constructor<?> iconConstructor = iconLoadedClass.getDeclaredConstructor(
                Drawable.class, contentDescriptionClass, Integer.class, String.class);
        iconConstructor.setAccessible(true);
        Object iconLoaded = iconConstructor.newInstance(icon, contentDescription, null, null);
        Class<?> textClass = findClass(TEXT_CLASS);
        Class<?> textLoadedClass = findClass(TEXT_LOADED_CLASS);
        Constructor<?> textConstructor = textLoadedClass.getDeclaredConstructor(String.class);
        textConstructor.setAccessible(true);
        Object textLoaded = textConstructor.newInstance(label);
        Class<?> categoryClass = findClass(TILE_CATEGORY_CLASS);
        Object category = Reflect.findField(categoryClass, "DISPLAY").get(null);
        Class<?> editTileDataClass = findClass(EDIT_TILE_DATA_CLASS);
        Constructor<?> dataConstructor = editTileDataClass.getDeclaredConstructor(
                tileSpecClass, iconClass, textClass, textLoadedClass, iconLoadedClass, categoryClass);
        dataConstructor.setAccessible(true);
        return dataConstructor.newInstance(tileSpec, iconLoaded, textLoaded, null, null, category);
    }

    private Resources moduleResources(Context context) throws Exception {
        Resources resources = mModuleResources;
        if (resources != null) {
            return resources;
        }
        synchronized (this) {
            if (mModuleResources != null) {
                return mModuleResources;
            }
            ApplicationInfo info = Reflect.framework().getModuleApplicationInfo();
            resources = context.getPackageManager().getResourcesForApplication(info);
            mModuleResources = resources;
            return resources;
        }
    }

    @SuppressLint("UseCompatLoadingForDrawables")
    private Drawable loadIcon(Resources resources, Context context) {
        try {
            Drawable icon = resources.getDrawable(R.drawable.ic_qs_caffeine, null);
            if (icon != null) {
                return icon;
            }
        } catch (Throwable e) {
            Logger.w("CaffeineTile: module icon unavailable: " + e);
        }
        try {
            return context.getDrawable(android.R.drawable.ic_lock_idle_charging);
        } catch (Throwable e) {
            return null;
        }
    }
}
