package me.dreamvoid.mtweaks.xposed.system;

import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.View;
import li.lingfeng.ltweaks.lib.XposedLoad;
import me.dreamvoid.mtweaks.prefs.PackageNames;
import me.dreamvoid.mtweaks.utils.Logger;
import me.dreamvoid.mtweaks.xposed.core.FeatureModule;
import me.dreamvoid.mtweaks.xposed.core.Hooks;
import me.dreamvoid.mtweaks.xposed.core.Reflect;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 在快捷设置亮度滑条右侧添加自动调节亮度切换按钮。
 */
@XposedLoad(packages = PackageNames.SYSTEMUI, prefs = "key_display_qs_auto_brightness")
public class XposedQuickSettingsAutoBrightness extends FeatureModule {

    private static final String BRIGHTNESS_SLIDER_KT = "com.android.systemui.brightness.ui.compose.BrightnessSliderKt";
    private static final String COMPOSER_CLASS = "androidx.compose.runtime.Composer";
    private static final String MODIFIER_CLASS = "androidx.compose.ui.Modifier";
    private static final String FUNCTION0_CLASS = "kotlin.jvm.functions.Function0";
    private static final String FUNCTION2_CLASS = "kotlin.jvm.functions.Function2";
    private static final String FUNCTION3_CLASS = "kotlin.jvm.functions.Function3";
    private static final String INT_RANGE_CLASS = "kotlin.ranges.IntRange";
    private static final String UNIT_CLASS = "kotlin.Unit";
    private static final String SNAPSHOT_STATE_KT = "androidx.compose.runtime.SnapshotStateKt";
    private static final String SNAPSHOT_STATE_KT_IMPL = "androidx.compose.runtime.SnapshotStateKt__SnapshotStateKt";
    private static final String PADDING_KT = "androidx.compose.foundation.layout.PaddingKt";
    private static final String ICON_BUTTON_KT = "androidx.compose.material3.IconButtonKt";
    private static final String ICON_BUTTON_DEFAULTS_CLASS = "androidx.compose.material3.IconButtonDefaults";
    private static final String ICON_KT = "androidx.compose.material3.IconKt";
    private static final String ANIMATION_KT = "androidx.compose.animation.SingleValueAnimationKt";
    private static final String ANIMATE_STATE_KT = "androidx.compose.animation.core.AnimateAsStateKt";
    private static final String SIZE_KT = "androidx.compose.foundation.layout.SizeKt";
    private static final String BACKGROUND_KT = "androidx.compose.foundation.BackgroundKt";
    private static final String CLIP_KT = "androidx.compose.ui.draw.ClipKt";
    private static final String OFFSET_KT = "androidx.compose.foundation.layout.OffsetKt";
    private static final String BOX_SCOPE_INSTANCE = "androidx.compose.foundation.layout.BoxScopeInstance";
    private static final String ROUNDED_CORNER_SHAPE_KT = "androidx.compose.foundation.shape.RoundedCornerShapeKt";
    private static final String ALIGNMENT_COMPANION = "androidx.compose.ui.Alignment$Companion";
    private static final String LOCAL_VIEW_KT = "androidx.compose.ui.platform.AndroidCompositionLocals_androidKt";
    private static final String STATE_CLASS = "androidx.compose.runtime.State";
    private static final String COLOR_SCHEME_KT = "androidx.compose.material3.ColorSchemeKt";
    private static final String MATERIAL_THEME_KT = "androidx.compose.material3.MaterialThemeKt";
    private static final String ANDROID_COLOR_SCHEME_KT = "com.android.compose.theme.AndroidColorSchemeKt";
    private static final String COLOR_CLASS = "androidx.compose.ui.graphics.Color";
    private static final String SHAPE_CLASS = "androidx.compose.ui.graphics.Shape";
    private static final String BITMAP_PAINTER_CLASS = "androidx.compose.ui.graphics.painter.BitmapPainter";
    private static final String ANDROID_IMAGE_BITMAP_CLASS = "androidx.compose.ui.graphics.AndroidImageBitmap";

    private static final int MODE_MANUAL = 0;
    private static final int MODE_AUTOMATIC = 1;
    // UserHandle.USER_CURRENT，SDK 未公开该常量。
    private static final int USER_CURRENT = -2;
    private static final float ICON_SIZE_DP = 24f;
    private static final float ACTIVE_CORNER_RADIUS_DP = 14f;
    private static final int GROUP_KEY = 0x4d545741;
    private static final int ANIMATION_DEFAULT_MASK = 0x06;
    private static final int ICON_BUTTON_COLORS_DEFAULT_MASK = 0x08;
    // Compose 生成代码的 $changed 位模式：每参数 3 位，值 4 表示已变化。
    private static final int ICON_BUTTON_CHANGED_ALL = 0x124924;
    private static final int ICON_CHANGED_ALL = 0x924;

    private Handler mHandler;
    private Context mContext;
    private ContentObserver mObserver;
    private AutoBrightnessButtonRenderer mRenderer;
    private boolean mInitialized;
    private volatile boolean mUnloaded;
    private volatile boolean mAutoMode;
    private ComposeState mAutoModeState;
    private final Map<Object, Boolean> mHandledModifiers = Collections.synchronizedMap(new WeakHashMap<>());
    private final ThreadLocal<Boolean> mInSliderRestart = new ThreadLocal<>();

    private Class<?> mComposerClass;
    private Class<?> mModifierClass;
    private Class<?> mFunction0Class;
    private Class<?> mFunction2Class;
    private Class<?> mShapeClass;
    private Object mUnitInstance;
    private Method mPaddingMethod;
    private Method mIconButtonMethod;
    private Method mIconMethod;
    private Method mAnimateColorMethod;
    private Method mAnimateDpMethod;
    private Method mRoundedCornerShapeMethod;
    private Method mSizeMethod;
    private Method mBackgroundMethod;
    private Method mClipMethod;
    private Method mOffsetMethod;
    private Method mAlignMethod;
    private Method mComposerConsumeMethod;
    private Method mStateGetValueMethod;
    private Method mIconButtonDefaultColorsMethod;
    private Constructor<?> mBitmapPainterConstructor;
    private Object mBoxScopeInstance;
    private Object mModifierInstance;
    private Object mIconModifier;
    private Object mAlignmentCenterStart;
    private Object mAlignmentCenterEnd;
    private Object mIconButtonDefaultsInstance;
    private Object mLocalViewLocal;
    private Object mLocalColorSchemeLocal;
    private Object mLocalMaterialThemeLocal;
    private Object mLocalAndroidColorSchemeLocal;
    private Object mOnPainter;
    private Object mOffPainter;
    private Object mButtonScopeLambda;
    private Field mColorValueField;
    private boolean mComposeReflectionResolved;
    private boolean mComposeReflectionFailed;
    private boolean mEmitFailureLogged;

