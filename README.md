# KevInput

专为 **Zinwa Q25** 及黑莓风格实体全键盘 Android 手机打造的极简中文输入法（IME）。

底层词库引擎集成 **Rime (`librime`) + 雾凇拼音 (`rime-ice`)**，上层由 **Kotlin** 完全掌控实体按键状态机、修饰键逻辑与极简候选栏 UI，不依赖 Rime 的 `ascii_mode` 或软键盘模块。

## 核心特性

- **Kotlin 控键，Rime 算词**：物理键状态与 Rime 算词严格分层，彻底避免中英文状态不同步或热键冲突。
- **实体按键交互**：
  - **中英文切换**：`Shift + Space`（可在设置页切换为 `Ctrl + Space` / `Alt + Space`），自动清理修饰键锁定与未上屏拼音。
  - **左 `Alt` 三态数字/符号锁定**：`OFF → 单次（123）→ 双击锁定（123🔒）`，支持长按组合键，内置黑莓 Q20/Q25 35 键默认映射且可在设置页自定义。
  - **顶行长按快捷选词（可开关）**：中文拼音态下长按顶行 **`Q W E R T Y U I O`**（250ms）直接选中第 1–9 个候选词，候选栏同步显示 `Q.你好 / W.拟好` 字母角标，短按与快速连打零干扰；同时保留 `Alt + 数字键` 选词。
  - **方向键 / 触控板选词**：拼音态下方向键左右/上下移动候选高亮，按 `Space` 或中键上屏；非拼音态完全透传系统。
  - **右 `SYM` 嵌入式符号抽屉**：按 `SYM` 在候选栏正上方展开 `3×5`（可配置扩展）圆角符号面板，自动适配中/英文标点集，支持 `QWERT / ASDFG / ZXCVB` 字母直选、方向键兜底、`SYM` 下一页、`Shift + SYM` 上一页、`Backspace/Esc` 关闭不删正文；所有分页配置外置在 `app/src/main/assets/symbols.json`。
- **极简两行候选栏**：强制在实体键盘模式显示，无任何虚拟软键盘按键；上行显示状态徽章（长按呼出系统输入法切换框）与拼音串，下行全宽横向连续滚动候选词。
- **Jetpack Compose + Material 3 设置页**：
  - 方案切换：小鹤双拼（`double_pinyin_flypy`，默认）/ 雾凇全拼（`rime_ice`）
  - 快捷选词数（5–9）、中文时使用英文符号开关、一键重新部署 Rime（支持 `adb push` 热更新词库）
  - `Alt` 双击阈值与自定义键位映射编辑器、长按字母选词开关
  - 候选行高度（36–56dp）、字号（16–26sp）、跟随系统/深色/浅色主题
  - 内置 **真机按键检测器** 与 `DEBUG_KEY_EVENT` Logcat 调试开关

## 快速安装

前往 [GitHub Releases](https://github.com/Kevinlan888/kev_input/releases) 下载最新的 `arm64-v8a` APK 安装，或通过 ADB 安装：

```bash
adb install -r kev_input-v1.0.0-arm64-v8a-release.apk
```

安装后在手机 **系统设置 → 系统 → 键盘** 中启用 **KevInput 实体键盘输入法**，然后打开 **KevInput 设置** 点击顶部的 **「切换输入法（KevInput / Gboard）」** 即可切换使用。

## 从源码构建

环境要求：JDK 17+ / 21、Android SDK（compileSdk 36）、NDK `28.2.13676358`、CMake `3.22.1`。

```powershell
# 1. 拉取 arm64-v8a 预编译 Rime 核心库、rime_api.h 与精简 rime-ice 词库
powershell -ExecutionPolicy Bypass -File scripts\fetch_rime_deps.ps1

# 2. 运行单元测试
.\gradlew.bat :app:testDebugUnitTest

# 3. 构建 arm64-v8a Release APK
.\gradlew.bat :app:assembleRelease
```

更多关于预编译库放置规范和真机 `adb push` 热更新词库的说明，请查看 [docs/RIME_PREBUILT_GUIDE.md](docs/RIME_PREBUILT_GUIDE.md)。

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。词库配置基于 [iDvel/rime-ice](https://github.com/iDvel/rime-ice)，底层引擎基于 [rime/librime](https://github.com/rime/librime)。
