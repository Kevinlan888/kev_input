# KevInput — Zinwa Q25 黑莓风格全键盘 Rime 输入法设计文档

**日期**：2027-01-01  
**项目路径**：`D:\cs\kev_input`  
**目标设备**：Zinwa Q25 及其他黑莓风格全键盘 Android 设备（`arm64-v8a`）

---

## 1. 背景与目标（Intent & Why）

在 Zinwa Q25 这类实体全键盘 Android 手机上，现有的 Rime 前端（如 Trime、Fcitx5-Android）主要面向触屏软键盘设计，存在两个核心痛点：
1. 软键盘UI与主题系统沉重，接入实体键盘时体验割裂；
2. 实体键盘的 `Alt`、`Shift + Space`、中英文状态与 Rime 内部的 `ascii_mode` / 按键映射容易发生冲突和状态不同步。

**KevInput** 旨在成为一款极简、低延迟、专为物理全键盘打造的 Android IME：**Kotlin 层完全掌控所有实体按键交互、修饰键状态机、中英文状态与底部极简候选栏，底层 `librime` + 雾凇拼音（`rime-ice`）仅作为纯拼音算词引擎通过 JNI 提供候选词与上屏文本**。

### 目标（Goals）
- 严格分层：**Kotlin 控键，Rime 算词**，不依赖 Rime 的 `ascii_mode` 或内部修饰键切换。
- 完整实现黑莓风格物理按键交互：`Shift + Space` 中英切换、`Alt` 三态数字/符号锁定（支持单击单次、双击锁定、长按组合及拼音态数字选词）、`Shift` 三态大小写（英文模式）与长按组合。
- 极简无软键盘的底部单行状态与候选栏（默认 `40dp`，可调 `36dp`–`48dp`），强制在实体键盘接入时显示。
- 开箱即用的 `arm64-v8a` 构建：提供自动化脚本拉取预编译 `librime.so` 及精简 `rime-ice`（小鹤双拼 `double_pinyin_flypy` 默认 + 雾凇全拼 `rime_ice`），可直接打出真机可用的 APK。
- 基于 Jetpack Compose + Material 3 的独立设置页（`SettingsActivity`），支持实时生效的配置项、键位映射编辑和真机按键测试器。

### 非目标（Non-Goals）
- 不提供任何虚拟触屏软键盘按键。
- 不支持 `armeabi-v7a` / `x86` 等非 `arm64-v8a` ABI（仅默认构建 `arm64-v8a`）。
- 不在 Windows 本地从 C++ 源码交叉编译 `librime` 及其 Boost/LevelDB/OpenCC 依赖。
- 不实现云同步、剪贴板历史、表情面板或复杂皮肤主题引擎。

### 反目标（Anti-Goals）
- 实体键按下后出现状态徽章与实际输出不一致（例如切到英文后还残留 Rime 未上屏拼音，或 `Shift + Space` 误打出空格/弹出系统输入法切换框）。
- 底部候选栏卡顿、闪烁或在实体键盘模式下被系统隐藏。
- Rime 内部 `ascii_mode` 劫持中英文状态导致双状态机打架。

---

## 2. 约束条件（Constraints）

- **本地构建环境**：Windows + JDK 21 + Android SDK（Platform 36/37）+ NDK `28.2.13676358` + CMake `3.22.1`。
- **Android 兼容范围**：`minSdk = 26`（Android 8.0+，覆盖现代 Android 全键盘机），`targetSdk = 35` / `compileSdk = 36`，`abiFilters = ["arm64-v8a"]`。
- **Rime 原生依赖**：通过脚本从开源 Android Rime 发行版（`fcitx5-android` Rime 插件或 `osfans/trime` 的 `arm64-v8a` Release）提取预编译 `librime.so`（及其所需运行时 `.so`，如 `libc++_shared.so` 等）与 `rime_api.h`；同时保留无 `.so` 时的清晰构建报错/提示与目录放置规范文档。
- **词库热更新**：App 首次启动将 `assets/rime/` 解压到 `filesDir/rime/`，共享目录与用户目录均指向可读写路径，支持通过 `adb push` 替换词库后在设置页一键「重新部署 Rime」。

---

## 3. 架构方案对比（Approaches）

