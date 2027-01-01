package com.kevinput.ime.settings

import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kevinput.ime.input.ToggleShortcut
import com.kevinput.ime.rime.RimeEngineHolder
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SettingsScreen {
    MAIN,
    ALT_KEY_MAP,
    KEY_TESTER
}

class SettingsActivity : ComponentActivity() {

    private lateinit var repository: SettingsRepository
    private var currentScreen by mutableStateOf(SettingsScreen.MAIN)
    private var latestKeyTestRecord by mutableStateOf<KeyTestRecord?>(null)
    private val keyTestHistory = mutableStateListOf<KeyTestRecord>()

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
                Surface(modifier = Modifier.fillMaxSize()) {
                    BackHandler(enabled = currentScreen != SettingsScreen.MAIN) {
                        currentScreen = SettingsScreen.MAIN
                    }

                    val scope = rememberCoroutineScope()
                    var isDeploying by remember { mutableStateOf(false) }

                    when (currentScreen) {
                        SettingsScreen.MAIN -> MainSettingsScreen(
                            settings = settings,
                            isDeploying = isDeploying,
                            onShowImePicker = {
                                val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
                                imm?.showInputMethodPicker()
                            },
                            onSelectSchema = { schema ->
                                scope.launch {
                                    repository.setSchemaId(schema)
                                    RimeEngineHolder.selectSchema(schema)
                                }
                            },
                            onQuickSelectCountChange = { count ->
                                scope.launch { repository.setQuickSelectCount(count) }
                            },
                            onEnglishPunctuationToggle = { enabled ->
                                scope.launch { repository.setUseEnglishPunctuationInZh(enabled) }
                            },
                            onEnglishCandidatesToggle = { enabled ->
                                scope.launch { repository.setEnglishCandidatesEnabled(enabled) }
                            },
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
                            onToggleShortcutChange = { shortcut ->
                                scope.launch { repository.setToggleShortcut(shortcut) }
                            },
                            onAltThresholdChange = { ms ->
                                scope.launch { repository.setAltDoubleTapThresholdMs(ms) }
                            },
                            onLongPressLetterSelectToggle = { enabled ->
                                scope.launch { repository.setLongPressLetterSelect(enabled) }
                            },
                            onLongPressShiftToggleLanguage = { enabled ->
                                scope.launch { repository.setLongPressShiftToggleLanguage(enabled) }
                            },
                            onOpenAltKeyMap = { currentScreen = SettingsScreen.ALT_KEY_MAP },
                            onBarHeightChange = { dp ->
                                scope.launch { repository.setBarHeightDp(dp) }
                            },
                            onFontSizeChange = { sp ->
                                scope.launch { repository.setCandidateFontSizeSp(sp) }
                            },
                            onThemeModeChange = { mode ->
                                scope.launch { repository.setThemeMode(mode) }
                            },
                            onOpenKeyTester = { currentScreen = SettingsScreen.KEY_TESTER },
                            onDebugKeyEventToggle = { enabled ->
                                scope.launch { repository.setDebugKeyEvent(enabled) }
                            }
                        )

                        SettingsScreen.ALT_KEY_MAP -> AltKeyMapEditorScreen(
                            currentOverrides = settings.customAltKeyMap,
                            onSave = { overrides ->
                                scope.launch {
                                    repository.setCustomAltKeyMap(overrides)
                                    Toast.makeText(this@SettingsActivity, "映射配置已保存", Toast.LENGTH_SHORT).show()
                                    currentScreen = SettingsScreen.MAIN
                                }
                            },
                            onResetDefaults = {
                                scope.launch {
                                    repository.resetAltKeyMap()
                                    Toast.makeText(this@SettingsActivity, "已恢复 Q25 默认映射", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onBack = { currentScreen = SettingsScreen.MAIN }
                        )

                        SettingsScreen.KEY_TESTER -> {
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
                                onBack = { currentScreen = SettingsScreen.MAIN }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (currentScreen == SettingsScreen.KEY_TESTER && event.keyCode != KeyEvent.KEYCODE_BACK) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainSettingsScreen(
    settings: ImeSettings,
    isDeploying: Boolean,
    onShowImePicker: () -> Unit,
    onSelectSchema: (String) -> Unit,
    onQuickSelectCountChange: (Int) -> Unit,
    onEnglishPunctuationToggle: (Boolean) -> Unit,
    onEnglishCandidatesToggle: (Boolean) -> Unit,
    onDeployRime: () -> Unit,
    onToggleShortcutChange: (ToggleShortcut) -> Unit,
    onAltThresholdChange: (Int) -> Unit,
    onLongPressLetterSelectToggle: (Boolean) -> Unit,
    onLongPressShiftToggleLanguage: (Boolean) -> Unit,
    onOpenAltKeyMap: () -> Unit,
    onBarHeightChange: (Int) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onOpenKeyTester: () -> Unit,
    onDebugKeyEventToggle: (Boolean) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("KevInput 实体键盘设置") })
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = onShowImePicker,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("切换输入法（KevInput / Gboard）")
            }

            // Section 1: 输入方案与 Rime
            SectionHeader("1. 输入方案与 Rime")
            ImeSettings.SUPPORTED_SCHEMAS.forEach { option ->
                SchemaOptionRow(
                    title = option.displayName,
                    subtitle = option.id,
                    selected = settings.schemaId == option.id,
                    onClick = { onSelectSchema(option.id) }
                )
            }

            LabeledSlider(
                label = "快捷选词候选数量",
                valueText = "${settings.quickSelectCount} 个",
                value = settings.quickSelectCount.toFloat(),
                range = ImeSettings.MIN_QUICK_SELECT_COUNT.toFloat()..ImeSettings.MAX_QUICK_SELECT_COUNT.toFloat(),
                steps = ImeSettings.MAX_QUICK_SELECT_COUNT - ImeSettings.MIN_QUICK_SELECT_COUNT - 1,
                onValueChange = { onQuickSelectCountChange(it.roundToInt()) }
            )

            SwitchRow(
                title = "中文时使用英文符号",
                subtitle = "开启后 Alt 标点直出 ASCII 半角符号；关闭时经 Rime 输出中文全角标点",
                checked = settings.useEnglishPunctuationInZh,
                onCheckedChange = onEnglishPunctuationToggle
            )

            SwitchRow(
                title = "英文输入候选联想",
                subtitle = "开启后英文模式使用 melt_eng 词库联想补全，选词自动补空格（密码/数字框自动关闭）",
                checked = settings.englishCandidatesEnabled,
                onCheckedChange = onEnglishCandidatesToggle
            )

            Button(
                onClick = onDeployRime,
                enabled = !isDeploying,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isDeploying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("正在部署 Rime...")
                } else {
                    Text("重新部署 Rime")
                }
            }

            HorizontalDivider()

            // Section 2: 实体按键设置
            SectionHeader("2. 实体按键设置")
            Text("中英文切换组合键", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ToggleShortcut.entries.forEach { shortcut ->
                    FilterChip(
                        selected = settings.toggleShortcut == shortcut,
                        onClick = { onToggleShortcutChange(shortcut) },
                        label = { Text(shortcut.displayName) }
                    )
                }
            }

            LabeledSlider(
                label = "Alt 双击锁定阈值",
                valueText = "${settings.altDoubleTapThresholdMs} ms",
                value = settings.altDoubleTapThresholdMs.toFloat(),
                range = ImeSettings.MIN_ALT_DOUBLE_TAP_MS.toFloat()..ImeSettings.MAX_ALT_DOUBLE_TAP_MS.toFloat(),
                steps = 5,
                onValueChange = { onAltThresholdChange((it / 50f).roundToInt() * 50) }
            )

            SwitchRow(
                title = "长按字母选择候选",
                subtitle = "开启后长按顶行 Q W E R T Y U I O 选第 1–9 个候选词，候选角标显示对应字母",
                checked = settings.longPressLetterSelect,
                onCheckedChange = onLongPressLetterSelectToggle
            )

            SwitchRow(
                title = "长按 Shift 切换中英文",
                subtitle = "开启后单独长按 Shift 键 400ms 直接切换中/英文（不影响 Shift+字母 与双击锁定）",
                checked = settings.longPressShiftToggleLanguage,
                onCheckedChange = onLongPressShiftToggleLanguage
            )

            OutlinedButton(
                onClick = onOpenAltKeyMap,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("编辑 Alt 数字/符号映射表（已自定义 ${settings.customAltKeyMap.size} 项）")
            }

            HorizontalDivider()

            // Section 3: 候选栏外观
            SectionHeader("3. 候选栏外观")
            LabeledSlider(
                label = "候选词行高度",
                valueText = "${settings.barHeightDp} dp",
                value = settings.barHeightDp.toFloat(),
                range = ImeSettings.MIN_BAR_HEIGHT_DP.toFloat()..ImeSettings.MAX_BAR_HEIGHT_DP.toFloat(),
                steps = ImeSettings.MAX_BAR_HEIGHT_DP - ImeSettings.MIN_BAR_HEIGHT_DP - 1,
                onValueChange = { onBarHeightChange(it.roundToInt()) }
            )

            LabeledSlider(
                label = "候选词字号",
                valueText = "${settings.candidateFontSizeSp} sp",
                value = settings.candidateFontSizeSp.toFloat(),
                range = ImeSettings.MIN_FONT_SIZE_SP.toFloat()..ImeSettings.MAX_FONT_SIZE_SP.toFloat(),
                steps = ImeSettings.MAX_FONT_SIZE_SP - ImeSettings.MIN_FONT_SIZE_SP - 1,
                onValueChange = { onFontSizeChange(it.roundToInt()) }
            )

            Text("主题", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        label = { Text(mode.displayName) }
                    )
                }
            }

            HorizontalDivider()

            // Section 4: 真机键位测试器（调试工具）
            SectionHeader("4. 真机键位测试器（调试工具）")
            OutlinedButton(
                onClick = onOpenKeyTester,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("打开按键检测页面")
            }

            SwitchRow(
                title = "调试日志开关（DEBUG_KEY_EVENT）",
                subtitle = "开启后在 Logcat (tag: KevInputKeyEvent) 输出实体键 keyCode 与 metaState",
                checked = settings.debugKeyEvent,
                onCheckedChange = onDebugKeyEventToggle
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun SchemaOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.padding(start = 8.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
