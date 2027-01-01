# SYM 符号弹框（SymbolPanelView）设计文档

**日期**：2027-01-01  
**所属项目**：KevInput（`com.kevinput.ime`）  
**变更规模**：独立功能模块（接入现有 `BlackBerryImeService` 与 `KeyStateMachine`）

---

## 1. 目标与边界

- **意图**：将 Zinwa Q25 右侧实体 `SYM` 键（`KEYCODE_ALT_RIGHT = 58`）从左 `Alt`（`KEYCODE_ALT_LEFT = 57`）独立出来，提供一个零焦点丢失、支持全键盘字母直选与方向键兜底的嵌入式符号抽屉，解决黑莓全键盘输入中英文/数学/括号/特殊符号不便的问题。
- **目标**：
  - 嵌入 `onCreateInputView()` 根布局中两行候选栏正上方（默认 `GONE`，不使用 `AlertDialog`），高约 `148dp`（在 `120–160dp` 范围内），深/浅主题自适应。
  - 外置 `assets/symbols.json`（含 `zh` / `en` 两套分页、`常用 / 括号 / 数学 / 特殊` 4 页，默认 `3×5`，支持通过 JSON `columns` 扩展为 `3×7` 或 `3×10`）。
  - 打开时在 `onKeyDown` 中拥有最高拦截优先级（仅次于 `KeyTesterBus`）：支持 `QWERT / ASDFG / ZXCVB` 字母键直选上屏并关闭、`DPAD` 方向键移动高亮 + `Enter/Space/DPAD_CENTER` 上屏并关闭、触控点选、`SYM` 下一页、`Shift+SYM` 上一页、`Backspace/Esc` 关闭且不删正文，其余无关按键全部拦截消费。
  - 拼音态（`preedit` 非空）按 `SYM` 时，先上屏当前高亮候选词再打开符号面板。
  - 依据 `language == ZH && !useEnglishPunctuationInZh` 自动选用中文全角符号集（`zh`），否则选用英文半角符号集（`en`）。
- **非目标**：不实现最近使用符号历史、不做可视化符号编辑 UI（后续可直接改 `assets/symbols.json` 扩展）。

---

## 2. 架构方案（Approaches）

| 方案 | 说明 | 取舍 |
|---|---|---|
| **方案 A（已选）** | 纯 Kotlin `SymbolPanelState` + 原生 XML `SymbolPanelView`（`RecyclerView` + `GridLayoutManager`）+ `assets/symbols.json` | 与现有 XML 候选栏架构完全一致，弹出零延迟、无 `ComposeView` 窗口生命周期坑，且状态机可纯 JVM 单测。 |
| 方案 B | 在 `InputMethodService` 中用 `ComposeView` 渲染符号网格 | 需手动挂载 `LifecycleOwner`/`SavedStateRegistryOwner`，首次弹出有 Compose 组合开销，定制 ROM 上易出窗口兼容问题。 |

---

## 3. 详细设计

### 3.1 `Alt` 与 `SYM` 键位拆分
- `KeyCodes.isAltKey(keyCode)` 改为仅匹配 `KEYCODE_ALT_LEFT (57)`。
- 新增 `KeyCodes.isSymKey(keyCode)` 匹配 `KEYCODE_ALT_RIGHT (58)` 与标准 `KEYCODE_SYM (63)`。

### 3.2 外置配置 `app/src/main/assets/symbols.json`
```json
{
  "columns": 5,
  "zh": [
    {
      "category": "常用",
      "items": [
        { "key": "Q", "keyCode": 45, "symbol": "，" },
        ...
      ]
    },
    { "category": "括号", "items": [...] },
    { "category": "数学", "items": [...] },
    { "category": "特殊", "items": [...] }
  ],
  "en": [
    { "category": "常用", "items": [...] },
    { "category": "括号", "items": [...] },
    { "category": "数学", "items": [...] },
    { "category": "特殊", "items": [...] }
  ]
}
```
- 默认 `columns = 5`（3 行 × 5 列 = 15 格，对应 `Q W E R T` / `A S D F G` / `Z X C V B`）。若 JSON 配置 `columns = 7` 或 `10`，`SymbolPanelView` 自动将 `GridLayoutManager.spanCount` 设为 `columns` 并按 JSON `keyCode` 映射直选。