    @Override
    protected void onLoad() {
        mHandler = new Handler(Looper.getMainLooper());
        Context context = resolveSystemUiContext();
        if (context != null) {
            initialize(context);
        }
        hookContainerModifier();
        hookSliderRestartLambda();
        hookSlider();
    }

    private void hookContainerModifier() {
        try {
            Class<?> cls = findClass(BRIGHTNESS_SLIDER_KT);
            int hooks = hookAllMethods(cls, "BrightnessSliderContainer", chain -> {
                if (mUnloaded || !ensureContext() || !ensureComposeReflection()) {
                    return chain.proceed();
                }
                try {
                    List<Object> args = chain.getArgs();
                    int modifierIndex = -1;
                    for (int i = 0; i < args.size(); i++) {
                        Object arg = args.get(i);
                        if (arg != null && mModifierClass.isInstance(arg)) {
                            modifierIndex = i;
                            break;
                        }
                    }
                    if (modifierIndex < 0) {
                        return chain.proceed();
                    }
                    Object modifier = args.get(modifierIndex);
                    Object padded = padContainerModifier(modifier);
                    if (padded == null || padded == modifier) {
                        return chain.proceed();
                    }
                    Object[] newArgs = args.toArray();
                    newArgs[modifierIndex] = padded;
                    return chain.proceed(newArgs);
                } catch (Throwable e) {
                    Logger.w("QS auto brightness: container modifier hook failed: " + e);
                    return chain.proceed();
                }
            }).size();
            if (hooks > 0) {
                Logger.i("QS auto brightness: hooked BrightnessSliderContainer (" + hooks + ")");
            } else {
                Logger.w("QS auto brightness: BrightnessSliderContainer not hooked");
            }
        } catch (Throwable e) {
            Logger.w("QS auto brightness: can't hook BrightnessSliderContainer: " + e);
        }
    }

    private Object padContainerModifier(Object original) {
        if (original == null) {
            original = mModifierInstance;
        }
        if (original == null || mHandledModifiers.containsKey(original)) {
            return original;
        }
        try {
            Object padded = mPaddingMethod.invoke(null, original, 0f, 0f, AutoBrightnessButtonRenderer.TOTAL_WIDTH_DP, 0f);
            if (padded != null) {
                mHandledModifiers.put(padded, Boolean.TRUE);
            }
            return padded;
        } catch (Throwable e) {
            Logger.w("QS auto brightness: can't pad container modifier: " + e);
            return original;
        }
    }

    // BrightnessSlider 自身的重组由编译生成的 restart lambda 触发；
    // 该调用不能再向外发射按钮，否则会在子节点重组时破坏分组表。
    private void hookSliderRestartLambda() {
        try {
            Class<?> kt = findClass(BRIGHTNESS_SLIDER_KT);
            ClassLoader classLoader = kt.getClassLoader();
            Set<Class<?>> candidates = new LinkedHashSet<>();
            Collections.addAll(candidates, kt.getDeclaredClasses());
            for (int i = 0; i < 64; i++) {
                try {
                    candidates.add(Class.forName(BRIGHTNESS_SLIDER_KT + "$$ExternalSyntheticLambda" + i, false, classLoader));
                } catch (Throwable ignored) {
                }
            }
            Class<?> intRangeClass = findClass(INT_RANGE_CLASS);
            Class<?> function3Class = findClass(FUNCTION3_CLASS);
            int hooked = 0;
            for (Class<?> cls : candidates) {
                if (!hasFieldOfType(cls, intRangeClass) || !hasFieldOfType(cls, function3Class)) {
                    continue;
                }
                Method invoke = null;
                for (Method method : cls.getDeclaredMethods()) {
                    if (method.getName().equals("invoke") && method.getParameterCount() == 2 && method.getReturnType() == Object.class) {
                        invoke = method;
                        break;
                    }
                }
                if (invoke == null) {
                    continue;
                }
                try {
                    Hooks.hook(invoke, chain -> {
                        if (mUnloaded) {
                            return chain.proceed();
                        }
                        Boolean previous = mInSliderRestart.get();
                        mInSliderRestart.set(Boolean.TRUE);
                        try {
                            return chain.proceed();
                        } finally {
                            if (previous != null) {
                                mInSliderRestart.set(previous);
                            } else {
                                mInSliderRestart.remove();
                            }
                        }
                    });
                    ++hooked;
                } catch (Throwable e) {
                    Logger.w("QS auto brightness: can't hook slider restart lambda: " + e);
                }
            }
            Logger.i("QS auto brightness: hooked slider restart lambda (" + hooked + ")");
        } catch (Throwable e) {
            Logger.w("QS auto brightness: can't find slider restart lambda: " + e);
        }
    }