| 方案 | 核心思路 | 权衡与取舍 |
|---|---|---|
| **方案 A（已选）** | 自研精简 JNI 桥接（`native-lib.cpp`）+ 复用预编译 `librime.so` + **XML/`RecyclerView` 极简候选栏** + **Compose/M3 设置页** + DataStore | 需维护约 200 行 C++ 胶水代码和依赖拉取脚本；但架构最干净、IME 冷启动最快、无 `InputMethodService` 嵌入 Compose 的生命周期风险，100% 掌控按键与 Rime 边界。 |
| 方案 B | 同方案 A 的 Native 层，但底部候选栏也用 `ComposeView` | UI 技术栈统一；但在 `InputMethodService` 中手动挂 `LifecycleOwner`/`SavedStateRegistryOwner` 在部分定制 ROM 易出现窗口重建异常，且 40dp 单行栏收益有限。 |
| 方案 C | 直接引入 `trime` 的 `librime_jni` 并裁剪软键盘 | 省去手写 JNI；但与 `trime` 内部主题、软键盘和 `ascii_mode` 强耦合，违背「Kotlin 控键、Rime 算词」原则。 |

---

## 4. 详细设计

### 4.1 项目目录结构（包名：`com.kevinput.ime`）

```text
kev_input/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── scripts/
│   └── fetch_rime_deps.ps1          # 拉取 arm64-v8a librime.so、rime_api.h 及精简 rime-ice 词库
├── docs/
│   └── RIME_PREBUILT_GUIDE.md       # 预编译 librime.so 与词库放置规范、adb push 热更新说明
└── app/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── assets/rime/         # 精简 rime-ice 配置与词典（default.custom.yaml, double_pinyin_flypy, rime_ice 等）
        │   ├── jniLibs/arm64-v8a/   # 预编译 librime.so 及依赖 .so
        │   ├── cpp/
        │   │   ├── CMakeLists.txt
        │   │   ├── include/rime_api.h
        │   │   └── native-lib.cpp   # 精简 JNI 封装
        │   ├── res/
        │   │   ├── xml/method.xml   # IME 声明，关联 SettingsActivity
        │   │   ├── layout/
        │   │   │   ├── view_candidate_bar.xml
        │   │   │   └── item_candidate.xml
        │   │   └── values/ (colors.xml, strings.xml, themes.xml)
        │   └── java/com/kevinput/ime/
        │       ├── service/
        │       │   ├── BlackBerryImeService.kt
        │       │   └── CandidateAdapter.kt
        │       ├── input/
        │       │   ├── KeyStateMachine.kt    # 纯 Kotlin 状态机（无 Android Framework 依赖）
        │       │   ├── KeyAction.kt          # 状态机输出动作密封类
        │       │   └── KeyMapConfig.kt       # Q20/Q25 默认 Alt 映射表及序列化
        │       ├── rime/
        │       │   ├── RimeWrapper.kt        # JNI external 声明
        │       │   ├── RimeEngine.kt         # 线程安全封装 + assets 解压 + 部署管理
        │       │   └── RimeModels.kt         # RimeContext / RimeCandidate
        │       ├── settings/
        │       │   ├── SettingsRepository.kt # Preferences DataStore + StateFlow
        │       │   ├── ImeSettings.kt        # 设置数据模型
        │       │   └── SettingsActivity.kt   # Compose + M3 设置主页、键位映射编辑页、按键测试器页
        │       └── util/
        │           └── KeyEventLogger.kt     # 受 DEBUG_KEY_EVENT 控制的 Logcat 打印器
        └── test/java/com/kevinput/ime/
            └── input/
                └── KeyStateMachineTest.kt    # 纯 JVM 单元测试覆盖核心交互
```

### 4.2 核心分层与数据流

```text
Physical KeyEvent (onKeyDown / onKeyUp)
        │
        ▼
BlackBerryImeService
  ├── [若开启 DEBUG_KEY_EVENT] KeyEventLogger 输出 keyCode / scanCode / metaState
  ├── 构造轻量 KeyInput（keyCode, unicodeChar, isShiftPressed, isAltPressed, isCtrlPressed, eventTime, hasPreedit）
  ▼
KeyStateMachine（纯 Kotlin，持有 LanguageMode / AltLockState / ShiftLockState）
  └── 返回 KeyAction（消费并返回 true，或 PassThrough 返回 false）
        │
        ├── CommitText(text)          -> currentInputConnection.commitText(...)
        ├── SendToRime(keyCode, mask) -> RimeEngine.processKey(...) -> 读取 commitText / preedit / candidates -> 刷新候选栏
        ├── SelectCandidate(index)    -> RimeEngine.selectCandidate(index) -> 上屏并刷新候选栏
        ├── CommitRawPreedit          -> 读取 preedit 上屏 -> RimeEngine.clearComposition() -> 刷新候选栏
        ├── ClearComposition          -> RimeEngine.clearComposition() -> 刷新候选栏
        ├── ToggleLanguage            -> 清空 Shift/Alt 锁定 + clearComposition() -> 刷新徽章与候选栏
        ├── UpdateBadgeOnly           -> 仅刷新左侧状态徽章
        └── PassThrough               -> return false 交给系统默认处理
```

