# KevInput — Zinwa Q25 黑莓风格全键盘 Rime 输入法实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a complete, installable `arm64-v8a` Android physical-keyboard IME (`com.kevinput.ime`) for Zinwa Q25 / BlackBerry QWERTY phones where Kotlin owns all physical key/modifier logic and UI, `librime` + slim `rime-ice` (`double_pinyin_flypy` & `rime_ice`) runs as a pure JNI engine, and a Jetpack Compose + Material 3 `SettingsActivity` configures everything live.

**Architecture:** Strict 4-layer separation: (1) pure-Kotlin `KeyStateMachine` + `KeyMapConfig` (JVM-tested, zero Android Framework imports), (2) thread-safe `RimeEngine` over a minimal C++ JNI bridge (`native-lib.cpp`) linked to prebuilt `arm64-v8a` `librime.so` with `assets/rime/` extracted to `filesDir/rime/`, (3) `BlackBerryImeService` with a minimal single-row XML + `RecyclerView` candidate bar (`onEvaluateInputViewShown() == true`), and (4) `SettingsActivity` (Compose + Material 3) backed by Preferences DataStore `Flow` observed live by the IME service.

**Tech Stack:** Kotlin 2.1, Android Gradle Plugin 8.9, Gradle 8.11.1, Android SDK 36 (`minSdk 26`, `targetSdk 35`), NDK `28.2.13676358`, CMake `3.22.1`, Jetpack Compose + Material 3, AndroidX Preferences DataStore, RecyclerView, Kotlin Coroutines, JUnit 4 + Coroutines Test.

**Spec:** `docs/superpowers/specs/2027-01-01-kev-input-blackberry-rime-ime-design.md`

## Global Constraints

- Package name: `com.kevinput.ime`.
- ABI: `arm64-v8a` only (`abiFilters += "arm64-v8a"`).
- Android versions: `minSdk = 26`, `targetSdk = 35`, `compileSdk = 36`.
- Local toolchain: JDK 21, Android SDK at `%LOCALAPPDATA%\Android\Sdk`, NDK `28.2.13676358`, CMake `3.22.1`.
- Strict layering: Kotlin `KeyStateMachine` owns `LanguageMode`, `Alt`/`Shift` modifier states, and `Shift + Space` switching; `default.custom.yaml` disables Rime `ascii_composer` hotkeys so Rime never switches to `ascii_mode`.
- No virtual soft keyboard keys in `BlackBerryImeService`; `onEvaluateInputViewShown()` always returns `true`.
- Default schema: `double_pinyin_flypy`; secondary schema: `rime_ice`.
- Settings ranges & defaults: `quickSelectCount` `5..9` (default `7`), `useEnglishPunctuationInZh` (default `false`), `toggleShortcut` (default `SHIFT_SPACE`), `altDoubleTapThresholdMs` `200..500` (default `300`), `barHeightDp` `36..48` (default `40`), `candidateFontSizeSp` `14..20` (default `16`), `themeMode` `SYSTEM/DARK/LIGHT` (default `SYSTEM`), `debugKeyEvent` (default `false`).

## Review Focus

1. **Key auto-repeat (`repeatCount > 0`) on `Alt`/`Shift` or `Shift + Space`:** Holding down `Alt` or `Shift` sends repeated `onKeyDown` events on Android; `KeyStateMachine` must ignore modifier repeats so holding `Alt` does not falsely trigger double-tap `CAPS_LOCK` or re-toggle language on `Shift + Space` repeat. (Pinned in Task 2.)
2. **Stale/corrupted custom `Alt` keymap JSON or out-of-range DataStore values:** If persisted preferences contain malformed JSON or out-of-range numbers (e.g., `barHeightDp = 0`), `SettingsRepository` and `KeyMapConfig` must safely clamp/fallback to defaults without crashing the IME service. (Pinned in Task 2 & Task 4.)
3. **Focus switch (`onStartInput` / `onFinishInput`) while composing or inside a password/number field:** Switching away mid-pinyin must clear Rime composition; entering a password or number/phone field must save the prior user state once (even if `onStartInput` fires twice for the same field) and restore it on exit. (Pinned in Task 2 & Task 5.)
4. **JNI `librime` missing or `deploy()` failure:** If `librime.so` fails to load or `deploy()` returns false (e.g., bad user YAML pushed via `adb push`), `RimeEngine` must never crash the IME process and must surface `false` to `SettingsActivity` so the user sees a clear failure Toast while English/Alt typing still works. (Pinned in Task 3.)
5. **Candidate index out of bounds during quick-select:** When `preedit` is non-empty with only 3 candidates and the user presses `Alt + S` (`4`, within `quickSelectCount = 7`), `KeyStateMachine` / `BlackBerryImeService` must consume the event safely without selecting an invalid index or committing `"4"`. (Pinned in Task 2 & Task 5.)

---

## File Structure