    private void hookSlider() {
        try {
            Class<?> cls = findClass(BRIGHTNESS_SLIDER_KT);
            int hooks = hookAllMethods(cls, "BrightnessSlider", chain -> {
                if (mUnloaded || !ensureContext() || !ensureComposeReflection()) {
                    return chain.proceed();
                }
                if (Boolean.TRUE.equals(mInSliderRestart.get())) {
                    return chain.proceed();
                }
                try {
                    List<Object> args = chain.getArgs();
                    int modifierIndex = -1;
                    Object composer = null;
                    for (int i = 0; i < args.size(); i++) {
                        Object arg = args.get(i);
                        if (arg == null) {
                            continue;
                        }
                        if (composer == null && mComposerClass.isInstance(arg)) {
                            composer = arg;
                        }
                        if (modifierIndex < 0 && mModifierClass.isInstance(arg)) {
                            modifierIndex = i;
                        }
                    }
                    if (composer == null) {
                        return chain.proceed();
                    }
                    if (modifierIndex >= 0) {
                        Object originalModifier = args.get(modifierIndex);
                        Object aligned = alignModifier(originalModifier == null ? mModifierInstance : originalModifier, mAlignmentCenterStart);
                        if (aligned != null && aligned != originalModifier) {
                            Object[] newArgs = args.toArray();
                            newArgs[modifierIndex] = aligned;
                            Object result = chain.proceed(newArgs);
                            if (!mUnloaded) {
                                emitButtonRestart(composer);
                            }
                            return result;
                        }
                    }
                    Object result = chain.proceed();
                    if (!mUnloaded) {
                        emitButtonRestart(composer);
                    }
                    return result;
                } catch (Throwable e) {
                    Logger.w("QS auto brightness: slider hook failed: " + e);
                    return chain.proceed();
                }
            }).size();
            if (hooks > 0) {
                Logger.i("QS auto brightness: hooked BrightnessSlider (" + hooks + ")");
            } else {
                Logger.w("QS auto brightness: BrightnessSlider not hooked");
            }
        } catch (Throwable e) {
            Logger.w("QS auto brightness: can't hook BrightnessSlider: " + e);
        }
    }

    private boolean ensureComposeReflection() {
        if (mComposeReflectionResolved) {
            return !mComposeReflectionFailed;
        }
        mComposeReflectionResolved = true;
        try {
            mComposerClass = findClass(COMPOSER_CLASS);
            mModifierClass = findClass(MODIFIER_CLASS);
            mFunction0Class = findClass(FUNCTION0_CLASS);
            mFunction2Class = findClass(FUNCTION2_CLASS);
            mShapeClass = findClass(SHAPE_CLASS);
            try {
                Class<?> unitClass = findClass(UNIT_CLASS);
                Field instance = unitClass.getField("INSTANCE");
                mUnitInstance = instance.get(null);
            } catch (Throwable ignored) {
            }
            mPaddingMethod = resolvePaddingMethod();
            mIconButtonMethod = findMethodMatching(findClass(ICON_BUTTON_KT), m -> {
                if (!m.getName().equals("IconButton") || m.getParameterCount() < 6) {
                    return false;
                }
                return hasParam(m, mComposerClass) && hasParam(m, mModifierClass) && hasParam(m, mFunction0Class) && hasParam(m, mFunction2Class) && hasParamName(m, "IconButtonColors");
            });
            mIconMethod = findMethodMatching(findClass(ICON_KT), m -> m.getName().startsWith("Icon-") && m.getParameterCount() >= 5 && m.getParameterTypes()[0].getName().endsWith("Painter"));
            mAnimateColorMethod = findMethodMatching(findClass(ANIMATION_KT), m -> m.getName().startsWith("animateColorAsState") && hasParam(m, mComposerClass));
            mAnimateDpMethod = findMethodMatching(findClass(ANIMATE_STATE_KT), m -> m.getName().startsWith("animateDpAsState") && hasParam(m, mComposerClass));
            mRoundedCornerShapeMethod = findMethodMatching(findClass(ROUNDED_CORNER_SHAPE_KT), m -> m.getName().startsWith("RoundedCornerShape") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == float.class && mShapeClass.isAssignableFrom(m.getReturnType()));
            mSizeMethod = findMethodMatching(findClass(SIZE_KT), m -> m.getName().startsWith("size-") && m.getParameterCount() == 2 && m.getParameterTypes()[0] == mModifierClass && m.getParameterTypes()[1] == float.class);
            mBackgroundMethod = findMethodMatching(findClass(BACKGROUND_KT), m -> m.getName().startsWith("background-") && m.getParameterCount() == 3 && m.getParameterTypes()[0] == mModifierClass && m.getParameterTypes()[1] == long.class);
            mClipMethod = findMethodMatching(findClass(CLIP_KT), m -> m.getName().equals("clip") && m.getParameterCount() == 2 && m.getParameterTypes()[0] == mModifierClass);
            mOffsetMethod = findMethodMatching(findClass(OFFSET_KT), m -> m.getName().startsWith("offset-") && m.getParameterCount() == 3 && m.getParameterTypes()[0] == mModifierClass && m.getParameterTypes()[1] == float.class && m.getParameterTypes()[2] == float.class);
            Class<?> boxScopeClass = findClass(BOX_SCOPE_INSTANCE);
            mAlignMethod = findMethodMatching(boxScopeClass, m -> m.getName().equals("align") && m.getParameterCount() == 2 && m.getParameterTypes()[0] == mModifierClass);
            mBoxScopeInstance = findStaticFieldValue(boxScopeClass, boxScopeClass);
            mModifierInstance = resolveModifierInstance();
            if (mModifierInstance != null && mSizeMethod != null) {
                mIconModifier = mSizeMethod.invoke(null, mModifierInstance, ICON_SIZE_DP);
            }
            mAlignmentCenterStart = resolveAlignment("CenterStart");
            mAlignmentCenterEnd = resolveAlignment("CenterEnd");
            mComposerConsumeMethod = findMethodMatching(mComposerClass, m -> m.getName().equals("consume") && m.getParameterCount() == 1);
            mLocalViewLocal = findStaticFieldValue(findClass(LOCAL_VIEW_KT), findClass("androidx.compose.runtime.CompositionLocal"));
            try {
                mLocalColorSchemeLocal = findStaticFieldByName(findClass(COLOR_SCHEME_KT), "LocalColorScheme");
            } catch (Throwable ignored) {
            }
            try {
                mLocalMaterialThemeLocal = findStaticFieldByName(findClass(MATERIAL_THEME_KT), "_localMaterialTheme");
            } catch (Throwable ignored) {
            }
            try {
                mLocalAndroidColorSchemeLocal = findStaticFieldByName(findClass(ANDROID_COLOR_SCHEME_KT), "LocalAndroidColorScheme");
            } catch (Throwable ignored) {
            }
            Class<?> stateClass = findClass(STATE_CLASS);
            mStateGetValueMethod = findMethodMatching(stateClass, m -> m.getName().equals("getValue") && m.getParameterCount() == 0);
            mColorValueField = findField(findClass(COLOR_CLASS), "value");
            if (mColorValueField != null) {
                mColorValueField.setAccessible(true);
            }
            Class<?> androidImageBitmapClass = findClass(ANDROID_IMAGE_BITMAP_CLASS);
            mBitmapPainterConstructor = findClass(BITMAP_PAINTER_CLASS).getConstructor(androidImageBitmapClass);
            try {
                Class<?> defaultsClass = findClass(ICON_BUTTON_DEFAULTS_CLASS);
                mIconButtonDefaultsInstance = findStaticFieldValue(defaultsClass, defaultsClass);
                mIconButtonDefaultColorsMethod = findMethodMatching(defaultsClass, m -> m.getName().equals("iconButtonColors") && m.getParameterCount() == 1 && hasParam(m, mComposerClass));
            } catch (Throwable ignored) {
            }
            if (mPaddingMethod == null
                    || mIconButtonMethod == null
                    || mIconMethod == null
                    || mAnimateColorMethod == null
                    || mAnimateDpMethod == null
                    || mRoundedCornerShapeMethod == null
                    || mSizeMethod == null
                    || mBackgroundMethod == null
                    || mClipMethod == null
                    || mOffsetMethod == null
                    || mAlignMethod == null
                    || mBoxScopeInstance == null
                    || mModifierInstance == null
                    || mIconModifier == null
                    || mAlignmentCenterStart == null
                    || mAlignmentCenterEnd == null
                    || mComposerConsumeMethod == null
                    || mLocalViewLocal == null
                    || (mLocalColorSchemeLocal == null && mLocalMaterialThemeLocal == null)
                    || mStateGetValueMethod == null
                    || mColorValueField == null
                    || mBitmapPainterConstructor == null) {
                throw new NoSuchMethodException("Compose API incomplete");
            }
            if (mRenderer != null) {
                mOnPainter = createBitmapPainter(mRenderer.getOnBitmap());
                mOffPainter = createBitmapPainter(mRenderer.getOffBitmap());
            }
        } catch (Throwable e) {
            mComposeReflectionFailed = true;
            Logger.w("QS auto brightness: Compose reflection unavailable: " + e);
        }
        return !mComposeReflectionFailed;
    }

