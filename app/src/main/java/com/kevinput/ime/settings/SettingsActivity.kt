package com.kevinput.ime.settings

import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinput.ime.input.ToggleShortcut
import com.kevinput.ime.rime.RimeEngineHolder
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SettingsScreen {
    HOME,
    ENGINE,
    SCHEMA,
    KEYS,
    KEYMAP,
    APPEARANCE,
    DEBUG,
    TESTER
}

class SettingsActivity : ComponentActivity() {

    private lateinit var repository: SettingsRepository
    private var currentScreen by mutableStateOf(SettingsScreen.HOME)
    private var latestKeyTestRecord by mutableStateOf<KeyTestRecord?>(null)
    private val keyTestHistory = mutableStateListOf<KeyTestRecord>()

    private fun parentOf(screen: SettingsScreen): SettingsScreen = when (screen) {
        SettingsScreen.HOME -> SettingsScreen.HOME
        SettingsScreen.ENGINE, SettingsScreen.KEYS, SettingsScreen.APPEARANCE, SettingsScreen.DEBUG -> SettingsScreen.HOME
        SettingsScreen.SCHEMA -> SettingsScreen.ENGINE
        SettingsScreen.KEYMAP -> SettingsScreen.KEYS
        SettingsScreen.TESTER -> SettingsScreen.DEBUG
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = SettingsRepository.from(applicationContext)

        setContent {
            val settings by repository.settingsFlow.collectAsState(initial = ImeSettings())
            val isDark = when (settings.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            MaterialTheme(
                colorScheme = if (isDark) darkColorScheme() else lightColorScheme()
            ) {
                KevPaletteProvider(dark = isDark) {
                    val palette = LocalKevPalette.current
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(palette.surface)
                            .systemBarsPadding()
                    ) {
                        BackHandler(enabled = currentScreen != SettingsScreen.HOME) {
                            currentScreen = parentOf(currentScreen)
                        }

                    val scope = rememberCoroutineScope()
                    var isDeploying by remember { mutableStateOf(false) }

                    when (currentScreen) {
                        SettingsScreen.HOME -> HomeMenuScreen(
                            settings = settings,
                            onShowImePicker = {
                                val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
                                imm?.showInputMethodPicker()
                            },
                            onNavigate = { currentScreen = it }
                        )

                        SettingsScreen.ENGINE -> EngineSettingsScreen(
                            settings = settings,
                            isDeploying = isDeploying,
                            onOpenSchemaPicker = { currentScreen = SettingsScreen.SCHEMA },
                            onQuickSelectCountChange = { scope.launch { repository.setQuickSelectCount(it) } },
                            onEnglishPunctuationToggle = { scope.launch { repository.setUseEnglishPunctuationInZh(it) } },
                            onEnglishCandidatesToggle = { scope.launch { repository.setEnglishCandidatesEnabled(it) } },
                            onDeployRime = {
                                if (!isDeploying) {
                                    isDeploying = true
                                    scope.launch {
                                        val ok = RimeEngineHolder.deploy(applicationContext, settings.schemaId)
                                        isDeploying = false
                                        val msg = if (ok) "Rime 部署成功" else "Rime 部署失败，请检查词库或日志"
                                        Toast.makeText(this@SettingsActivity, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onBack = { currentScreen = SettingsScreen.HOME }
                        )

                        SettingsScreen.SCHEMA -> SchemaPickerScreen(
                            selectedSchemaId = settings.schemaId,
                            onSelectSchema = { schemaId ->
                                scope.launch {
                                    repository.setSchemaId(schemaId)
                                    RimeEngineHolder.selectSchema(schemaId)
                                    currentScreen = SettingsScreen.ENGINE
                                }
                            },
                            onBack = { currentScreen = SettingsScreen.ENGINE }
                        )

                        SettingsScreen.KEYS -> KeysSettingsScreen(
                            settings = settings,
                            onToggleShortcutChange = { scope.launch { repository.setToggleShortcut(it) } },
                            onAltThresholdChange = { scope.launch { repository.setAltDoubleTapThresholdMs(it) } },
                            onLongPressLetterSelectToggle = { scope.launch { repository.setLongPressLetterSelect(it) } },
                            onLongPressShiftToggleLanguage = { scope.launch { repository.setLongPressShiftToggleLanguage(it) } },
                            onOpenKeyMap = { currentScreen = SettingsScreen.KEYMAP },
                            onBack = { currentScreen = SettingsScreen.HOME }
                        )

                        SettingsScreen.KEYMAP -> AltKeyMapEditorScreen(
                            currentOverrides = settings.customAltKeyMap,
                            onSave = { overrides ->
                                scope.launch {
                                    repository.setCustomAltKeyMap(overrides)
                                    Toast.makeText(this@SettingsActivity, "映射配置已保存", Toast.LENGTH_SHORT).show()
                                    currentScreen = SettingsScreen.KEYS
                                }
                            },
                            onResetDefaults = {
                                scope.launch {
                                    repository.resetAltKeyMap()
                                    Toast.makeText(this@SettingsActivity, "已恢复 Q25 默认映射", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onBack = { currentScreen = SettingsScreen.KEYS }
                        )

                        SettingsScreen.APPEARANCE -> AppearanceSettingsScreen(
                            settings = settings,
                            onBarHeightChange = { scope.launch { repository.setBarHeightDp(it) } },
                            onFontSizeChange = { scope.launch { repository.setCandidateFontSizeSp(it) } },
                            onThemeModeChange = { scope.launch { repository.setThemeMode(it) } },
                            onBack = { currentScreen = SettingsScreen.HOME }
                        )

                        SettingsScreen.DEBUG -> DebugSettingsScreen(
                            debugKeyEvent = settings.debugKeyEvent,
                            onOpenTester = { currentScreen = SettingsScreen.TESTER },
                            onDebugKeyEventToggle = { scope.launch { repository.setDebugKeyEvent(it) } },
                            onBack = { currentScreen = SettingsScreen.HOME }
                        )

                        SettingsScreen.TESTER -> {
                            DisposableEffect(Unit) {
                                KeyTesterBus.isTesterActive = true
                                onDispose { KeyTesterBus.isTesterActive = false }
                            }
                            LaunchedEffect(Unit) {
                                KeyTesterBus.events.collect { record ->
                                    recordKeyTestEvent(record)
                                }
                            }
                            KeyTesterScreen(
                                latestEvent = latestKeyTestRecord,
                                history = keyTestHistory,
                                onClearHistory = {
                                    latestKeyTestRecord = null
                                    keyTestHistory.clear()
                                },
                                onBack = { currentScreen = SettingsScreen.DEBUG }
                            )
                        }
                    }
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (currentScreen == SettingsScreen.TESTER && event.keyCode != KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
                val action = if (event.action == KeyEvent.ACTION_DOWN) "DOWN" else "UP"
                KeyTesterBus.emit(action, event.keyCode, event)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun recordKeyTestEvent(record: KeyTestRecord) {
        latestKeyTestRecord = record
        keyTestHistory.add(0, record)
        if (keyTestHistory.size > 20) {
            keyTestHistory.removeAt(keyTestHistory.lastIndex)
        }
    }
}

@Composable
private fun HomeMenuScreen(
    settings: ImeSettings,
    onShowImePicker: () -> Unit,
    onNavigate: (SettingsScreen) -> Unit
) {
    val p = LocalKevPalette.current
    val schemaName = ImeSettings.SUPPORTED_SCHEMAS
        .firstOrNull { it.id == settings.schemaId }
        ?.displayName
        ?.replace("（默认）", "")
        ?: settings.schemaId

    Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
        SettingsTopBar(
            title = "KevInput 设置",
            showBrandBadge = true,
            trailing = { TopPillButton("切换输入法", onClick = onShowImePicker) }
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SettingsCard {
                HomeMenuRow(
                    icon = "拼",
                    title = "输入方案与引擎",
                    summary = "$schemaName · ${settings.quickSelectCount} 个候选",
                    onClick = { onNavigate(SettingsScreen.ENGINE) }
                )
                SettingsCardDivider()
                HomeMenuRow(
                    icon = "⌨",
                    title = "实体按键与手势",
                    summary = "${settings.toggleShortcut.displayName.replace(" ", "")} · ${settings.altDoubleTapThresholdMs}ms",
                    onClick = { onNavigate(SettingsScreen.KEYS) }
                )
                SettingsCardDivider()
                HomeMenuRow(
                    icon = "◑",
                    title = "候选栏外观",
                    summary = "${settings.barHeightDp}dp / ${settings.candidateFontSizeSp}sp · ${settings.themeMode.displayName}",
                    onClick = { onNavigate(SettingsScreen.APPEARANCE) }
                )
                SettingsCardDivider()
                HomeMenuRow(
                    icon = "⌘",
                    title = "真机调试",
                    summary = "按键检测 · Logcat 日志",
                    onClick = { onNavigate(SettingsScreen.DEBUG) }
                )
            }
        }
    }
}

@Composable
private fun HomeMenuRow(
    icon: String,
    title: String,
    summary: String,
    onClick: () -> Unit
) {
    val p = LocalKevPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(p.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Text(text = icon, color = p.accentText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = p.text, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = summary, color = p.textMuted, fontSize = 11.5.sp)
        }
        Text(text = "›", color = p.textMuted, fontSize = 18.sp)
    }
}

@Composable
private fun EngineSettingsScreen(
    settings: ImeSettings,
    isDeploying: Boolean,
    onOpenSchemaPicker: () -> Unit,
    onQuickSelectCountChange: (Int) -> Unit,
    onEnglishPunctuationToggle: (Boolean) -> Unit,
    onEnglishCandidatesToggle: (Boolean) -> Unit,
    onDeployRime: () -> Unit,
    onBack: () -> Unit
) {
    val p = LocalKevPalette.current
    val schemaName = ImeSettings.SUPPORTED_SCHEMAS
        .firstOrNull { it.id == settings.schemaId }
        ?.displayName
        ?.replace("（默认）", "")
        ?: settings.schemaId

    Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
        SettingsTopBar(title = "输入方案与引擎", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenSchemaPicker)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("当前拼音方案", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(settings.schemaId, color = p.textMuted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                    }
                    Text(schemaName, color = p.accentText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("›", color = p.textMuted, fontSize = 18.sp)
                }
                SettingsCardDivider()
                SettingsRangeRow(
                    label = "快捷选词数量",
                    badgeText = "${settings.quickSelectCount} 个",
                    value = settings.quickSelectCount.toFloat(),
                    range = ImeSettings.MIN_QUICK_SELECT_COUNT.toFloat()..ImeSettings.MAX_QUICK_SELECT_COUNT.toFloat(),
                    steps = ImeSettings.MAX_QUICK_SELECT_COUNT - ImeSettings.MIN_QUICK_SELECT_COUNT - 1,
                    onValueChange = { onQuickSelectCountChange(it.roundToInt()) }
                )
                SettingsCardDivider()
                SettingsSwitchRow(
                    title = "中文时使用英文符号",
                    subtitle = "Alt 标点直出半角 ASCII",
                    checked = settings.useEnglishPunctuationInZh,
                    onCheckedChange = onEnglishPunctuationToggle
                )
                SettingsCardDivider()
                SettingsSwitchRow(
                    title = "英文候选联想",
                    subtitle = "melt_eng 词库，选词补空格",
                    checked = settings.englishCandidatesEnabled,
                    onCheckedChange = onEnglishCandidatesToggle
                )
            }

            if (isDeploying) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.surfaceElevated),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = p.accent)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("正在部署 Rime 词库...", color = p.text, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                }
            } else {
                KevPrimaryButton(
                    text = "重新部署 Rime 词库",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDeployRime
                )
            }
        }
    }
}

@Composable
private fun SchemaPickerScreen(
    selectedSchemaId: String,
    onSelectSchema: (String) -> Unit,
    onBack: () -> Unit
) {
    val p = LocalKevPalette.current
    Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
        SettingsTopBar(title = "选择拼音方案", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            SettingsCard {
                ImeSettings.SUPPORTED_SCHEMAS.forEachIndexed { idx, option ->
                    val selected = option.id == selectedSchemaId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectSchema(option.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.displayName,
                                color = if (selected) p.accentText else p.text,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = option.id,
                                color = p.textMuted,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (selected) {
                            Text("✓", color = p.accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (idx < ImeSettings.SUPPORTED_SCHEMAS.lastIndex) {
                        SettingsCardDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun KeysSettingsScreen(
    settings: ImeSettings,
    onToggleShortcutChange: (ToggleShortcut) -> Unit,
    onAltThresholdChange: (Int) -> Unit,
    onLongPressLetterSelectToggle: (Boolean) -> Unit,
    onLongPressShiftToggleLanguage: (Boolean) -> Unit,
    onOpenKeyMap: () -> Unit,
    onBack: () -> Unit
) {
    val p = LocalKevPalette.current
    Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
        SettingsTopBar(title = "实体按键与手势", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            SettingsCard {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text("中英文切换组合键", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(modifier = Modifier.height(8.dp))
                    SegmentedSelector(
                        options = ToggleShortcut.entries.map { it to it.displayName.replace(" ", "") },
                        selected = settings.toggleShortcut,
                        onSelect = onToggleShortcutChange
                    )
                }
                SettingsCardDivider()
                SettingsRangeRow(
                    label = "Alt 双击锁定阈值",
                    badgeText = "${settings.altDoubleTapThresholdMs} ms",
                    value = settings.altDoubleTapThresholdMs.toFloat(),
                    range = ImeSettings.MIN_ALT_DOUBLE_TAP_MS.toFloat()..ImeSettings.MAX_ALT_DOUBLE_TAP_MS.toFloat(),
                    steps = 5,
                    onValueChange = { onAltThresholdChange((it / 50f).roundToInt() * 50) }
                )
                SettingsCardDivider()
                SettingsSwitchRow(
                    title = "长按顶行字母选词",
                    subtitle = "Q–O 对应第 1–9 个候选",
                    checked = settings.longPressLetterSelect,
                    onCheckedChange = onLongPressLetterSelectToggle
                )
                SettingsCardDivider()
                SettingsSwitchRow(
                    title = "长按 Shift 切中英文",
                    subtitle = "单独长按 400ms 触发",
                    checked = settings.longPressShiftToggleLanguage,
                    onCheckedChange = onLongPressShiftToggleLanguage
                )
                SettingsCardDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenKeyMap)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Alt 数字/符号映射表", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(2.dp))
                        val mapSummary = if (settings.customAltKeyMap.isEmpty()) {
                            "当前为默认黑莓键位"
                        } else {
                            "已自定义 ${settings.customAltKeyMap.size} 项映射"
                        }
                        Text(mapSummary, color = p.textMuted, fontSize = 11.5.sp)
                    }
                    Text("›", color = p.textMuted, fontSize = 18.sp)
                }
            }
        }
    }
}

@Composable
private fun AppearanceSettingsScreen(
    settings: ImeSettings,
    onBarHeightChange: (Int) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onBack: () -> Unit
) {
    val p = LocalKevPalette.current
    val previewWords = listOf("好的", "好啊", "哈喽")
    Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
        SettingsTopBar(title = "候选栏外观", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            SettingsCard {
                // Live preview strip
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(p.surfaceElevated)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("实时预览", color = p.textMuted, fontSize = 11.sp)
                        Text("${settings.barHeightDp}dp / ${settings.candidateFontSizeSp}sp", color = p.textMuted, fontSize = 11.sp)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(settings.barHeightDp.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(p.previewBarBg)
                            .border(1.dp, Color(0xFF2E3440), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0x2600B8D4))
                                .border(1.5.dp, Color(0xFF00B8D4), RoundedCornerShape(5.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text("中", color = Color(0xFF67E8F9), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        previewWords.forEachIndexed { idx, word ->
                            val prefix = if (settings.longPressLetterSelect) {
                                "${listOf("Q", "W", "E")[idx]}."
                            } else {
                                "${idx + 1}."
                            }
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = prefix,
                                    color = Color(0xFF94A3B8),
                                    fontSize = (settings.candidateFontSizeSp * 0.72f).sp
                                )
                                Text(
                                    text = word,
                                    color = Color(0xFFE2E8F0),
                                    fontSize = settings.candidateFontSizeSp.sp
                                )
                            }
                        }
                    }
                }
                SettingsCardDivider()
                SettingsRangeRow(
                    label = "候选栏高度",
                    badgeText = "${settings.barHeightDp} dp",
                    value = settings.barHeightDp.toFloat(),
                    range = ImeSettings.MIN_BAR_HEIGHT_DP.toFloat()..ImeSettings.MAX_BAR_HEIGHT_DP.toFloat(),
                    steps = ImeSettings.MAX_BAR_HEIGHT_DP - ImeSettings.MIN_BAR_HEIGHT_DP - 1,
                    onValueChange = { onBarHeightChange(it.roundToInt()) }
                )
                SettingsCardDivider()
                SettingsRangeRow(
                    label = "候选词字号",
                    badgeText = "${settings.candidateFontSizeSp} sp",
                    value = settings.candidateFontSizeSp.toFloat(),
                    range = ImeSettings.MIN_FONT_SIZE_SP.toFloat()..ImeSettings.MAX_FONT_SIZE_SP.toFloat(),
                    steps = ImeSettings.MAX_FONT_SIZE_SP - ImeSettings.MIN_FONT_SIZE_SP - 1,
                    onValueChange = { onFontSizeChange(it.roundToInt()) }
                )
                SettingsCardDivider()
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text("界面主题", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(modifier = Modifier.height(8.dp))
                    SegmentedSelector(
                        options = ThemeMode.entries.map { it to it.displayName },
                        selected = settings.themeMode,
                        onSelect = onThemeModeChange
                    )
                }
            }
        }
    }
}

@Composable
private fun DebugSettingsScreen(
    debugKeyEvent: Boolean,
    onOpenTester: () -> Unit,
    onDebugKeyEventToggle: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val p = LocalKevPalette.current
    Column(modifier = Modifier.fillMaxSize().background(p.bg)) {
        SettingsTopBar(title = "真机调试", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenTester)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("按键检测器", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("实时查看 keyCode / scanCode", color = p.textMuted, fontSize = 11.5.sp)
                    }
                    Text("›", color = p.textMuted, fontSize = 18.sp)
                }
                SettingsCardDivider()
                SettingsSwitchRow(
                    title = "DEBUG_KEY_EVENT 日志",
                    subtitle = "Logcat tag: KevInputKeyEvent",
                    checked = debugKeyEvent,
                    onCheckedChange = onDebugKeyEventToggle
                )
            }
        }
    }
}