### 4.3 `KeyStateMachine` 交互规范（已确认）

1. **三态修饰键状态枚举**：`OFF`、`SINGLE_LOCK`、`CAPS_LOCK`。
2. **中英文切换（默认 `Shift + Space`，可在设置中切换为 `Ctrl + Space` / `Alt + Space`）**：
   - `onKeyDown` 命中组合键时立即切换 `ZH ↔ EN`，必须返回 `true` 消费事件（防止打出空格或触发系统 IME 切换弹窗）。
   - 切换后：重置 `Shift` 状态为 `OFF`；重置 `Alt` 状态为 `OFF`；若当前存在未上屏拼音，触发 `ClearComposition` 并刷新候选栏。
3. **`Alt` 键三态 + 长按组合**：
   - **长按组合**：按住 `Alt` 不放期间按下带映射的键，执行映射逻辑并标记 `altUsedAsChord = true`；`Alt` 松开（`onKeyUp`）时若 `altUsedAsChord == true`，直接回 `OFF`，不触发单击/双击锁定。
   - **单击/双击**（未触发长按组合，在 `onKeyUp` 或短按时结算）：
     - 当前 `OFF`：进入 `SINGLE_LOCK`，记录时间戳；徽章显示 `123`。
     - 当前 `SINGLE_LOCK`：若距上次 `Alt` 激活间隔 `< altDoubleTapThresholdMs`（默认 `300ms`，可调 `200`–`500ms`），升级为 `CAPS_LOCK`（徽章显示 `123🔒`）；否则退回 `OFF`。
     - 当前 `CAPS_LOCK`：再次按下 `Alt` 退回 `OFF`。
   - **带映射按键执行**：
     - **映射结果为数字 `'1'..'9'`**：中文模式且 `preedit` 非空时，若数字 `<= quickSelectCount`（设置中的 5–9）且未超出当前候选数，优先转为 `SelectCandidate(digit - 1)`（超出时消费忽略）；否则直接 `CommitText(mappedChar)`。
     - **映射结果为非数字标点/符号**：
       - 英文模式，或中文模式且设置开启了「中文时使用英文符号」：若 `preedit` 非空，先上屏首词再 `CommitText(mappedChar)`；若 `preedit` 为空，直接 `CommitText(mappedChar)`。
       - 中文模式且未开启「中文时使用英文符号」（默认）：将映射字符 ASCII 码通过 `SendToRime(mappedChar.code, 0)` 交给 Rime 处理，由 Rime 自动上屏当前词并输出对应中文全角标点（如 `，。？！（）“”`）。
     - 执行完毕后，若 `Alt` 为 `SINGLE_LOCK`，自动退回 `OFF`。
4. **`Shift` 键三态 + 长按组合**：
   - **英文模式**：支持与 `Alt` 相同的长按组合 + 单击 `SINGLE_LOCK`（徽章显示 `ABC`）+ 双击 `CAPS_LOCK`（徽章显示 `ABC🔒`）。单次大写在输出一个字母后自动退回 `OFF`。
   - **中文模式**：不进入英文 `CAPS_LOCK`；响应 `Shift + Space` 切语言；按住 `Shift` + 字母键直接上屏大写英文字母（不送入 Rime，避免触发 Rime 内部状态；若此时 `preedit` 非空，先通过 `RimeGetInput` 上屏原始英文按键串，再上屏大写字母）。
5. **拼音态（中文模式且 `preedit` 非空）关键按键**：
   - 字母键 `A–Z`（`Alt` 为 `OFF` 且未按 `Shift`/`Ctrl`）：转为小写 ASCII 送入 `RimeEngine.processKey(ch, 0)`。
   - `Space`：选第 1 候选词（`SelectCandidate(0)`）。
   - `Enter`：上屏当前原始英文按键串（通过 `RimeGetInput` 获取，避免双拼 `preedit_format` 改写英文单词，如输入 `github` 直接上屏 `github`；*实现决策*）并清空 Rime 组合。
   - `Backspace`：送入 Rime（`XK_BackSpace = 0xff08`）删拼音。
   - `Escape`：清空 Rime 组合。
   - 实体数字键 `KEYCODE_1..KEYCODE_9`（若有）：若序号 `<= quickSelectCount`，直接 `SelectCandidate(digit - 1)`。
   - 候选翻页：底部候选栏采用连续横向滚动列表，直接手指横滑挑选任意位置候选词。
