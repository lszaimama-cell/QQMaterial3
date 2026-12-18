# QQ Material3 — V1

一个面向 QQ（9.3.x，已在 9.3.9 上调试）的 **LSPosed / Xposed 模块**：给 QQ 套上 Material 3 / Material You 配色，并把主界面底栏改成紧凑的悬浮胶囊样式，同时处理页面切换、发送按钮和弹窗圆角。

> 适合尝鲜使用；建议先了解如何在 LSPosed 中关闭模块，必要时做好备份。

## 功能

- **自动壁纸莫奈配色**：默认在 QQ 启动时自动读取系统动态色 / 当前壁纸颜色，生成 Material 3 色调色板；检测不到壁纸颜色时回退默认 Material 3 紫 `#6750A4`。
- **自定义主色**：设置页可开启“自定义主色”，点色块或输入 `#RRGGBB` 主色；关闭开关则继续自动跟随壁纸。
- **背景 / 按钮 / 悬浮底栏联动**：页面背景、按钮、聊天界面颜色和悬浮底栏使用同一套主题色；底栏背景与页面背景使用同一 tone（浅色 tone 90 / 深色 tone 20）。
- **悬浮底栏**：QQ 主界面 `QQTabLayout` / `QQTabWidget` 改为悬浮胶囊，图标和文字常驻并居中显示，选中项保留深色胶囊和反色图标/文字。
- **页面切换淡入淡出** 和 **发送按钮主色胶囊** 可在设置页单独开关。
- **安全提醒等弹窗去圆角**：只处理真正的 `Dialog` 窗口，以及通过标题（“安全提醒 / 安全提示 / 风险提示 / 温馨提示”等）识别的提醒卡片；不会扫描或改主页面背景。
- **LSPosed 推荐作用域**：Manifest 已声明 `xposedscope`，支持 QQ / TIM / QQ 轻聊版；模块带桌面设置入口。

## 安装

1. 安装 APK，并在 LSPosed 管理器中启用模块。
2. 作用域勾选 QQ：`com.tencent.mobileqq`（也支持 `com.tencent.tim`、`com.tencent.qqlite`）。
3. **强行停止 QQ** 后重新打开；模块日志 tag 为 `[QQ-M3]`。

## 设置页

- 入口：模块桌面图标，或 LSPosed 模块设置。
- **莫奈配色**：总开关；关闭后不映射 QQ 颜色。
- **自定义主色**：默认关闭（跟随壁纸）；开启后使用下面的预设色块或 `#RRGGBB` 输入值。
- **页面切换淡入淡出 / 发送按钮主色胶囊**：分别控制。
- 修改设置后需要**强行停止并重启 QQ** 才能生效。

## 说明

- 调色板在 QQ 进程内首次 `Activity.onCreate` 后锁定，整个 QQ 进程内颜色保持一致；从后台返回不会重新取色导致整页变色。
- 壁纸/自定义主色修改后在冷启动或强制重启 QQ 时生效。
- 这是颜色映射 + 底栏/弹窗装饰模块，不是把 QQ 重写成 Material Components；不会替换字体或重排全部布局，图片/WebView/部分自绘颜色不受映射影响。
- 不同 QQ 版本、ROM 或腾讯更新后，钩子类名/资源可能变化，可能部分失效或出现异常颜色/闪退；仅供尝鲜。
- 模块不申请网络或存储权限。

## 构建

需要 JDK、Android SDK（compileSdk 35）和 Xposed API 82：

```bash
ANDROID_JAR=/path/to/android.jar \
XPOSED_JAR=/path/to/api-82.jar \
D8_JAR=/path/to/d8.jar \
./scripts/build-aapt.sh
```

也可以用 Android Studio（JDK 17，AGP 8.7.2，compileSdk 35）打开工程构建。

签名 keystore：`signing/qqm3.jks`（alias `qqm3`，storepass / keypass 均为 `android`）；后续构建请保持同一签名，否则无法覆盖安装。

## 目录

- `app/src/main/java/io/github/qqmaterial3/QQMaterial3Module.java`：模块入口（`assets/xposed_init`）
- `ColorHooks.java`：颜色 / Drawable / View / Window 颜色钩子
- `Material3Palette.java`、`TonalPalette.java`、`ColorMath.java`：Material 3 色板与颜色转换
- `BottomBarStyler.java`：悬浮底栏、标签居中、发送按钮和按钮样式
- `BackgroundTinter.java`、`CapsuleDrawable.java`、`TintMaskDrawable.java`：背景染色与形状处理
- `DialogStyler.java`：安全提醒 / Dialog 弹窗去圆角
- `PageFadeStyler.java`：页面切换淡入淡出
- `ModulePrefs.java`、`SettingsActivity.java`：设置开关与设置页

## 版本

- **V1**：整理并发布首个稳定打包版本，包含自动壁纸莫奈配色、自定义主色、悬浮底栏、按钮/背景联动、弹窗去圆角、推荐作用域与设置页。