| File | Responsibility |
|---|---|
| `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `app/build.gradle.kts` | Gradle & NDK/CMake build configuration (`arm64-v8a`, Compose, DataStore, RecyclerView, JUnit) |
| `scripts/fetch_rime_deps.ps1` | Downloads prebuilt `arm64-v8a` `librime.so` (+ `DT_NEEDED` deps), `rime_api.h`, and slim `rime-ice` (`double_pinyin_flypy` + `rime_ice`) |
| `docs/RIME_PREBUILT_GUIDE.md` | Prebuilt `.so` layout spec, manual drop-in instructions, and `adb push` hot-reload guide |
| `app/src/main/assets/rime/default.custom.yaml` | Enables `double_pinyin_flypy` & `rime_ice` and disables Rime `ascii_composer` hotkeys |
| `app/src/main/java/com/kevinput/ime/input/KeyMapConfig.kt` | Default Q20/Q25 `Alt` keymap table, merge/override helpers, safe JSON serialization |
| `app/src/main/java/com/kevinput/ime/input/KeyAction.kt` | Pure-Kotlin input/output models (`KeyInput`, `KeyAction`, `LanguageMode`, `ModifierLockState`, `ToggleShortcut`, `FieldOverrideType`) |
| `app/src/main/java/com/kevinput/ime/input/KeyStateMachine.kt` | Pure-Kotlin physical key & modifier state machine |
| `app/src/main/cpp/CMakeLists.txt`, `app/src/main/cpp/native-lib.cpp` | JNI C++ bridge to `librime` C API (`rime_api.h`) |
| `app/src/main/java/com/kevinput/ime/rime/RimeModels.kt` | `RimeState` snapshot (`preedit`, `rawInput`, `candidates`, `commitText`) |
| `app/src/main/java/com/kevinput/ime/rime/RimeWrapper.kt` | `RimeBackend` interface + `NativeRimeWrapper` JNI implementation |
| `app/src/main/java/com/kevinput/ime/rime/RimeEngine.kt` | Thread-safe Rime manager, versioned `assets/rime/` extraction to `filesDir/rime/`, `deploy()` |
| `app/src/main/java/com/kevinput/ime/settings/ImeSettings.kt` | Persisted settings data class + `ThemeMode` enum + clamping constants |
| `app/src/main/java/com/kevinput/ime/settings/SettingsRepository.kt` | Preferences DataStore wrapper exposing `StateFlow<ImeSettings>` and mutators |
| `app/src/main/java/com/kevinput/ime/util/KeyEventLogger.kt` | Formats & logs physical `KeyEvent` details when `DEBUG_KEY_EVENT` is enabled |
| `app/src/main/res/xml/method.xml`, `AndroidManifest.xml`, `res/layout/view_candidate_bar.xml`, `res/layout/item_candidate.xml` | IME registration and single-row candidate bar XML |
| `app/src/main/java/com/kevinput/ime/service/CandidateAdapter.kt` | Horizontal `RecyclerView.Adapter` for continuous candidate scrolling + numbered quick-select items |
| `app/src/main/java/com/kevinput/ime/service/BlackBerryImeService.kt` | Android `InputMethodService` wiring `KeyStateMachine`, `RimeEngine`, `SettingsRepository`, and candidate bar |
| `app/src/main/java/com/kevinput/ime/settings/SettingsActivity.kt` | Compose + Material 3 settings UI, `Alt` keymap editor, and live physical key tester |

---

### Task 1: Project Scaffold, Gradle/CMake Setup, & Rime Dependency Fetcher

**Files:**
- Create: `.gitignore`
- Create: `settings.gradle.kts`
- Create: `build.gradle.kts`
- Create: `gradle.properties`
- Create: `gradle/wrapper/gradle-wrapper.properties` (and wrapper jar/scripts via `gradle wrapper` or downloaded wrapper)
- Create: `app/build.gradle.kts`
- Create: `app/src/main/AndroidManifest.xml` (minimal initial manifest)
- Create: `app/src/main/assets/rime/default.custom.yaml`
- Create: `scripts/fetch_rime_deps.ps1`
- Create: `docs/RIME_PREBUILT_GUIDE.md`

**Interfaces:**
- Produces: Buildable Android Gradle project (`com.kevinput.ime`, `arm64-v8a`), populated `app/src/main/jniLibs/arm64-v8a/librime.so` (+ required `.so` deps), `app/src/main/cpp/include/rime_api.h`, and `app/src/main/assets/rime/` slim `rime-ice` files.

- [ ] **Step 1: Initialize Git repo and `.gitignore`**

Run `git init` in `D:\cs\kev_input`. Create `.gitignore` ignoring `.gradle/`, `build/`, `app/build/`, `local.properties`, `.idea/`, `*.iml`, and keeping `app/src/main/assets/rime/default.custom.yaml` tracked while noting fetched binaries/dicts. Commit `docs/superpowers/specs/2027-01-01-kev-input-blackberry-rime-ime-design.md` as the initial commit.

- [ ] **Step 2: Create Gradle project files and `local.properties`**

Create `settings.gradle.kts`, root `build.gradle.kts` (AGP `8.9.1`, Kotlin `2.1.10`, Compose Compiler plugin `2.1.10`), `gradle.properties` (`android.useAndroidX=true`, `kotlin.code.style=official`, `org.gradle.jvmargs=-Xmx2048m`), `local.properties` (`sdk.dir=C\:\\Users\\kevin\\AppData\\Local\\Android\\Sdk`), and `app/build.gradle.kts`:
- `namespace = "com.kevinput.ime"`, `applicationId = "com.kevinput.ime"`
- `compileSdk = 36`, `minSdk = 26`, `targetSdk = 35`, `ndkVersion = "28.2.13676358"`
- `defaultConfig.ndk.abiFilters += "arm64-v8a"`
- `externalNativeBuild.cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" }` (enable once Task 3 creates `CMakeLists.txt`, or include a minimal placeholder `CMakeLists.txt` in Step 2)
- Dependencies: `androidx.core:core-ktx`, `androidx.recyclerview:recyclerview`, `androidx.datastore:datastore-preferences`, `org.jetbrains.kotlinx:kotlinx-coroutines-android`, Compose BOM + `material3` + `ui` + `activity-compose`, `org.json:json` (for pure JVM tests) or `kotlinx-serialization` / manual JSON, `junit:junit:4.13.2`, `org.jetbrains.kotlinx:kotlinx-coroutines-test`.
- Ensure Gradle wrapper (`gradlew.bat`, `gradlew`, `gradle/wrapper/gradle-wrapper.jar`, `gradle-wrapper.properties` using Gradle `8.11.1`) is set up.