6. **无未上屏拼音态（`preedit` 为空）**：
   - 中文模式：字母 `A–Z` 送入 Rime；`Alt` 映射键按 4.3.3 规则处理；`Backspace`、`Enter`、`Space`、方向键返回 `PassThrough`（`false`），确保编辑器的换行、发送/搜索 IME Action 和删字完全原生。
   - 英文模式：字母键由 Kotlin 根据 `Shift` 状态直接 `CommitText`；`Alt` 映射键直接 `CommitText`；`Backspace`、`Enter`、`Space` 返回 `PassThrough`（`false`）。
7. **输入框类型临时覆盖（`onStartInput` / `onFinishInput`，*实现决策*）**：
   - 当焦点进入密码框（`TYPE_TEXT_VARIATION_PASSWORD` / `VISIBLE_PASSWORD` / `WEB_PASSWORD`）时，临时切换为 `EN`（不经 Rime 缓冲密码）。
   - 当焦点进入纯数字/电话框（`TYPE_CLASS_NUMBER` / `TYPE_CLASS_PHONE`）时，临时切换为 `EN` + `Alt CAPS_LOCK`（`123🔒`），免去每次手动锁数字键。
   - 离开上述特殊输入框时自动恢复用户原先的语言与 `Alt` 状态（期间用户仍可手动按快捷键覆盖）。

### 4.4 `KeyMapConfig.kt` 默认黑莓 Q20/Q25 `Alt` 映射表

按黑莓 Classic Q20 / Zinwa Q25 标准 35 键丝印预置（支持在设置页逐键自定义并一键恢复默认）：
- 数字：`W→1`, `E→2`, `R→3`, `S→4`, `D→5`, `F→6`, `Z→7`, `X→8`, `C→9`, `0→0`
- 常用符号：`Q→#`, `T→(`, `Y→)`, `U→_`, `I→-`, `O→+`, `P→@`, `A→*`, `G→/`, `H→:`, `J→;`, `K→'`, `L→"`, `V→?`, `B→!`, `N→,`, `M→.`

### 4.5 `librime` JNI 桥接与 `rime-ice` 集成

- **JNI 接口（`RimeWrapper.kt` ↔ `native-lib.cpp`）**：
  - `startup(sharedDir: String, userDir: String): Boolean`
  - `deploy(): Boolean`（销毁/重建维护会话并重新编译部署，同步等待完成返回状态）
  - `selectSchema(schemaId: String): Boolean`
  - `processKey(keyCode: Int, mask: Int): Boolean`
  - `getPreedit(): String`（用于候选栏显示的格式化拼音串）
  - `getRawInput(): String`（封装 `RimeGetInput`，用于 `Enter` / `Shift+字母` 上屏原始英文按键串）
  - `getCandidates(limit: Int): Array<String>`（通过 `RimeCandidateListBegin` / `RimeCandidateListNext` 连续拉取最多 `limit` 个候选词，默认如 `30`，支持在 `RecyclerView` 滚近末尾时增量加载）
  - `selectCandidate(index: Int): Boolean`（通过全局 `RimeSelectCandidate` 按全局下标直接选中任意候选词）
  - `clearComposition()`
  - `getCommitText(): String`
  - `shutdown()`
- **Rime 配置约束（`default.custom.yaml`）**：
  - 显式声明 `schema_list`: `double_pinyin_flypy`、`rime_ice`。
  - 显式清空/禁用 `ascii_composer` 切换热键，确保 `librime` 永远保持中文输入态，不与 Kotlin 状态机冲突。
  - 「快捷选词候选数（5–9）」用于控制候选栏前 N 个带数字编号（`1.`–`N.`）且支持 `Alt+数字` 快捷选词的数量，无需每次修改都重新部署 Rime，可即时生效。
- **并发与生命周期**：`RimeEngine` 内部使用单线程串行锁/执行器保护所有 JNI 调用；`startup()` 与 `deploy()` 在后台线程执行，避免阻塞 IME 主线程导致 ANR。
- **资源解压与 `adb push`**：首次启动根据资源版本号将 `assets/rime/` 解压到 `filesDir/rime/`，并将 `shared_data_dir` 与 `user_data_dir` 均指向 `filesDir/rime/`（同时提供文档说明如何通过 `adb push` + `run-as` 或外部目录导入热更新词库）。

