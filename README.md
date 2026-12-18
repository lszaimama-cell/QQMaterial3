# QQ Material3（LSPosed 模块，实验版 1.29.0）

试着让 QQ 套上一层 Material 3 / Material You 的配色：在 QQ 进程里拦截颜色入口
（`Paint.setColor`、`Canvas.drawColor`、`Color.parseColor`、资源取色、`ColorStateList`、
`GradientDrawable`、`TextView`/`ImageView` 上色、`PhoneWindow` 状态栏导航栏等），把原颜色按
CIE L* 亮度（Material 的 tone）映射到 Material 3 色调色板（tonal palette），同时保留 alpha。

- Android 12+：读取系统 Material You 动态色资源 `system_accent1/2/3_*`、
  `system_neutral1/2_*`（suffix 0=白色 tone100，suffix 1000=黑色 tone0）。
- Android 8–11 或 ROM 没有动态色资源（例如 MIUI）：用基准紫色 `#6750A4` 现场生成
  Material 3 色调色板。想换种子色改
  `app/src/main/java/io/github/qqmaterial3/Material3Palette.java` 的 `DEFAULT_SEED` 后重编。
- 只有接近纯灰（chroma < 2.5）走 neutral，微弱偏色（< 5）走 neutral-variant；
  其余彩色统一跟随动态主色（primary，也就是壁纸的莫奈主色调）并保持 tone 不变，
  所以 QQ 那些很浅的蓝色气泡也会变成淡紫而不是灰色；红色系走 error 色板，
  纯白/纯黑分别收敛到 tone 98/6 的 surface 色。浅色/深色模式下的明暗对比基本保持。
- 纯透明色不动；颜色映射带 8K 缓存，重复调用基本无额外开销。
- 0.6.0 按用户要求回退圆角（关闭 `CapsuleDrawable` 裁剪和气泡圆角改写），暂不做胶囊气泡；
- 0.6.0 恢复 0.4.0 的气泡配色：圆角 `GradientDrawable` 背景（聊天对方气泡等）走更淡的
  tone 82（`#BBCCFA` 一类，自己气泡颜色的浅一档），自己气泡保持主色 tone，
  页面底色仍为 tone 90；不再只依赖 0.5.0 的 `AIOBubbleSkinInfo` 登记（QQ 9.3.9 可能不匹配）。
- 气泡配色分层：自己的彩色气泡保持主色 tone（例如当前动态蓝约 `#6595E9`）；
  对方的白色/近白气泡用更淡的 tone 82（`#B8CBFF` 一类，自己气泡颜色的浅一档），
  页面底色继续用 tone 90（`#D9E2FF`），三者不会再糊成同一片。
- 顶栏补齐：QQ 9.3.95 主页面顶栏背景来自 `ListViewBackgroundView` 的平铺位图
  `bg_texture_theme_version2`（10x10 的 `#F5F5F5`）。0.6.0 会把这种**中性浅色/深色位图背景**
  用 `PorterDuff.Mode.SRC_IN` 染成对应背景色（浅色 tone 90 / 深色 tone 20），
  不会动彩色照片或气泡图片。此外仍保留 `Canvas` 和 `RecordingCanvas` 上
  `drawRect`/`drawRoundRect`/`drawPaint`/`drawColor`，把大面积浅色中性填充（包括带透明度的
  半透明白色顶栏遮罩）临时换成背景色（tone 90），文字、描边、图标、图片不受影响。
- 背景着色：`Material3Palette.mapBackground` 把浅色背景统一映射到主色 tone 90（如蓝色主题的
  `#C6E7FF`），深色背景映射到 tone 20；`View.setBackground`、`PhoneWindow.setBackgroundDrawable`、
  `ColorDrawable`、`GradientDrawable`（含 `ColorStateList` 实色）、`ShapeDrawable`、`LayerDrawable`
  以及包裹类 drawable 都会递归染成背景色板。
- 补齐 `Paint.setColor(long)`、`Canvas.drawColor(long)`、`drawColor(..., BlendMode)` 等长整型色值钩子，
  避免走 ColorLong/BlendMode 的自绘界面漏掉。

## 构建

用 Android Studio（JDK 17，AGP 8.7.2，compileSdk 35）打开本目录，或加 wrapper 后
`./gradlew assembleRelease`。Xposed 依赖来自 `https://api.xposed.info/`
（`de.robv.android.xposed:api:82`，仅 compileOnly）。

