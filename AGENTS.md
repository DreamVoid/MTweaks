# AGENTS.md

Android Xposed/LSPosed 模块，纯 Java 17（无 Kotlin），基于 libxposed API 102。功能列表见 [README.md](README.md)。

## 构建与验证

- 在终端直接执行，不要创建 VS Code task：
  - `.\gradlew.bat :app:assembleDebug`
  - `.\gradlew.bat :app:compileDebugJavaWithJavac`（快速编译检查）
  - `.\gradlew.bat :app:lintDebug`
  - `.\gradlew.bat :app:installDebug`
- 仓库没有单元测试/仪器测试目录；除非用户明确要求调试或真机验证，默认只实现功能，不需要运行测试。日志 TAG 为 `MTweaks`。
- 真机测试涉及重启系统时必须先询问用户。网络 adb 在系统重启后需手动重连，使用 `adb wait-for-device` 等待设备恢复。
- 不要使用 `setprop ctl.restart zygote` 软重启：在 Pixel 上等同于整机重启，而非仅重启系统框架。
- LSPosed 支持应用更新时注入新代码（`autoHotReload=true`），优先编写支持热重载的注入，并在 `onUnload()` 中释放 Handler/回调。验证 SystemUI / Settings 改动时优先热重载或只重启对应进程，不重启系统。
- `adb shell` 只使用系统支持的命令；避免 `read` 等交互/阻塞命令，否则可能永远不返回。
- `:app:lintDebug` 有 2 个既有错误（NewApi、WrongConstant）和若干 warning，属基线，不要当作本次回归处理。
- 构建配置：AGP 9.3.3、Gradle 9.9.1、compileSdk/targetSdk 37、minSdk 28；`suppressUnsupportedCompileSdk` 已在 `gradle.properties` 配置。仓库使用阿里云/腾讯镜像，不要改仓库地址。

## 代码规范

- Javadoc 仅用于类、记录类及会被外部调用的方法（目前没有其他应用调用本模块接口）；类/记录类可保留成员与变量的 Javadoc。仅类内部使用且无需说明的方法不加 Javadoc；避免过多注释。
- 方法 Javadoc 一旦编写，必须包含所有参数的 `@param` 含义与返回值 `@return` 含义。
- 必要的备忘或实践注意事项用行内注释（`//`），不要写成 Javadoc；注释说明为什么、做什么，不描述设计细节。
- 上游 `li.lingfeng.ltweaks` 的注释保持原样，除非需要修改该处代码。
- 用户可见文本放 `strings.xml`；无法使用资源时始终使用中文。标准对话框按钮使用系统字符串（如 `android.R.string.ok`/`cancel`），不要自建 `app_ok`。

## 设计规则