### 4.6 极简底部候选与状态栏（`BlackBerryImeService`）

- 重写 `onEvaluateInputViewShown()` 恒返回 `true`；不包含任何软键盘按键视图。
- 单行横向布局（`LinearLayout`），高度实时绑定设置值（`36dp`–`48dp`，默认 `40dp`），支持浅色 / 深色 / 跟随系统主题动态刷新。
- 左侧固定区域：
  - **状态徽章**：高亮/普通态实时显示 `中` / `En` / `123` / `123🔒`（英文 Shift 激活时显示 `ABC` / `ABC🔒`）。
  - **精简拼音区**：仅在 `preedit` 非空时紧邻徽章显示当前拼音串（单行截断，留足候选空间）。
- 右侧弹性区域：横向连续滚动 `RecyclerView`，前 N 个（由设置中 5–9 控制）显示 `序号.候选词`（如 `1.你好`）支持 `Alt+数字` 快捷选词，后续候选词仅显示词条供手指横滑点选；字号实时绑定设置值（`14sp`–`20sp`），点击触发 `selectCandidate(globalIndex)`。

### 4.7 设置界面（`SettingsActivity` — Compose + Material 3）

通过 `method.xml` 的 `android:settingsActivity` 关联，并可在桌面 Launcher（可选入口）打开，所有配置通过 **Preferences DataStore** 持久化，`BlackBerryImeService` 通过 `lifecycleScope`/`CoroutineScope` 监听 `Flow` 实时生效：

1. **输入方案与 Rime**：
   - 输入方案单选：小鹤双拼（`double_pinyin_flypy`，默认）/ 雾凇全拼（`rime_ice`），切换即时调用 `RimeEngine.selectSchema()`。
   - 快捷选词候选数量滑块（5–9，步长 1，控制带 `1.`–`N.` 编号的候选词数量）。
   - 「中文时使用英文符号」开关（默认关闭；关闭时 `Alt` 标点经 Rime 输出中文全角标点，开启时直出 ASCII 英文标点）。
   - 「重新部署 Rime」按钮：异步触发 `RimeEngine.deploy()`，显示加载态与结果 `Toast`。
2. **实体按键设置**：
   - 中英文切换组合键选择（`Shift + Space` 默认 / `Ctrl + Space` / `Alt + Space`）。
   - `Alt` 双击锁定阈值滑块（`200ms`–`500ms`，默认 `300ms`）。
   - `Alt` 数字/符号映射表编辑页：列表展示全部键位映射，点击可编辑目标字符，提供「保存」与「恢复默认」操作。
3. **候选栏外观**：
   - 底部候选栏高度滑块（`36dp`–`48dp`，默认 `40dp`）。
   - 候选词字号滑块（`14sp`–`20sp`，默认 `16sp`）。
   - 主题选择：跟随系统 / 深色 / 浅色。
4. **真机键位测试器（调试工具）**：
   - 独立子页面，捕获 `onKeyDown` / `onKeyUp` 物理事件，实时卡片展示：`KeyEvent.keyCodeToString(keyCode)` + 数值、`scanCode`、`metaState`（十六进制及 `Alt`/`Shift`/`Ctrl` 标志位）。
   - `DEBUG_KEY_EVENT` 开关：持久化至 DataStore，控制 `BlackBerryImeService` 的 Logcat 详细按键日志输出。

---

## 5. 留给实现阶段决定的细节（Left to the Builder）

- Gradle / AGP / Kotlin / Compose BOM 的具体稳定版本号选择（需与本机 JDK 21 和 Android SDK 36 兼容）。
- `fetch_rime_deps.ps1` 具体指向哪个开源 Release 资产 URL（`fcitx5-android-plugin-rime` 或 `trime` 的最新稳定 `arm64-v8a` APK/归档），以及精确提取的依赖 `.so` 列表（需用 `llvm-readelf` 或 NDK 工具验证 `DT_NEEDED` 完整无缺）。
- `rime-ice` 精简词库的文件裁剪清单（确保 `double_pinyin_flypy` 和 `rime_ice` 均能 0 报错部署成功，同时控制 APK 体积合理）。
- Compose 设置页内部的导航方式（轻量状态切换或 `Navigation-Compose`）与具体配色细节。