- [ ] **Step 3: Create `scripts/fetch_rime_deps.ps1`, `app/src/main/assets/rime/default.custom.yaml`, and `docs/RIME_PREBUILT_GUIDE.md`**

- `default.custom.yaml`: sets `patch.schema_list` to `double_pinyin_flypy` and `rime_ice`, sets `patch.ascii_composer.good_old_caps_lock: false` and `patch.ascii_composer.switch_key` with all keys (`Shift_L`, `Shift_R`, `Control_L`, `Control_R`, `Caps_Lock`, `Eisu_toggle`) mapped to `noop`.
- `scripts/fetch_rime_deps.ps1`:
  - Downloads latest `arm64-v8a` APK/archive from `fcitx5-android/fcitx5-android-plugin-rime` (or `osfans/trime`) GitHub Releases, extracts `lib/arm64-v8a/librime.so` and all its `DT_NEEDED` non-system `.so` dependencies (verified via NDK `llvm-readelf -d`) into `app/src/main/jniLibs/arm64-v8a/`.
  - Downloads matching `rime_api.h` from `rime/librime` into `app/src/main/cpp/include/rime_api.h`.
  - Downloads slim `iDvel/rime-ice` files required for `double_pinyin_flypy` and `rime_ice` (`default.yaml`, `double_pinyin_flypy.schema.yaml`, `rime_ice.schema.yaml`, `rime_ice.dict.yaml`, `cn_dicts/`, `opencc/`, `lua/`, `rime.lua`, `melt_eng.schema.yaml`, `melt_eng.dict.yaml`, `en_dicts/`, `symbols_v.yaml`, `custom_phrase.txt` — trimming any unused schemas like wubi/cangjie/other double-pinyin layouts) into `app/src/main/assets/rime/`, while preserving our custom `default.custom.yaml`.
- `docs/RIME_PREBUILT_GUIDE.md`: documents directory layout (`jniLibs/arm64-v8a/`, `cpp/include/rime_api.h`, `assets/rime/`), running `scripts/fetch_rime_deps.ps1`, manual drop-in steps, and `adb push` + `run-as com.kevinput.ime` hot-reload workflow.

- [ ] **Step 4: Run `scripts/fetch_rime_deps.ps1` and verify dependencies & Gradle sync**

