# SYM 符号弹框（SymbolPanelView）实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Split `KEYCODE_ALT_RIGHT (58)` as a dedicated `SYM` key and add an embedded, `assets/symbols.json`-driven `SymbolPanelView` drawer directly above the two-row candidate bar in `BlackBerryImeService` with highest-priority key interception, letter direct-select, D-pad highlight navigation, and touch support.

**Architecture:** Pure-Kotlin `SymbolPanelState` + `SymbolConfigLoader` (JVM-tested) drive a native XML `SymbolPanelView` (`LinearLayout` + `RecyclerView`/`GridLayoutManager`) embedded above `view_candidate_bar.xml` inside `view_ime_root.xml`. `BlackBerryImeService` intercepts physical keys for `SymbolPanelState` immediately after `KeyTesterBus` and before `LongPressQuickSelectController` / `KeyStateMachine`.

**Tech Stack:** Kotlin, Android XML Views + RecyclerView (`GridLayoutManager`), `org.json` / pure-Kotlin JSON loader, JUnit 4.

**Spec:** `docs/superpowers/specs/2027-01-01-sym-symbol-panel-design.md`

## Global Constraints

- Do NOT use `AlertDialog`; embed `SymbolPanelView` in `onCreateInputView()` root layout above the candidate bar (`visibility = GONE` by default).
- Total panel height `120dp–160dp` (target `148dp`).
- `KeyCodes.isAltKey(keyCode)` matches ONLY `KEYCODE_ALT_LEFT (57)`; `KeyCodes.isSymKey(keyCode)` matches `KEYCODE_ALT_RIGHT (58)` and `KEYCODE_SYM (63)`.
- Default `3×5` grid (`Q W E R T` / `A S D F G` / `Z X C V B`), configurable to `3×7` or `3×10` via `assets/symbols.json` `columns`.
- Adaptive symbol set: `zh` when `language == ZH && !useEnglishPunctuationInZh`, else `en`.

## Review Focus

1. **SYM key auto-repeat (`repeatCount > 0`) while panel is open:** Holding `SYM` must NOT rapidly flip through pages; ignore `repeatCount > 0` for `SYM` and letter direct-select.
2. **Shift held while pressing `SYM` (`Shift + SYM`):** Pressing `Shift` alone while the panel is open must NOT close the panel or leak to `KeyStateMachine`, and releasing `Shift` must not leave `Shift` locked.
3. **Orphaned `onKeyUp` after letter/Backspace/Esc closes panel:** Closing the panel on `onKeyDown` (e.g. `Backspace` or letter `E`) must still consume the matching `onKeyUp` via `consumedKeyDowns` so the app never receives a stray `ACTION_UP`.
4. **Corrupt or missing `assets/symbols.json`:** `SymbolConfigLoader` must fall back to built-in default `zh`/`en` pages instead of crashing the IME.
5. **Focus change / window hide while panel is open:** `onStartInput` / `onFinishInput` / `onWindowHidden` must close the symbol panel cleanly.

---

### Task 1: Split `Alt`/`SYM` Keys, `assets/symbols.json`, `SymbolConfigLoader`, & `SymbolPanelState` (TDD)

**Files:**
- Modify: `app/src/main/java/com/kevinput/ime/input/KeyMapConfig.kt`
- Create: `app/src/main/assets/symbols.json`
- Create: `app/src/main/java/com/kevinput/ime/symbol/SymbolModels.kt`
- Create: `app/src/main/java/com/kevinput/ime/symbol/SymbolConfigLoader.kt`
- Create: `app/src/main/java/com/kevinput/ime/symbol/SymbolPanelState.kt`
- Test: `app/src/test/java/com/kevinput/ime/symbol/SymbolPanelStateTest.kt`
- Test: `app/src/test/java/com/kevinput/ime/symbol/SymbolConfigLoaderTest.kt`

- [ ] **Step 1: Write failing unit tests in `SymbolPanelStateTest.kt` and `SymbolConfigLoaderTest.kt`**
  - Cover: `isAltKey(57) == true`, `isAltKey(58) == false`, `isSymKey(58) == true`, `isSymKey(63) == true`; `SymbolConfigLoader.parse(json)` parsing `columns`, `zh`, `en` + fallback on corrupt JSON; `SymbolPanelState` open/close, letter direct-select (`CommitAndClose`), unrelated key interception (`Consumed`), D-pad 2D movement (`LEFT`/`RIGHT`/`UP`/`DOWN`) with bounds clamping, `Enter`/`Space`/`DPAD_CENTER` commit highlighted, `SYM` next page wrap-around, `Shift+SYM` prev page wrap-around, `SYM` repeat ignored, `Backspace`/`Esc` close without commit.
- [ ] **Step 2: Run tests to verify RED**
- [ ] **Step 3: Implement `KeyCodes` split, `assets/symbols.json` (4 categories × 15 items for `zh` & `en`), `SymbolModels.kt`, `SymbolConfigLoader.kt`, and `SymbolPanelState.kt`**
- [ ] **Step 4: Run tests to verify GREEN**
- [ ] **Step 5: Commit**

### Task 2: `SymbolPanelView` XML Layouts, Drawables, & Custom View

**Files:**
- Create: `app/src/main/res/drawable/bg_symbol_panel_dark.xml`
- Create: `app/src/main/res/drawable/bg_symbol_panel_light.xml`
- Create: `app/src/main/res/drawable/bg_symbol_cell_dark.xml`
- Create: `app/src/main/res/drawable/bg_symbol_cell_light.xml`
- Create: `app/src/main/res/drawable/bg_symbol_cell_focused.xml`
- Create: `app/src/main/res/layout/item_symbol_cell.xml`
- Create: `app/src/main/res/layout/view_symbol_panel.xml`
- Create: `app/src/main/res/layout/view_ime_root.xml`
- Create: `app/src/main/java/com/kevinput/ime/symbol/SymbolPanelView.kt`

- [ ] **Step 1: Create drawables, `item_symbol_cell.xml`, `view_symbol_panel.xml` (`148dp`), and `view_ime_root.xml`**
- [ ] **Step 2: Implement `SymbolPanelView.kt` (category tab bar, page indicator `1/4`, close button, `GridLayoutManager` supporting `columns = 5/7/10`, focused border highlight, touch selection, light/dark theme support)**

### Task 3: Integrate `SymbolPanelView` into `BlackBerryImeService`, Verify, & Install on Q25

**Files:**
- Modify: `app/src/main/java/com/kevinput/ime/service/BlackBerryImeService.kt`

- [ ] **Step 1: Inflate `view_ime_root.xml`, wire `SymbolPanelView` + `SymbolPanelState` + `SymbolConfigLoader` with highest-priority `onKeyDown` interception (commit highlighted candidate on `SYM` when composing, adaptive `zh`/`en`, `consumedKeyDowns` cleanup, lifecycle auto-close, theme sync)**
- [ ] **Step 2: Run full unit test suite & assembleDebug APK (`.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --no-daemon`)**
- [ ] **Step 3: Install onto connected Q25 via `adb install -r` and commit**