仓库里的 `build/QQMaterial3-0.8.0.apk` 是已签名的构建（minSdk 26，使用旧版 Xposed API 93）。
它是在 aarch64 Ubuntu 上用 `apt` 的 `aapt` + Google Maven 的 `r8/d8` + `apksigner` 打的。
签名文件保存在 `signing/qqm3.jks`（alias `qqm3`，storepass/keypass 都是 `android`），后续重新构建请继续使用它，否则无法覆盖安装。
也可以直接用 `scripts/build-aapt.sh`（需要环境变量 `ANDROID_JAR`、`XPOSED_JAR`、`D8_JAR`），
脚本固定用 `signing/qqm3.jks` 签名。0.2.0 及之后版本签名相同，可直接覆盖安装。

## 安装

1. 在 LSPosed 管理器里安装本 APK，启用模块，作用域勾选 QQ（`com.tencent.mobileqq`，
   也包含 TIM `com.tencent.tim`、QQ 轻聊版 `com.tencent.qqlite`）。
2. 强行停止 QQ 后重新打开。日志 tag：`[QQ-M3]`（`adb logcat | grep QQ-M3` 或 LSPosed 日志）。
3. 没效果/颜色奇怪：先在 LSPosed 里关掉模块并重启 QQ。

## 说明与限制（重要）

- 这是「Material You 动态配色 + 状态栏色调统一」级别的尝试，**不是**把 QQ 改写成 Material
  Components：不会替换按钮/卡片/字体/圆角，也不会重排布局；Material 3 的完整观感需要重写 UI 组件。
- QQ 大量界面是自绘（Paint/Canvas），所以这套全局取色钩子覆盖面不错，但并非 100%：
  直接原生 Skia/图片/WebView/部分插件进程内画的颜色不受影响；以图片形式贴上去的皮肤也不会变。
- 0.6.0 暂不做聊天气泡圆角/胶囊；只保留配色、顶栏和背景着色。
- 0.7.0 启动优化：不再在模块加载时预加载 QQ 的 `AIOBubbleSkinInfo` 类/方法；系统动态色已可用时
+  不再在 Application.attach 重复刷新色板；底栏装饰用 View.post 推迟到启动后。
- 0.7.0 悬浮底栏：钩 `View.onAttachedToWindow`，对主界面 `QQTabLayout`（新版）或 `QQTabWidget`（旧版）
  加左右 16dp / 底 14dp 边距、胶囊背景（动态色 primary tone 94 日间 / tone 30 夜间）、8dp elevation，
+  并隐藏其后的全宽 `QQBlurViewWrapper`。
- 0.7.0 顶栏：对 QQ 自定义/未知 background drawable（SkinnableDrawable、StateListDrawable 等）
  用 `TintMaskDrawable` 做 SRC_IN 蒙版染色，保留 alpha 形状。
- QQ 9.3.9 与反编译参考的 QQ 9.3.95 内部类名可能不同；气泡配色已改回按
  「圆角形状背景」识别，不再依赖版本相关的 AIOBubbleSkinInfo 方法名。
- 背景染色会把所有颜色型背景调成主题色系：浅色背景明显变成淡主题蓝/紫，深色背景变成深主题色，
  这是有意为之；如果某个页面因此看不顺眼可以在 LSPosed 里关掉模块。
- 在旧版 QQ、不同 ROM 或腾讯更新后，钩子可能部分失效甚至引发异常颜色/闪退；仅供尝鲜，
  请先了解如何关闭模块。模块没有自己的 UI，也不会申请网络或存储权限。
- 未在真机 QQ 上长期验证兼容性；建议用测试机或做好备份。

## 目录

- `app/src/main/java/io/github/qqmaterial3/QQMaterial3Module.java`：入口（`assets/xposed_init`）
- `.../ColorHooks.java`：各颜色钩子
- `.../CapsuleDrawable.java`：把背景 drawable 裁剪成胶囊
- `.../BackgroundTinter.java`：递归给背景 drawable 的实色部分套背景色板
- `.../Material3Palette.java`：读取动态色/生成色板 + 颜色映射缓存
- `.../TonalPalette.java`：tone 0–100 的色调色板（Lab 插值）
- `.../ColorMath.java`：sRGB ↔ CIE Lab/LCh 与 gamut 裁剪


1.23.0 起支持自定义主色：设置页可关闭自定义开关继续跟随壁纸莫奈色，或开启后选择色块/输入 #RRGGBB 主色。