Run: `powershell -ExecutionPolicy Bypass -File scripts/fetch_rime_deps.ps1`
Verify: `app/src/main/jniLibs/arm64-v8a/librime.so`, `app/src/main/cpp/include/rime_api.h`, `app/src/main/assets/rime/double_pinyin_flypy.schema.yaml`, and `app/src/main/assets/rime/rime_ice.schema.yaml` exist, and NDK `llvm-readelf -d` shows no missing non-system `.so` dependencies.
Run: `.\gradlew.bat :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 5: Commit**

```bash
git add .gitignore settings.gradle.kts build.gradle.kts gradle.properties gradle/ gradlew gradlew.bat app/build.gradle.kts app/src/main/AndroidManifest.xml app/src/main/assets/rime/default.custom.yaml scripts/fetch_rime_deps.ps1 docs/RIME_PREBUILT_GUIDE.md
git commit -m "chore: scaffold Android IME project and Rime dependency fetcher"
```

---

### Task 2: `KeyMapConfig` & Pure-Kotlin `KeyStateMachine` (TDD)

**Files:**
- Create: `app/src/main/java/com/kevinput/ime/input/KeyMapConfig.kt`
- Create: `app/src/main/java/com/kevinput/ime/input/KeyAction.kt`
- Create: `app/src/main/java/com/kevinput/ime/input/KeyStateMachine.kt`
- Test: `app/src/test/java/com/kevinput/ime/input/KeyMapConfigTest.kt`
- Test: `app/src/test/java/com/kevinput/ime/input/KeyStateMachineTest.kt`

**Interfaces:**
- Produces:
  - `object KeyMapConfig`:
    - `val DEFAULT_ALT_MAP: Map<Int, String>` (using Android `KeyEvent.KEYCODE_*` integer constants defined in a pure-Kotlin `KeyCodes` object so tests run on pure JVM without Robolectric)
    - `fun mergedMap(overrides: Map<Int, String>): Map<Int, String>`
    - `fun serializeOverrides(overrides: Map<Int, String>): String`
    - `fun deserializeOverrides(json: String): Map<Int, String>` (returns `emptyMap()` on corrupt JSON)
  - `enum class LanguageMode { ZH, EN }`
  - `enum class ModifierLockState { OFF, SINGLE_LOCK, CAPS_LOCK }`
  - `enum class ToggleShortcut { SHIFT_SPACE, CTRL_SPACE, ALT_SPACE }`
  - `enum class FieldOverrideType { NONE, PASSWORD, NUMERIC }`
  - `data class KeyInput(val keyCode: Int, val isShiftPressed: Boolean, val isAltPressed: Boolean, val isCtrlPressed: Boolean, val eventTimeMs: Long, val repeatCount: Int, val hasPreedit: Boolean)`
  - `data class StatusBadgeState(val language: LanguageMode, val altState: ModifierLockState, val shiftState: ModifierLockState)`
  - `sealed interface KeyAction` (`CommitText(val text: String)`, `SendToRime(val keyCode: Int, val mask: Int = 0)`, `SelectCandidate(val index: Int)`, `CommitFirstThenCommitText(val text: String)`, `CommitRawInputAndClear(val trailingText: String = "")`, `ClearComposition`, `ToggleLanguage`, `ConsumeOnly`, `PassThrough`)
  - `class KeyStateMachine`:
    - `fun updateConfig(toggleShortcut: ToggleShortcut, altDoubleTapThresholdMs: Long, quickSelectCount: Int, useEnglishPunctuationInZh: Boolean, altKeyMap: Map<Int, String>)`
    - `fun onKeyDown(input: KeyInput): KeyAction`
    - `fun onKeyUp(input: KeyInput): KeyAction`
    - `fun applyFieldOverride(type: FieldOverrideType)`
    - `fun clearFieldOverride()`
    - `fun currentBadgeState(): StatusBadgeState`
    - `fun badgeLabel(): String` (`"123🔒"`, `"123"`, `"ABC🔒"`, `"ABC"`, `"中"`, `"En"`)

- [ ] **Step 1: Write failing unit tests in `KeyMapConfigTest.kt` and `KeyStateMachineTest.kt`**

Write tests covering:
- `KeyMapConfigTest`:
  - `defaultMapContainsBlackBerryQ25DigitsAndSymbols` (`W->1`, `E->2`, `R->3`, `S->4`, `D->5`, `F->6`, `Z->7`, `X->8`, `C->9`, `0->0`, `Q->#`, `N->,`, `M->.`, `V->?`, `B->!`)
  - `serializeAndDeserializeRoundTrip`
  - `deserializeCorruptJsonReturnsEmptyMap` *(Review Focus #2)*
- `KeyStateMachineTest`:
  - `shiftSpaceTogglesZhToEnClearsShiftAltAndComposition`
  - `shiftSpaceRepeatDoesNotDoubleToggle` *(Review Focus #1)*
  - `altSingleTapEntersSingleLockAndResetsAfterMappedKey`
  - `altDoubleTapWithinThresholdEntersCapsLockAndThirdTapUnlocks`
  - `altKeyAutoRepeatDoesNotTriggerCapsLock` *(Review Focus #1)*
  - `altHoldChordOutputsDigitAndReleasesToOffWithoutLocking`
  - `altDigitInZhWithPreeditSelectsCandidateWithinQuickSelectCount`
  - `altDigitInZhWithPreeditAboveQuickSelectCountConsumesWithoutCommittingDigit` *(Review Focus #5)*
  - `altPunctuationInZhRoutesToRimeByDefaultAndCommitsAsciiWhenEnabled`
  - `altPunctuationInZhWithPreeditAndEnglishPunctuationCommitsFirstThenAscii`
  - `shiftThreeStateInEnglishModeAndHoldChordInZhMode`
  - `zhComposingSpaceEnterBackspaceEscapeAndLetters`
  - `nonComposingSpaceEnterBackspacePassThrough`
  - `passwordAndNumericFieldOverridesSaveOnceAndRestoreOnExit` *(Review Focus #3)*

- [ ] **Step 2: Run tests to verify they fail**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.kevinput.ime.input.*"`
Expected: FAIL (classes not found).

- [ ] **Step 3: Implement `KeyMapConfig.kt`, `KeyAction.kt`, and `KeyStateMachine.kt`**

Implement pure-Kotlin `KeyCodes` constants matching Android `KeyEvent.KEYCODE_*` values (zero `android.view.KeyEvent` imports so JVM unit tests run instantaneously), `KeyMapConfig`, `KeyAction`, and `KeyStateMachine` with clean transition logic:
- Priority order in `onKeyDown`:
  1. Configured `toggleShortcut` (ignoring `repeatCount > 0`) -> switch `ZH ↔ EN`, reset `altState = OFF`, `shiftState = OFF`, return `ToggleLanguage`.
  2. `KEYCODE_ALT_LEFT` / `KEYCODE_ALT_RIGHT` -> ignore if `repeatCount > 0`; mark `altDown = true`, `altUsedAsChord = false`, return `ConsumeOnly`.
  3. `KEYCODE_SHIFT_LEFT` / `KEYCODE_SHIFT_RIGHT` -> ignore if `repeatCount > 0`; mark `shiftDown = true`, `shiftUsedAsChord = false`, return `ConsumeOnly`.
  4. Active `Alt` (`altDown || altState != OFF`) + key in `altKeyMap`: mark `altUsedAsChord = true` if `altDown`; handle digit vs punctuation per spec; if `altState == SINGLE_LOCK` reset to `OFF`.
  5. `ZH` mode: `Shift` hold + letter -> `CommitRawInputAndClear(upperLetter)` (if `hasPreedit`) or `CommitText(upperLetter)`; composing keys (`Space` -> `SelectCandidate(0)`, `Enter` -> `CommitRawInputAndClear()`, `Backspace` -> `SendToRime(0xff08)`, `Escape` -> `ClearComposition`, physical `1..9` -> `SelectCandidate(d-1)` if `<= quickSelectCount` else `ConsumeOnly`); lowercase letter `a..z` -> `SendToRime(ch.code)`; non-composing `Space`/`Enter`/`Backspace`/nav -> `PassThrough`.
  6. `EN` mode: letter `a..z` -> apply `shiftDown || shiftState != OFF` for uppercase, reset `shiftState` if `SINGLE_LOCK`, mark `shiftUsedAsChord = true` if `shiftDown`, return `CommitText`; other keys -> `PassThrough`.
- `onKeyUp` settles `Alt` and `Shift` tap/double-tap transitions only when `!usedAsChord`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.kevinput.ime.input.*"`
Expected: PASS (all tests green).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/kevinput/ime/input/ app/src/test/java/com/kevinput/ime/input/
git commit -m "feat(input): implement KeyMapConfig and pure-Kotlin KeyStateMachine with unit tests"
```

---

### Task 3: Native JNI Bridge (`native-lib.cpp`), `RimeWrapper`, & `RimeEngine`

**Files:**
- Create: `app/src/main/cpp/CMakeLists.txt`
- Create: `app/src/main/cpp/native-lib.cpp`
- Create: `app/src/main/java/com/kevinput/ime/rime/RimeModels.kt`
- Create: `app/src/main/java/com/kevinput/ime/rime/RimeWrapper.kt`
- Create: `app/src/main/java/com/kevinput/ime/rime/RimeEngine.kt`
- Test: `app/src/test/java/com/kevinput/ime/rime/RimeEngineTest.kt`

**Interfaces:**
- Produces:
  - `data class RimeState(val preedit: String = "", val rawInput: String = "", val candidates: List<String> = emptyList(), val commitText: String = "", val hasMoreCandidates: Boolean = false)`
  - `interface RimeBackend` with `startup(sharedDir: String, userDir: String): Boolean`, `deploy(): Boolean`, `selectSchema(schemaId: String): Boolean`, `processKey(keyCode: Int, mask: Int): Boolean`, `getPreedit(): String`, `getRawInput(): String`, `getCandidates(limit: Int): Array<String>`, `selectCandidate(index: Int): Boolean`, `clearComposition()`, `getCommitText(): String`, `shutdown()`
  - `object NativeRimeWrapper : RimeBackend` (loads `kev_rime_jni`, catches `UnsatisfiedLinkError` safely and reports `isNativeAvailable`)
  - `class RimeEngine(private val backend: RimeBackend = NativeRimeWrapper)`:
    - `suspend fun initialize(assetCopier: (File) -> Unit, rimeDir: File, assetVersion: String, initialSchema: String): Boolean`
    - `suspend fun deploy(): Boolean`
    - `suspend fun selectSchema(schemaId: String): Boolean`
    - `fun processKey(keyCode: Int, mask: Int = 0, candidateLimit: Int = 30): RimeState`
    - `fun loadCandidates(limit: Int): List<String>`
    - `fun selectCandidate(index: Int, candidateLimit: Int = 30): RimeState`
    - `fun clearComposition(): RimeState`
    - `fun getRawInput(): String`
    - `fun hasPreedit(): Boolean`
    - `fun shutdown()`

- [ ] **Step 1: Write failing unit tests in `RimeEngineTest.kt`**

Write JVM tests using a fake `RimeBackend`:
- `initializeCopiesAssetsOnceWhenVersionMatchesAndReCopiesOnVersionBump`
- `processKeyReturnsCommitTextPreeditRawInputAndCandidates`
- `selectCandidateReturnsUpdatedState`
- `deployReturnsFalseSafelyWithoutThrowingWhenBackendFails` *(Review Focus #4)*
- `uninitializedEngineDoesNotThrowOnProcessKeyOrClear` *(Review Focus #4)*

- [ ] **Step 2: Run tests to verify they fail**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.kevinput.ime.rime.*"`
Expected: FAIL (classes not found).

- [ ] **Step 3: Implement `CMakeLists.txt`, `native-lib.cpp`, `RimeModels.kt`, `RimeWrapper.kt`, and `RimeEngine.kt`**

- `CMakeLists.txt`: builds `SHARED` library `kev_rime_jni` from `native-lib.cpp`, includes `include/`, imports `librime.so` from `${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/librime.so`, links `kev_rime_jni` with `rime` and `log`.
- `native-lib.cpp`: uses `rime_get_api()` (`RimeApi*`), maintains a single `RimeSessionId` protected by `std::mutex`:
  - `startup(sharedDir, userDir)`: `RIME_STRUCT(RimeTraits, traits)`, `setup`, `initialize`, `start_maintenance(false)`, `join_maintenance_thread()`, `create_session()`.
  - `deploy()`: `destroy_session()`, `finalize()`, `initialize(&traits)`, `start_maintenance(true)`, `join_maintenance_thread()`, `create_session()`, returns `session_id != 0`.
  - `selectSchema(schemaId)`: `api->select_schema(session_id, schema)`.
  - `processKey(keyCode, mask)`: `api->process_key(session_id, keyCode, mask)`.
  - `getPreedit()`: `RimeContext` -> `composition.preedit ?: ""` -> `free_context`.
  - `getRawInput()`: `api->get_input(session_id) ?: ""`.
  - `getCandidates(limit)`: `RimeCandidateListIterator` (`candidate_list_begin` / `candidate_list_next` / `candidate_list_end`) collecting up to `limit` candidate `text` strings.
  - `selectCandidate(index)`: `api->select_candidate(session_id, index)`.
  - `clearComposition()`: `api->clear_composition(session_id)`.
  - `getCommitText()`: `RimeCommit` -> `commit.text ?: ""` -> `free_commit`.
  - `shutdown()`: `destroy_session()`, `finalize()`.
- `RimeEngine.kt`: guards all backend calls with a lock, checks `.asset_version` file in `rimeDir` before invoking `assetCopier`, and never throws if `backend.startup()` or `deploy()` fails.

- [ ] **Step 4: Run unit tests and native build verification**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.kevinput.ime.rime.*" :app:externalNativeBuildDebug`
Expected: All `RimeEngineTest` tests PASS and `libkev_rime_jni.so` builds cleanly for `arm64-v8a`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/cpp/ app/src/main/java/com/kevinput/ime/rime/ app/src/test/java/com/kevinput/ime/rime/
git commit -m "feat(rime): add native librime JNI bridge and thread-safe RimeEngine"
```

---

### Task 4: Settings Persistence (`SettingsRepository`) & `KeyEventLogger`

**Files:**
- Create: `app/src/main/java/com/kevinput/ime/settings/ImeSettings.kt`
- Create: `app/src/main/java/com/kevinput/ime/settings/SettingsRepository.kt`
- Create: `app/src/main/java/com/kevinput/ime/util/KeyEventLogger.kt`
- Test: `app/src/test/java/com/kevinput/ime/settings/SettingsRepositoryTest.kt`

**Interfaces:**
- Consumes: `KeyMapConfig`, `ToggleShortcut` from Task 2.
- Produces:
  - `enum class ThemeMode { SYSTEM, DARK, LIGHT }`
  - `data class ImeSettings(val schemaId: String = "double_pinyin_flypy", val quickSelectCount: Int = 7, val useEnglishPunctuationInZh: Boolean = false, val toggleShortcut: ToggleShortcut = ToggleShortcut.SHIFT_SPACE, val altDoubleTapThresholdMs: Int = 300, val customAltKeyMap: Map<Int, String> = emptyMap(), val barHeightDp: Int = 40, val candidateFontSizeSp: Int = 16, val themeMode: ThemeMode = ThemeMode.SYSTEM, val debugKeyEvent: Boolean = false)`
  - `class SettingsRepository(private val dataStore: DataStore<Preferences>)`:
    - `val settingsFlow: Flow<ImeSettings>`
    - `suspend fun setSchemaId(schemaId: String)`
    - `suspend fun setQuickSelectCount(count: Int)`
    - `suspend fun setUseEnglishPunctuationInZh(enabled: Boolean)`
    - `suspend fun setToggleShortcut(shortcut: ToggleShortcut)`
    - `suspend fun setAltDoubleTapThresholdMs(ms: Int)`
    - `suspend fun setCustomAltKeyMap(overrides: Map<Int, String>)`
    - `suspend fun resetAltKeyMap()`
    - `suspend fun setBarHeightDp(dp: Int)`
    - `suspend fun setCandidateFontSizeSp(sp: Int)`
    - `suspend fun setThemeMode(mode: ThemeMode)`
    - `suspend fun setDebugKeyEvent(enabled: Boolean)`
  - `object KeyEventLogger`: `fun formatEvent(action: String, keyCodeName: String, keyCode: Int, scanCode: Int, metaState: Int, isAlt: Boolean, isShift: Boolean, isCtrl: Boolean): String` and `fun logIfEnabled(enabled: Boolean, ...)`

- [ ] **Step 1: Write failing unit tests in `SettingsRepositoryTest.kt`**

Write JVM tests using `PreferenceDataStoreFactory.create { tempFile }`:
- `defaultSettingsMatchSpecValues`
- `updatesPersistAndEmitThroughFlow`
- `outOfRangeValuesAreClampedOnReadAndWrite` (`quickSelectCount` clamped `5..9`, `altDoubleTapThresholdMs` clamped `200..500`, `barHeightDp` clamped `36..48`, `candidateFontSizeSp` clamped `14..20`) *(Review Focus #2)*
- `corruptAltKeyMapJsonFallsBackToEmptyOverrides` *(Review Focus #2)*
- `resetAltKeyMapClearsOverrides`

- [ ] **Step 2: Run tests to verify they fail**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.kevinput.ime.settings.*"`
Expected: FAIL (classes not found).

- [ ] **Step 3: Implement `ImeSettings.kt`, `SettingsRepository.kt`, and `KeyEventLogger.kt`**

Implement `ImeSettings`, `SettingsRepository` (plus a singleton/factory helper `SettingsRepository.from(context)` using `preferencesDataStore(name = "kev_input_settings")`), and `KeyEventLogger`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.kevinput.ime.settings.*"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/kevinput/ime/settings/ImeSettings.kt app/src/main/java/com/kevinput/ime/settings/SettingsRepository.kt app/src/main/java/com/kevinput/ime/util/KeyEventLogger.kt app/src/test/java/com/kevinput/ime/settings/SettingsRepositoryTest.kt
git commit -m "feat(settings): add DataStore SettingsRepository and KeyEventLogger"
```

---

### Task 5: Minimal Bottom Candidate Bar & `BlackBerryImeService`

**Files:**
- Modify: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/xml/method.xml`
- Create: `app/src/main/res/layout/view_candidate_bar.xml`
- Create: `app/src/main/res/layout/item_candidate.xml`
- Create: `app/src/main/res/values/colors.xml`
- Create: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/res/values/themes.xml`
- Create: `app/src/main/java/com/kevinput/ime/service/CandidateAdapter.kt`
- Create: `app/src/main/java/com/kevinput/ime/service/BlackBerryImeService.kt`

**Interfaces:**
- Consumes: `KeyStateMachine`, `KeyMapConfig`, `KeyAction`, `KeyInput`, `FieldOverrideType` (Task 2); `RimeEngine`, `RimeState` (Task 3); `SettingsRepository`, `ImeSettings`, `ThemeMode`, `KeyEventLogger` (Task 4).
- Produces: Registered Android `InputMethodService` (`com.kevinput.ime.service.BlackBerryImeService`) with a single-row XML + `RecyclerView` candidate bar and live settings observation; shared `RimeEngine` singleton holder (`RimeEngineHolder`) so `SettingsActivity` can trigger `deploy()` and `selectSchema()` on the exact live instance.

- [ ] **Step 1: Create IME resources (`method.xml`, layouts, colors, strings, themes) and update `AndroidManifest.xml`**

- `method.xml`: `<input-method android:settingsActivity="com.kevinput.ime.settings.SettingsActivity" android:supportsSwitchingToNextInputMethod="true">` with a Chinese/English subtype.
- `AndroidManifest.xml`: registers `BlackBerryImeService` with `BIND_INPUT_METHOD` permission and `android.view.InputMethod` intent-filter + `android.view.im` meta-data pointing to `@xml/method`; registers `SettingsActivity` with `MAIN`/`LAUNCHER` intent-filter so it can also be opened directly from the home screen for key testing.
- `view_candidate_bar.xml`: single-row horizontal `LinearLayout` (`android:id="@+id/candidate_bar_root"`, default height `40dp`) containing:
  - Left `TextView` status badge (`@+id/tv_status_badge`, pill background, bold, shows `中`/`En`/`123`/`123🔒`/`ABC`/`ABC🔒`)
  - Compact `TextView` preedit pill (`@+id/tv_preedit`, `visibility="gone"` when empty, `maxWidth="110dp"`, `singleLine="true"`, `ellipsize="start"`)
  - Horizontal `RecyclerView` (`@+id/rv_candidates`, `layout_width="0dp"`, `layout_weight="1"`)
- `item_candidate.xml`: compact horizontal item with `TextView` (`@+id/tv_candidate_text`) + clickable ripple feedback.

- [ ] **Step 2: Implement `CandidateAdapter.kt` and `RimeEngineHolder` + `BlackBerryImeService.kt`**

- `CandidateAdapter`:
  - `submitCandidates(items: List<String>, quickSelectCount: Int)`
  - `updateAppearance(fontSizeSp: Float, textColor: Int, indexColor: Int)`
  - Displays `"${position + 1}.$text"` for `position < quickSelectCount`, and `"$text"` for `position >= quickSelectCount`.
  - Clicking an item invokes `onCandidateSelected(position)`; scrolling near end (`position >= itemCount - 5`) invokes `onNeedMoreCandidates()`.
- `BlackBerryImeService`:
  - `override fun onEvaluateInputViewShown(): Boolean = true`
  - `override fun onEvaluateFullscreenMode(): Boolean = false`
  - `onCreate()`: initializes `SettingsRepository`, starts collecting `settingsFlow` on `serviceScope` (updating `KeyStateMachine`, `RimeEngine.selectSchema()` when `schemaId` changes, and candidate bar height/font/theme live), and launches `RimeEngineHolder.ensureInitialized(applicationContext, initialSchema)` on `Dispatchers.IO`.
  - `onStartInput(attribute, restarting)`: calls `clearComposition()`, inspects `attribute.inputType` for password (`TYPE_TEXT_VARIATION_PASSWORD` / `VISIBLE_PASSWORD` / `WEB_PASSWORD`) vs numeric/phone (`TYPE_CLASS_NUMBER` / `TYPE_CLASS_PHONE`), applies or clears `FieldOverrideType` on `KeyStateMachine`, refreshes badge & candidate bar.
  - `onFinishInput()`: clears composition and field override, refreshes UI.
  - `onKeyDown` / `onKeyUp`: logs via `KeyEventLogger` if `debugKeyEvent`, builds `KeyInput` with `hasPreedit = rimeEngine.hasPreedit()`, executes returned `KeyAction`:
    - `CommitText` -> `currentInputConnection?.commitText(text, 1)`
    - `SendToRime` -> `rimeEngine.processKey(keyCode, mask)` -> commit `state.commitText` if non-empty -> render `state`
    - `SelectCandidate(index)` -> guard `index in currentCandidates.indices` *(Review Focus #5)* -> `rimeEngine.selectCandidate(index)` -> commit `state.commitText` -> render `state`
    - `CommitFirstThenCommitText(text)` -> if candidates non-empty `selectCandidate(0)` and commit its text, then commit `text`
    - `CommitRawInputAndClear(trailingText)` -> commit `rimeEngine.getRawInput() + trailingText`, then `clearComposition()`
    - `ClearComposition` / `ToggleLanguage` -> `rimeEngine.clearComposition()` + refresh badge & bar
    - `ConsumeOnly` -> refresh badge, return `true`
    - `PassThrough` -> return `false`

- [ ] **Step 3: Verify Kotlin compilation and unit tests**

Run: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/AndroidManifest.xml app/src/main/res/ app/src/main/java/com/kevinput/ime/service/
git commit -m "feat(ime): implement BlackBerryImeService and minimal single-row candidate bar"
```

---

### Task 6: Jetpack Compose + Material 3 `SettingsActivity` & Full APK Verification

**Files:**
- Create: `app/src/main/java/com/kevinput/ime/settings/SettingsActivity.kt`
- Create: `app/src/main/java/com/kevinput/ime/settings/AltKeyMapEditorScreen.kt`
- Create: `app/src/main/java/com/kevinput/ime/settings/KeyTesterScreen.kt`

**Interfaces:**
- Consumes: `SettingsRepository`, `ImeSettings`, `ThemeMode` (Task 4); `KeyMapConfig`, `ToggleShortcut` (Task 2); `RimeEngineHolder` (Task 5); `KeyEventLogger` (Task 4).
- Produces: Full Material 3 Compose `SettingsActivity` registered in `method.xml` and `AndroidManifest.xml`, plus verified `app-debug.apk`.

- [ ] **Step 1: Implement `AltKeyMapEditorScreen.kt` and `KeyTesterScreen.kt`**

- `AltKeyMapEditorScreen`:
  - Displays all Q20/Q25 keys from `KeyMapConfig.DEFAULT_ALT_MAP.keys` merged with current `customAltKeyMap`, showing key name (e.g. `W`) → mapped character (e.g. `1`) and a badge if customized.
  - Clicking a row opens a Material 3 `AlertDialog` with `OutlinedTextField` to edit the mapped string (single char or short symbol).
  - Top bar / action buttons: **保存** (persists via `SettingsRepository.setCustomAltKeyMap`) and **恢复默认** (`resetAltKeyMap()`).
- `KeyTesterScreen`:
  - Receives `lastKeyEvent: KeyTestRecord?` and `recentEvents: List<KeyTestRecord>` forwarded from `SettingsActivity.dispatchKeyEvent(event)`.
  - Displays a live Material 3 card with: `KeyEvent.keyCodeToString(keyCode)` + numeric `keyCode`, `scanCode`, `metaState` (`0x...`), `Alt`/`Shift`/`Ctrl` active chips, and a scrollable log of the last 20 physical key events.

- [ ] **Step 2: Implement `SettingsActivity.kt`**

- Material 3 dynamic/light/dark theme honoring `settings.themeMode`.
- Lightweight in-activity screen state (`MAIN`, `ALT_KEY_MAP`, `KEY_TESTER`) with system Back handling.
- Intercepts `dispatchKeyEvent` when `currentScreen == KEY_TESTER` so physical keys update `KeyTesterScreen` in real time (while allowing `KEYCODE_BACK` to navigate back).
- Main screen with the 4 required sections:
  1. **输入方案与 Rime**：
     - Schema radio buttons: 小鹤双拼（`double_pinyin_flypy`）/ 雾凇全拼（`rime_ice`）-> `setSchemaId(...)` + `RimeEngineHolder.selectSchema(...)`
     - 快捷选词候选数量滑块（5–9）
     - 「中文时使用英文符号」`Switch`
     - 「重新部署 Rime」`Button`（shows `CircularProgressIndicator` while running `RimeEngineHolder.deploy()` on `Dispatchers.IO`, then shows `Toast` with success/failure result）
  2. **实体按键设置**：
     - 中英文切换组合键选择（`Shift + Space` / `Ctrl + Space` / `Alt + Space`）
     - `Alt` 双击锁定阈值滑块（`200ms`–`500ms`）
     - `Alt` 数字/符号映射表编辑入口
  3. **候选栏外观**：
     - 底部候选栏高度滑块（`36dp`–`48dp`）
     - 候选词字号滑块（`14sp`–`20sp`）
     - 主题分段按钮/单选：跟随系统 / 深色 / 浅色
  4. **真机键位测试器（调试工具）**：
     - 进入「按键检测」测试页按钮
     - `DEBUG_KEY_EVENT` 调试日志 `Switch`

- [ ] **Step 3: Run full test suite and build final `arm64-v8a` APK**

Run: `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug`
Expected: `BUILD SUCCESSFUL` with all unit tests passing.
Verify APK contents (`jar tf app/build/outputs/apk/debug/app-debug.apk`):
- `lib/arm64-v8a/librime.so` present
- `lib/arm64-v8a/libkev_rime_jni.so` present
- `assets/rime/default.custom.yaml`, `assets/rime/double_pinyin_flypy.schema.yaml`, `assets/rime/rime_ice.schema.yaml` present

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/kevinput/ime/settings/
git commit -m "feat(settings): implement Compose Material 3 SettingsActivity, keymap editor, and key tester"
```