    private Method resolvePaddingMethod() {
        try {
            Class<?> cls = findClass(PADDING_KT);
            return findMethodMatching(cls, m -> {
                if (!m.getName().startsWith("padding") || m.getReturnType() != mModifierClass || m.getParameterCount() != 5) {
                    return false;
                }
                Class<?>[] types = m.getParameterTypes();
                if (types[0] != mModifierClass) {
                    return false;
                }
                for (int i = 1; i < types.length; i++) {
                    if (types[i] != float.class) {
                        return false;
                    }
                }
                return true;
            });
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Object resolveModifierInstance() {
        try {
            for (Field field : mModifierClass.getFields()) {
                if (Modifier.isStatic(field.getModifiers()) && mModifierClass.isAssignableFrom(field.getType())) {
                    Object value = field.get(null);
                    if (value != null) {
                        return value;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> companion = findClass(MODIFIER_CLASS + "$Companion");
            for (Field field : companion.getFields()) {
                if (Modifier.isStatic(field.getModifiers()) && mModifierClass.isAssignableFrom(field.getType())) {
                    Object value = field.get(null);
                    if (value != null) {
                        return value;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Object resolveAlignment(String name) {
        try {
            Class<?> companion = findClass(ALIGNMENT_COMPANION);
            Field field = companion.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Object createBitmapPainter(Bitmap bitmap) throws Exception {
        if (bitmap == null || mBitmapPainterConstructor == null) {
            return null;
        }
        Class<?> imageBitmapClass = mBitmapPainterConstructor.getParameterTypes()[0];
        Constructor<?> imageBitmapConstructor = imageBitmapClass.getConstructor(Bitmap.class);
        Object imageBitmap = imageBitmapConstructor.newInstance(bitmap);
        return mBitmapPainterConstructor.newInstance(imageBitmap);
    }

    private static final class ComposeState {
        private final Object state;
        private final Method getter;
        private final Method setter;

        ComposeState(Object state, Method getter, Method setter) {
            this.state = state;
            this.getter = getter;
            this.setter = setter;
        }

        Object get() {
            try {
                return getter.invoke(state);
            } catch (Throwable ignored) {
                return null;
            }
        }

        void set(Object value) {
            try {
                setter.invoke(state, value);
            } catch (Throwable ignored) {
            }
        }
    }

    private ComposeState createComposeState(Object initial) throws Exception {
        Object state = null;
        for (String className : new String[]{SNAPSHOT_STATE_KT, SNAPSHOT_STATE_KT_IMPL}) {
            try {
                Class<?> cls = findClass(className);
                Method policyMethod = findMethodMatching(cls, m -> Modifier.isStatic(m.getModifiers()) && m.getName().equals("structuralEqualityPolicy") && m.getParameterCount() == 0);
                Object policy = policyMethod == null ? null : policyMethod.invoke(null);
                Method factory = findMethodMatching(cls, m -> Modifier.isStatic(m.getModifiers())
                        && m.getName().equals("mutableStateOf")
                        && m.getParameterCount() == 2
                        && m.getParameterTypes()[0] == Object.class
                        && m.getParameterTypes()[1].getName().contains("SnapshotMutationPolicy"));
                if (factory != null && policy != null) {
                    try {
                        state = factory.invoke(null, initial, policy);
                    } catch (Throwable ignored) {
                    }
                }
                if (state == null) {
                    Method defaultFactory = findMethodMatching(cls, m -> Modifier.isStatic(m.getModifiers()) && m.getName().equals("mutableStateOf$default") && (m.getParameterCount() == 1 || m.getParameterCount() == 4));
                    if (defaultFactory != null) {
                        if (defaultFactory.getParameterCount() == 1) {
                            state = defaultFactory.invoke(null, initial);
                        } else {
                            state = defaultFactory.invoke(null, initial, null, 2, null);
                        }
                    }
                }
                if (state != null) {
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        if (state == null) {
            throw new NoSuchMethodException("mutableStateOf");
        }
        Method getter = Reflect.findMethodExact(state.getClass(), "getValue");
        Method setter = Reflect.findMethodExact(state.getClass(), "setValue", Object.class);
        return new ComposeState(state, getter, setter);
    }

    private Object alignModifier(Object modifier, Object alignment) {
        if (modifier == null || alignment == null || mAlignMethod == null || mBoxScopeInstance == null) {
            return modifier;
        }
        try {
            Object aligned = mAlignMethod.invoke(mBoxScopeInstance, modifier, alignment);
            return aligned != null ? aligned : modifier;
        } catch (Throwable e) {
            return modifier;
        }
    }

    private void emitButtonRestart(Object composer) {
        if (composer == null) {
            return;
        }
        Object startResult;
        try {
            startResult = Reflect.callMethod(composer, "startRestartGroup", GROUP_KEY);
        } catch (Throwable e) {
            if (!mEmitFailureLogged) {
                mEmitFailureLogged = true;
                Logger.e("QS auto brightness: startRestartGroup failed: " + e, e);
            }
            return;
        }
        Object groupComposer = mComposerClass.isInstance(startResult) ? startResult : composer;
        try {
            if (!mUnloaded && mRenderer != null && mAutoModeState != null) {
                markCurrentScopeUsed(groupComposer);
                emitAutoBrightnessButtonBody(groupComposer);
            }
        } catch (Throwable e) {
            if (!mEmitFailureLogged) {
                mEmitFailureLogged = true;
                Throwable cause = unwrapReflection(e);
                Logger.e("QS auto brightness: can't emit Compose button: " + cause, cause);
            }
        } finally {
            Object scope = null;
            try {
                scope = Reflect.callMethod(groupComposer, "endRestartGroup");
            } catch (Throwable e) {
                Logger.w("QS auto brightness: endRestartGroup failed: " + e);
            }
            if (scope == null) {
                Logger.w("QS auto brightness: endRestartGroup returned null");
            } else if (mFunction2Class != null && mUnitInstance != null) {
                try {
                    if (mButtonScopeLambda == null) {
                        mButtonScopeLambda = createFunctionProxy(mFunction2Class, args -> {
                            if (args != null && args.length > 0 && args[0] != null) {
                                emitButtonRestart(args[0]);
                            }
                            return mUnitInstance;
                        });
                    }
                    Reflect.callMethod(scope, "updateScope", mButtonScopeLambda);
                } catch (Throwable e) {
                    Logger.w("QS auto brightness: updateScope failed: " + e);
                }
            }
        }
    }

    private void emitAutoBrightnessButtonBody(Object composer) {
        try {
            Object autoValue = mAutoModeState.get();
            boolean autoMode = autoValue instanceof Boolean value ? value : mAutoMode;
            int primary = mRenderer.getPrimary();
            int onPrimary = mRenderer.getOnPrimary();
            int offBackground = mRenderer.getOffBackground();
            int onSurface = mRenderer.getOnSurface();
            Object colorScheme = readMaterialColorScheme(composer);
            if (colorScheme != null) {
                primary = readColorField(colorScheme, "primary", primary);
                onPrimary = readColorField(colorScheme, "onPrimary", onPrimary);
                onSurface = readColorField(colorScheme, "onSurface", onSurface);
            }
            Object androidScheme = readCompositionLocal(composer, mLocalAndroidColorSchemeLocal);
            if (androidScheme != null) {
                offBackground = readColorField(androidScheme, "surfaceEffect1", offBackground);
            }
            long targetBackground = packColor(autoMode ? primary : offBackground);
            long targetTint = packColor(autoMode ? onPrimary : onSurface);
            float targetCornerRadius = autoMode ? ACTIVE_CORNER_RADIUS_DP : AutoBrightnessButtonRenderer.BUTTON_SIZE_DP / 2f;
            Object backgroundState = animateColorAsState(composer, targetBackground);
            Object tintState = animateColorAsState(composer, targetTint);
            Object cornerState = animateDpAsState(composer, targetCornerRadius);
            long backgroundColor = readColorState(backgroundState, targetBackground);
            long tintColor = readColorState(tintState, targetTint);
            float cornerRadius = readDpState(cornerState, targetCornerRadius);
            Object shape = createRoundedCornerShape(cornerRadius);
            Object painter = autoMode ? mOnPainter : mOffPainter;
            if (painter == null) {
                painter = autoMode ? createBitmapPainter(mRenderer.getOnBitmap()) : createBitmapPainter(mRenderer.getOffBitmap());
                if (autoMode) {
                    mOnPainter = painter;
                } else {
                    mOffPainter = painter;
                }
            }
            String description = mRenderer.getDescription(autoMode);
            View composeView = readLocalView(composer);
            Object modifier = buildButtonModifier(backgroundColor, shape);
            Object onClick = createFunctionProxy(mFunction0Class, args -> {
                if (!mUnloaded) {
                    performHaptic(composeView);
                    toggleAutoMode();
                }
                return mUnitInstance;
            });
            final Object finalPainter = painter;
            final String finalDescription = description;
            final long finalTint = tintColor;
            Object content = createFunctionProxy(mFunction2Class, args -> {
                if (!mUnloaded && args != null && args.length > 0 && args[0] != null) {
                    emitIcon(args[0], finalPainter, finalDescription, finalTint);
                }
                return mUnitInstance;
            });
            invokeIconButton(composer, modifier, onClick, content, shape);
        } catch (Throwable e) {
            Throwable cause = unwrapReflection(e);
            throw new RuntimeException(cause);
        }
    }

    private Object animateColorAsState(Object composer, long targetColor) {
        if (mAnimateColorMethod == null) {
            return null;
        }
        try {
            Class<?>[] types = mAnimateColorMethod.getParameterTypes();
            Object[] args = new Object[types.length];
            int intIndex = 0;
            for (int i = 0; i < types.length; i++) {
                Class<?> type = types[i];
                if (type == long.class) {
                    args[i] = targetColor;
                } else if (type == mComposerClass) {
                    args[i] = composer;
                } else if (type == int.class) {
                    args[i] = intIndex == 0 ? -1 : ANIMATION_DEFAULT_MASK;
                    ++intIndex;
                }
            }
            return mAnimateColorMethod.invoke(null, args);
        } catch (Throwable e) {
            if (!mEmitFailureLogged) {
                mEmitFailureLogged = true;
                Throwable cause = unwrapReflection(e);
                Logger.e("QS auto brightness: animateColorAsState failed: " + cause, cause);
            }
            return null;
        }
    }

    private Object animateDpAsState(Object composer, float targetDp) {
        if (mAnimateDpMethod == null) {
            return null;
        }
        try {
            Class<?>[] types = mAnimateDpMethod.getParameterTypes();
            Object[] args = new Object[types.length];
            int intIndex = 0;
            for (int i = 0; i < types.length; i++) {
                Class<?> type = types[i];
                if (type == float.class) {
                    args[i] = targetDp;
                } else if (type == mComposerClass) {
                    args[i] = composer;
                } else if (type == int.class) {
                    args[i] = intIndex == 0 ? -1 : ANIMATION_DEFAULT_MASK;
                    ++intIndex;
                }
            }
            return mAnimateDpMethod.invoke(null, args);
        } catch (Throwable e) {
            if (!mEmitFailureLogged) {
                mEmitFailureLogged = true;
                Throwable cause = unwrapReflection(e);
                Logger.e("QS auto brightness: animateDpAsState failed: " + cause, cause);
            }
            return null;
        }
    }

    private long readColorState(Object state, long fallback) {
        if (state == null || mStateGetValueMethod == null) {
            return fallback;
        }
        try {
            Object value = mStateGetValueMethod.invoke(state);
            if (value instanceof Long number) {
                return number;
            }
            if (value != null && mColorValueField != null) {
                Object raw = mColorValueField.get(value);
                if (raw instanceof Long number) {
                    return number;
                }
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private float readDpState(Object state, float fallback) {
        if (state == null || mStateGetValueMethod == null) {
            return fallback;
        }
        try {
            Object value = mStateGetValueMethod.invoke(state);
            if (value instanceof Float number) {
                return number;
            }
            if (value != null) {
                Field valueField = Reflect.findFieldIfExists(value.getClass(), "value");
                if (valueField != null) {
                    Object raw = valueField.get(value);
                    if (raw instanceof Float number) {
                        return number;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private Object createRoundedCornerShape(float radiusDp) throws Exception {
        return mRoundedCornerShapeMethod.invoke(null, radiusDp);
    }

    private Object readMaterialColorScheme(Object composer) {
        Object theme = readCompositionLocal(composer, mLocalMaterialThemeLocal);
        if (theme != null) {
            Field field = Reflect.findFieldIfExists(theme.getClass(), "colorScheme");
            if (field != null) {
                try {
                    Object colorScheme = field.get(theme);
                    if (colorScheme != null) {
                        return colorScheme;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return readCompositionLocal(composer, mLocalColorSchemeLocal);
    }

    private Object readCompositionLocal(Object composer, Object local) {
        if (composer == null || local == null || mComposerConsumeMethod == null) {
            return null;
        }
        try {
            return mComposerConsumeMethod.invoke(composer, local);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private View readLocalView(Object composer) {
        if (composer == null || mLocalViewLocal == null || mComposerConsumeMethod == null) {
            return null;
        }
        try {
            Object result = mComposerConsumeMethod.invoke(composer, mLocalViewLocal);
            return result instanceof View view ? view : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Object buildButtonModifier(long backgroundColor, Object shape) throws Exception {
        Object modifier = mModifierInstance;
        modifier = alignModifier(modifier, mAlignmentCenterEnd);
        modifier = mOffsetMethod.invoke(null, modifier, AutoBrightnessButtonRenderer.TOTAL_WIDTH_DP, 0f);
        modifier = mSizeMethod.invoke(null, modifier, AutoBrightnessButtonRenderer.BUTTON_SIZE_DP);
        modifier = mClipMethod.invoke(null, modifier, shape);
        modifier = mBackgroundMethod.invoke(null, modifier, backgroundColor, shape);
        return modifier;
    }

    private void invokeIconButton(Object composer, Object modifier, Object onClick, Object content, Object shape) throws Exception {
        Object colors = resolveIconButtonColors(composer);
        int defaultMask = colors == null ? ICON_BUTTON_COLORS_DEFAULT_MASK : 0;
        Class<?>[] types = mIconButtonMethod.getParameterTypes();
        Object[] args = new Object[types.length];
        int intIndex = 0;
        for (int i = 0; i < types.length; i++) {
            Class<?> type = types[i];
            if (type == mComposerClass) {
                args[i] = composer;
            } else if (type == mModifierClass) {
                args[i] = modifier;
            } else if (type == mShapeClass) {
                args[i] = shape;
            } else if (type == mFunction0Class) {
                args[i] = onClick;
            } else if (type == mFunction2Class) {
                args[i] = content;
            } else if (type == boolean.class) {
                args[i] = Boolean.TRUE;
            } else if (type == int.class) {
                if (intIndex == 0) {
                    args[i] = ICON_BUTTON_CHANGED_ALL;
                } else if (intIndex == 1) {
                    args[i] = defaultMask;
                }
                ++intIndex;
            } else if (type.getName().contains("IconButtonColors")) {
                args[i] = colors;
            }
        }
        mIconButtonMethod.invoke(null, args);
    }

    private Object resolveIconButtonColors(Object composer) {
        if (mIconButtonDefaultColorsMethod == null) {
            return null;
        }
        try {
            boolean isStatic = Modifier.isStatic(mIconButtonDefaultColorsMethod.getModifiers());
            if (!isStatic && mIconButtonDefaultsInstance == null) {
                return null;
            }
            Object target = isStatic ? null : mIconButtonDefaultsInstance;
            return mIconButtonDefaultColorsMethod.invoke(target, composer);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void emitIcon(Object composer, Object painter, String description, long tint) {
        if (mUnloaded || composer == null || mIconMethod == null || painter == null) {
            return;
        }
        try {
            Class<?>[] types = mIconMethod.getParameterTypes();
            Object[] args = new Object[types.length];
            int intIndex = 0;
            for (int i = 0; i < types.length; i++) {
                Class<?> type = types[i];
                if (type.getName().endsWith("Painter")) {
                    args[i] = painter;
                } else if (type == String.class) {
                    args[i] = description;
                } else if (type == mModifierClass) {
                    args[i] = mIconModifier;
                } else if (type == long.class) {
                    args[i] = tint;
                } else if (type == mComposerClass) {
                    args[i] = composer;
                } else if (type == int.class) {
                    args[i] = intIndex == 0 ? ICON_CHANGED_ALL : 0;
                    ++intIndex;
                }
            }
            mIconMethod.invoke(null, args);
        } catch (Throwable e) {
            if (!mEmitFailureLogged) {
                mEmitFailureLogged = true;
                Throwable cause = unwrapReflection(e);
                Logger.e("QS auto brightness: can't emit Icon: " + cause, cause);
            }
        }
    }

    private void performHaptic(View view) {
        if (view == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                view.performHapticFeedback(mAutoMode ? HapticFeedbackConstants.TOGGLE_OFF : HapticFeedbackConstants.TOGGLE_ON);
            } else {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            }
        } catch (Throwable ignored) {
        }
    }

    private static Throwable unwrapReflection(Throwable e) {
        Throwable current = e;
        while (current instanceof java.lang.reflect.InvocationTargetException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static Object createFunctionProxy(Class<?> functionClass, Function<Object[], Object> handler) {
        return Proxy.newProxyInstance(functionClass.getClassLoader(), new Class<?>[]{functionClass}, (proxy, method, args) -> switch (method.getName()) {
            case "invoke" -> handler.apply(args);
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> args != null && args.length > 0 && proxy == args[0];
            case "toString" -> "MTweaksComposeFunction";
            default -> null;
        });
    }

    // 手动创建的 restart group 不经过编译器生成的 shouldExecute：需标记 Used 让
    // endRestartGroup 返回 scope，并清除跳过状态以免内部 composable 被跳过。
    private void markCurrentScopeUsed(Object composer) {
        try {
            Object stack = Reflect.getObjectField(composer, "invalidateStack");
            if (stack instanceof List<?> list && !list.isEmpty()) {
                Object scope = list.get(list.size() - 1);
                if (scope != null) {
                    int flags = ((Number) Reflect.getObjectField(scope, "flags")).intValue();
                    if ((flags & 8) == 0) {
                        Reflect.setObjectField(scope, "flags", flags | 8);
                    }
                    Reflect.callMethod(composer, "recordUsed", scope);
                    return;
                }
            }
            Logger.w("QS auto brightness: no recompose scope to mark");
        } catch (Throwable e) {
            if (!mEmitFailureLogged) {
                mEmitFailureLogged = true;
                Logger.w("QS auto brightness: can't mark recompose scope used: " + e);
            }
        }
    }

    private boolean ensureContext() {
        if (mInitialized) {
            return !mUnloaded;
        }
        Context context = resolveSystemUiContext();
        if (context != null) {
            initialize(context);
        }
        return mInitialized && !mUnloaded;
    }

    private void initialize(Context context) {
        if (mInitialized || mUnloaded) {
            return;
        }
        if (!PackageNames.SYSTEMUI.equals(context.getPackageName())) {
            return;
        }
        mContext = context;
        try {
            Resources moduleResources = moduleResources(context);
            mRenderer = new AutoBrightnessButtonRenderer(context, moduleResources, resolveButtonColors(context));
        } catch (Throwable e) {
            Logger.w("QS auto brightness: can't load module resources: " + e);
            return;
        }
        mAutoMode = getBrightnessMode() == MODE_AUTOMATIC;
        try {
            mAutoModeState = createComposeState(mAutoMode);
        } catch (Throwable e) {
            Logger.w("QS auto brightness: can't create Compose state: " + e);
            return;
        }
        mInitialized = true;
        mObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                refreshAutoMode();
            }
        };
        try {
            ContentResolver resolver = context.getContentResolver();
            resolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE), false, mObserver);
        } catch (Throwable e) {
            Logger.w("QS auto brightness: can't register observer: " + e);
        }
        Logger.i("QS auto brightness: initialized, auto mode=" + mAutoMode);
    }

    private Context resolveSystemUiContext() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Object app = Reflect.callStaticMethod(activityThread, "currentApplication");
            if (app instanceof Context ctx && PackageNames.SYSTEMUI.equals(ctx.getPackageName())) {
                return ctx;
            }
            Object thread = Reflect.callStaticMethod(activityThread, "currentActivityThread");
            if (thread != null) {
                try {
                    Object context = Reflect.callMethod(thread, "getSystemUiContext");
                    if (context instanceof Context ctx && PackageNames.SYSTEMUI.equals(ctx.getPackageName())) {
                        return ctx;
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Resources moduleResources(Context context) throws Exception {
        ApplicationInfo info = Reflect.framework().getModuleApplicationInfo();
        return context.getPackageManager().getResourcesForApplication(info);
    }

    private int[] resolveButtonColors(Context context) {
        int primary = resolveThemeColor(context, android.R.attr.colorAccent, 0xFFA8C7FA);
        int onPrimary = isLightColor(primary) ? Color.BLACK : Color.WHITE;
        int onSurface = resolveThemeColor(context, android.R.attr.colorControlNormal, 0xFFE6E1E5);
        int offBackground = resolveFrameworkColor(context, "surface_effect_1", "customColorSurfaceEffect1");
        if (offBackground == 0) {
            offBackground = withAlpha(onSurface, 0x1F);
        }
        resolveColorSchemeMethods();
        boolean dark = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        Method method = dark ? mDynamicDarkColorScheme : mDynamicLightColorScheme;
        if (method != null) {
            try {
                Object scheme = method.invoke(null, context);
                if (scheme != null) {
                    primary = readColorField(scheme, "primary", primary);
                    onPrimary = readColorField(scheme, "onPrimary", onPrimary);
                    onSurface = readColorField(scheme, "onSurface", onSurface);
                }
            } catch (Throwable e) {
                Logger.w("QS auto brightness: can't read Material colors: " + e);
            }
        }
        return new int[]{primary, onPrimary, offBackground, onSurface};
    }

    private Method mDynamicDarkColorScheme;
    private Method mDynamicLightColorScheme;
    private boolean mColorSchemeResolved;

    private void resolveColorSchemeMethods() {
        if (mColorSchemeResolved) {
            return;
        }
        mColorSchemeResolved = true;
        try {
            Class<?> cls = findClass("androidx.compose.material3.DynamicTonalPaletteKt");
            mDynamicDarkColorScheme = findMethodMatching(cls, m -> m.getName().equals("dynamicDarkColorScheme") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == Context.class);
            mDynamicLightColorScheme = findMethodMatching(cls, m -> m.getName().equals("dynamicLightColorScheme") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == Context.class);
        } catch (Throwable e) {
            Logger.w("QS auto brightness: can't resolve dynamic color scheme: " + e);
        }
    }

    private static int resolveThemeColor(Context context, int attr, int fallback) {
        try {
            TypedValue value = new TypedValue();
            if (context.getTheme().resolveAttribute(attr, value, true)) {
                if (value.resourceId != 0) {
                    return context.getColor(value.resourceId);
                }
                return value.data;
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private static int resolveFrameworkColor(Context context, String... names) {
        Resources resources = context.getResources();
        for (String name : names) {
            int id = resources.getIdentifier(name, "color", "android");
            if (id != 0) {
                try {
                    return context.getColor(id);
                } catch (Throwable ignored) {
                }
            }
        }
        return 0;
    }

    private static int readColorField(Object scheme, String name, int fallback) {
        try {
            Field field = Reflect.findField(scheme.getClass(), name);
            Object value = field.get(scheme);
            if (value instanceof Number number) {
                return (int) (number.longValue() >>> 32);
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private static boolean isLightColor(int color) {
        double luminance = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color);
        return luminance > 160.0;
    }

    private static long packColor(int argb) {
        return ((long) argb) << 32;
    }

    private void refreshAutoMode() {
        if (mUnloaded) {
            return;
        }
        updateAutoMode(getBrightnessMode() == MODE_AUTOMATIC);
    }

    private void updateAutoMode(boolean autoMode) {
        mAutoMode = autoMode;
        ComposeState state = mAutoModeState;
        if (state != null) {
            state.set(autoMode);
        }
    }

    private int getBrightnessMode() {
        if (mContext == null) {
            return MODE_MANUAL;
        }
        ContentResolver resolver = mContext.getContentResolver();
        try {
            Object value = Reflect.callStaticMethod(Settings.System.class, "getIntForUser", resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, MODE_MANUAL, USER_CURRENT);
            if (value instanceof Integer number) {
                return number;
            }
        } catch (Throwable ignored) {
        }
        try {
            return Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, MODE_MANUAL);
        } catch (Throwable ignored) {
            return MODE_MANUAL;
        }
    }

    private boolean putBrightnessMode(int mode) {
        if (mContext == null) {
            return false;
        }
        ContentResolver resolver = mContext.getContentResolver();
        try {
            Object value = Reflect.callStaticMethod(Settings.System.class, "putIntForUser", resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode, USER_CURRENT);
            if (value instanceof Boolean result && result) {
                return true;
            }
            Logger.w("QS auto brightness: putIntForUser returned " + value);
        } catch (Throwable e) {
            Logger.w("QS auto brightness: putIntForUser failed: " + e);
        }
        try {
            boolean result = Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode);
            if (!result) {
                Logger.w("QS auto brightness: putInt returned false");
            }
            return result;
        } catch (Throwable e) {
            Logger.w("QS auto brightness: putInt failed: " + e);
            return false;
        }
    }

    private void toggleAutoMode() {
        if (mUnloaded) {
            return;
        }
        int current = getBrightnessMode();
        int next = current == MODE_AUTOMATIC ? MODE_MANUAL : MODE_AUTOMATIC;
        if (putBrightnessMode(next)) {
            updateAutoMode(next == MODE_AUTOMATIC);
        } else {
            Logger.w("QS auto brightness: can't write screen brightness mode");
            refreshAutoMode();
        }
    }

    private static boolean hasParam(Method method, Class<?> target) {
        for (Class<?> type : method.getParameterTypes()) {
            if (type == target) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasParamName(Method method, String namePart) {
        for (Class<?> type : method.getParameterTypes()) {
            if (type.getName().contains(namePart)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasFieldOfType(Class<?> cls, Class<?> target) {
        for (Field field : cls.getDeclaredFields()) {
            if (field.getType() == target) {
                return true;
            }
        }
        return false;
    }

    private static Object findStaticFieldByName(Class<?> cls, String name) throws Exception {
        Field field = findField(cls, name);
        return field != null ? field.get(null) : null;
    }

    private static Object findStaticFieldValue(Class<?> cls, Class<?> fieldType) {
        for (Field field : cls.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && fieldType.isAssignableFrom(field.getType())) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(null);
                    if (value != null) {
                        return value;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static Field findField(Class<?> cls, String name) {
        for (Class<?> current = cls; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    private static Method findMethodMatching(Class<?> cls, Predicate<Method> predicate) {
        for (Method method : cls.getMethods()) {
            if (predicate.test(method)) {
                method.setAccessible(true);
                return method;
            }
        }
        for (Class<?> current = cls; current != null; current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                if (predicate.test(method)) {
                    method.setAccessible(true);
                    return method;
                }
            }
        }
        return null;
    }

    @Override
    protected void onUnload() {
        mUnloaded = true;
        if (mObserver != null) {
            try {
                if (mContext != null) {
                    mContext.getContentResolver().unregisterContentObserver(mObserver);
                }
            } catch (Throwable ignored) {
            }
            mObserver = null;
        }
        Handler handler = mHandler;
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
        mHandledModifiers.clear();
        mAutoModeState = null;
        mButtonScopeLambda = null;
        mOnPainter = null;
        mOffPainter = null;
        mRenderer = null;
        mContext = null;
        mHandler = null;
        mInitialized = false;
    }
}