### 3.3 纯 Kotlin 状态机 `SymbolPanelState`
位于 `com.kevinput.ime.symbol.SymbolPanelState`（零 Android 依赖，纯 JVM 可测）：
- 持有：`isVisible`、`pages: List<SymbolPage>`、`columns: Int`、`pageIndex: Int`、`focusedIndex: Int`。
- 方法：
  - `open(pages: List<SymbolPage>, columns: Int)`：设置可见、`pageIndex = 0`、`focusedIndex = 0`。
  - `close()`：隐藏面板。
  - `selectPage(index: Int)`：点击顶部标签切换分类页并重置 `focusedIndex = 0`。
  - `onKeyDown(keyCode: Int, isShiftPressed: Boolean, repeatCount: Int): SymbolPanelAction`：
    - 面板未打开时返回 `NotHandled`。
    - `isSymKey(keyCode)`（忽略 `repeatCount > 0`）：`isShiftPressed` 为 true 时切上一页（循环），否则切下一页（循环），重置 `focusedIndex = 0`，返回 `StateChanged`。
    - `KEYCODE_DEL` / `KEYCODE_ESCAPE`：关闭面板，返回 `Closed`（消费事件，不删正文）。
    - `KEYCODE_DPAD_LEFT / RIGHT / UP / DOWN`：按 `columns` 做二维光标移动（边界钳制，不越界），返回 `StateChanged`。
    - `KEYCODE_ENTER` / `KEYCODE_SPACE` / `KEYCODE_DPAD_CENTER`：取出当前 `focusedIndex` 对应符号，关闭面板并返回 `CommitAndClose(symbol)`。
    - 命中当前页任意格子的 `keyCode`（忽略 `repeatCount > 0`）：关闭面板并返回 `CommitAndClose(symbol)`。
    - 修饰键 `KEYCODE_SHIFT_LEFT / RIGHT`：返回 `Consumed`（不误关闭，方便组合 `Shift + SYM`）。
    - 其他所有按键（含无关字母、数字、Alt）：返回 `Consumed`（严格拦截，不透传给 `librime` 或输入框）。

### 3.4 视图与布局
- 根布局 `view_ime_root.xml`：纵向 `LinearLayout`，上方放入 `SymbolPanelView`（默认 `visibility="gone"`），下方 `<include layout="@layout/view_candidate_bar" />`。
- `view_symbol_panel.xml`（总高 `148dp`，深色极简圆角顶边，同步支持浅色主题）：
  - 顶部栏（`32dp`）：左侧可点击的分类标签容器（`常用 / 括号 / 数学 / 特殊`）+ 右侧页码（如 `1/4`）+ 关闭按钮（`×`）。
  - 符号网格（`116dp`）：`RecyclerView` + `GridLayoutManager(context, columns)`，3 行均分高度。
- `item_symbol_cell.xml`：圆角卡片格子（`bg_symbol_cell_normal` / `bg_symbol_cell_focused` 蓝色高亮边框），左上角 `9sp` 浅灰按键提示（如 `Q`），居中 `20sp` 符号文本，支持直接点击上屏。

### 3.5 `BlackBerryImeService` 接入与优先级
`onKeyDown` 拦截顺序：
1. `KeyTesterBus.isTesterActive`（真机按键检测模式）
2. **SYM 面板拦截**：
   - 若面板已打开：交给 `symbolPanelState.onKeyDown(...)`（`onKeyUp` 同样消费已拦截按键，且 `onStartInput`/`onFinishInput`/`onWindowHidden` 自动关闭面板）。
   - 若面板未打开且按下 `isSymKey(keyCode)`（`repeatCount == 0`）：先取消任何未完成的长按选词定时；若 `rimeEngine.hasPreedit()`，先调用 `handleCandidateSelected(selectedCandidateIndex)` 上屏当前高亮候选词；然后根据 `language == ZH && !useEnglishPunctuationInZh` 选择 `zh` 或 `en` 符号集打开 `SymbolPanelView`，消费事件。
3. 现有 `LongPressQuickSelectController` & `KeyStateMachine`（左 `Alt`、`Shift+Space`、Rime 算词等完全不变）。