- 本应用仅个人自用，不考虑发布或兼容其他用户/设备；除非用户明确要求通过 adb 调试另一台设备，否则只为当前设备（Pixel 9 Pro XL / Android 17 GSI + LSPosed）工作，不做预防性兼容。
- 最低支持 Android 9（minSdk 28）；仅在新版本提供的功能用 `Build.VERSION.SDK_INT` 判断。
- 功能说明用简单清晰的文字；功能名已能表达用途的可不加说明，不要写设计细节。
- 实现保持最小：不添加与功能无关的组件、设置项或提示文字；不为假想需求增加抽象或兼容分支，能复用现有组件就复用。
- 功能说明的倒数第二行标明最低版本（如 `仅 Android 12+`，无版本限制则省略），最后一行标明作用域（如 `作用域：系统框架`）。
- 参考其他 Xposed 模块时，优先查看 [README.md](README.md) 中列出的 GitHub 源码，不要反编译对应模块。
- 若需反编译被注入应用来确定注入点或注入方式，在计划阶段（如有）或实现阶段告知用户需要通过 adb 从设备提取 APK。
- 注入系统应用优先参考 [AOSP 源码](https://android.googlesource.com/)；仅当 Pixel 系统应用与 AOSP 存在差异时才提取设备 APK 分析。不要使用已停更的 GitHub `aosp-mirror`。

## 模块与入口

| 模块 | 职责 |
| --- | --- |
| `:app` | 偏好 UI、Xposed hook、跨进程偏好同步 |
| `:compiler` | 注解处理器：由 `@XposedLoad` 生成 `ModuleRegistry`、`FeatureScopes`，由 `pref_keys.xml` 生成 `PrefKeys` |
| `:lib` | `@XposedLoad`、`@PreferenceClick` 注解 |
| `:hiddenapi` | 隐藏 API 编译桩，仅 `compileOnly`，不会打进 APK |

- 入口是 [`MTweaksModule`](app/src/main/java/me/dreamvoid/mtweaks/xposed/core/MTweaksModule.java)，由 `app/src/main/resources/META-INF/xposed/java_init.list` 声明；`module.prop` 中 `autoHotReload=true`。
- 功能类继承 [`FeatureModule`](app/src/main/java/me/dreamvoid/mtweaks/xposed/core/FeatureModule.java)，用 `@XposedLoad(packages, prefs, excludedPackages, uiKeys)` 声明：`packages` 为空 = 所有进程；`prefs` 为空 = 总是加载；`uiKeys` 仅用于作用域建议；`"android"` 会被映射为 `"system"`。
- Hook 统一用 libxposed API 102：`FeatureModule.findAndHookMethod`/`hookAllMethods`、[`Hooks`](app/src/main/java/me/dreamvoid/mtweaks/xposed/core/Hooks.java)、[`Reflect`](app/src/main/java/me/dreamvoid/mtweaks/xposed/core/Reflect.java)。不要使用旧 `XposedBridge`/`XposedHelpers`；`MTweaksModule` 会跳过非 `FeatureModule` 的旧式 hook 类。
- 新增目标包时同步 [`PackageNames`](app/src/main/java/me/dreamvoid/mtweaks/prefs/PackageNames.java) 与 `app/src/main/resources/META-INF/xposed/scope.list`。

## 新增一个功能（按顺序）

1. 在 [`pref_keys.xml`](app/src/main/res/values/pref_keys.xml) 添加 `key_*` 字符串（`name` 与值相同，值一旦发布不可改）；只写在 `strings.xml` 不会生成 `PrefKeys`。
2. 在 `app/src/main/res/xml/pref_*.xml` 添加 `SwitchPreference`/入口，文案 key 用 `pref_*` 放 `strings.xml`；说明倒数第二行写最低版本（如有），最后一行写作用域。
3. 新建类放 `xposed/system`（系统 / Settings / SystemUI）或 `xposed/google`（Google 应用），继承 `FeatureModule` 并加 `@XposedLoad`。
4. 有 Handler、监听器或延迟任务时 override `onUnload()` 释放（参考 [`XposedPixelLauncherClearAll`](app/src/main/java/me/dreamvoid/mtweaks/xposed/google/XposedPixelLauncherClearAll.java)）。
5. 只有点击入口、没有开关的功能，用 `uiKeys` 而不是 `prefs`。
6. 编译验证；改动 `@XposedLoad` 后确认生成的 `ModuleRegistry`/`FeatureScopes` 包含新类。

## 偏好与跨进程约定

- App 进程：`MTweaks.onCreate` 调用 `Prefs.attachModuleProcess`，偏好存于 device-protected 的 `<包名>_preferences`；`BasePrefFragment` 必须在 inflate 前设置同名 SharedPreferences 与 `setStorageDeviceProtected()`。
- Hook 进程：`Prefs.attachHookedProcess` 读取 LSPosed 远端偏好，这是**加载时快照**，不要依赖增量更新。
- 需要在 hook 内即时生效的动态数据走文件镜像：模块侧 `PrefsSync.writeFile` → hook 侧 `Prefs.readRemoteFile`（参考 `ShareFilterStore` 的 1s 缓存）。
- Hook 内读开关用 `Prefs.getBoolean(R.string.key_x, false)`（资源 ID 经生成的 `PrefKeys` 解析）；不要调 `context.getString`，也不要访问 `MTweaks.instance()` 或模块资源。
- `XposedServiceHelper` 只允许 `PrefsSync` 注册一次；新逻辑用 `PrefsSync.getService()` 或 `ScopeRequest`，不要新增监听器。
- 关闭开关不会卸载已注入的 hook，需要热重载或重启目标进程；除非实现了动态卸载，不要声称可以即时关闭。

## 反射与版本坑

- 读写字段一律用 `Reflect.getObjectField`/`setObjectField`/`setStaticObjectField`：Android 16/17 禁止反射写 `public static final`，`Reflect` 已内置 Unsafe 回退。
- minSdk 28 且未启用 desugaring：不要使用 `Set.of`/`List.of`/`Map.of`。
- `nonTransitiveRClass=true`：资源引用写 `me.dreamvoid.mtweaks.R`，不要依赖传递 R 类。
- `SettingsActivity` 必须保持 `launchMode="singleTask"`；桌面图标由 `.Launcher` activity-alias 单独启停。
- `li.lingfeng.ltweaks` 是上游仓库 L Tweaks（已停止更新）的包名；可复用且未改造的代码保留原包名，任何改造或新代码都迁移到 `me.dreamvoid.mtweaks`。目前仅保留 `BasePrefFragment`、`ClassNames`、`IntentActions`；`ClassNames.VIEW_PAGER` 指向外部 App 的类，属 hook 用途，勿清理。

## 参考

- 功能与来源：[README.md](README.md)
- Hook 基类与工具：`app/src/main/java/me/dreamvoid/mtweaks/xposed/core/`
- 偏好与同步：`app/src/main/java/me/dreamvoid/mtweaks/prefs/`
- Xposed 元数据：`app/src/main/resources/META-INF/xposed/`
