package com.kevinput.ime.service

import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextPaint
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kevinput.ime.R
import com.kevinput.ime.input.FieldOverrideType
import com.kevinput.ime.input.KeyAction
import com.kevinput.ime.input.KeyCodes
import com.kevinput.ime.input.KeyInput
import com.kevinput.ime.input.KeyMapConfig
import com.kevinput.ime.input.KeyStateMachine
import com.kevinput.ime.input.LanguageMode
import com.kevinput.ime.input.LongPressQuickSelectController
import com.kevinput.ime.input.ModifierLockState
import com.kevinput.ime.rime.RimeEngine
import com.kevinput.ime.rime.RimeEngineHolder
import com.kevinput.ime.rime.RimeState
import com.kevinput.ime.settings.ImeSettings
import com.kevinput.ime.settings.KeyTesterBus
import com.kevinput.ime.settings.SettingsRepository
import com.kevinput.ime.settings.ThemeMode
import com.kevinput.ime.symbol.SymbolConfig
import com.kevinput.ime.symbol.SymbolConfigLoader
import com.kevinput.ime.symbol.SymbolPanelAction
import com.kevinput.ime.symbol.SymbolPanelState
import com.kevinput.ime.symbol.SymbolPanelView
import com.kevinput.ime.util.KeyEventLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BlackBerryImeService : InputMethodService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stateMachine = KeyStateMachine()
    private val rimeEngine: RimeEngine get() = RimeEngineHolder.engine

    private lateinit var settingsRepository: SettingsRepository
    private var currentSettings: ImeSettings = ImeSettings()
    private var lastAppliedSchema: String? = null

    private var symbolPanelView: SymbolPanelView? = null
    private var symbolConfig: SymbolConfig = SymbolConfigLoader.defaultConfig()
    private val symbolPanelState = SymbolPanelState()

    private var rootBar: LinearLayout? = null
    private var badgeView: TextView? = null
    private var preeditView: TextView? = null
    private var candidatePageView: TextView? = null
    private var dividerView: View? = null
    private var candidateRecyclerView: RecyclerView? = null
    private var candidateAdapter: CandidateAdapter? = null

    private var currentRimeState: RimeState = RimeState()
    private val paginator = CandidatePaginator()
    private var selectedCandidateIndex: Int = 0
    private var lastMeasuredRvWidth: Int = 0
    private var currentCandidateLimit: Int = RimeEngine.DEFAULT_CANDIDATE_LIMIT
    private var isLoadingMoreCandidates: Boolean = false
    private val consumedKeyDowns: MutableSet<Int> = mutableSetOf()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var longPressRunnable: Runnable? = null
    private var shiftLongPressRunnable: Runnable? = null
    private val longPressController = LongPressQuickSelectController(
        onFlushLetter = { letter ->
            executeAction(KeyAction.SendToRime(letter.code, 0))
        },
        onSelectCandidate = { index ->
            handleCandidateSelected(index)
            renderStatusBadge()
        },
        onNextPage = {
            pageCandidates(1)
        }
    )

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository.from(applicationContext)
        symbolConfig = SymbolConfigLoader.loadFromAssets(applicationContext)

        serviceScope.launch {
            val initialSettings = settingsRepository.settingsFlow.first()
            applySettings(initialSettings)
            RimeEngineHolder.ensureInitialized(applicationContext, initialSettings.schemaId)
        }

        serviceScope.launch {
            settingsRepository.settingsFlow.collectLatest { settings ->
                applySettings(settings)
            }
        }
    }

    override fun onDestroy() {
        cancelLongPressTimer()
        cancelShiftLongPressTimer()
        longPressController.reset()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onEvaluateInputViewShown(): Boolean = true

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.view_ime_root, null)
        symbolPanelView = view.findViewById<SymbolPanelView>(R.id.symbol_panel_view)?.apply {
            onSymbolSelected = { symbol ->
                symbolPanelState.close()
                currentInputConnection?.commitText(symbol, 1)
                render(symbolPanelState)
            }
            onPageSelected = { pageIndex ->
                symbolPanelState.selectPage(pageIndex)
                render(symbolPanelState)
            }
            onCloseRequested = {
                symbolPanelState.close()
                render(symbolPanelState)
            }
        }
        rootBar = view.findViewById(R.id.candidate_bar_root)
        badgeView = view.findViewById(R.id.tv_status_badge)
        preeditView = view.findViewById(R.id.tv_preedit)
        candidatePageView = view.findViewById(R.id.tv_candidate_page)
        dividerView = view.findViewById(R.id.view_divider)
        candidateRecyclerView = view.findViewById(R.id.rv_candidates)

        badgeView?.setOnLongClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showInputMethodPicker()
            true
        }

        val adapter = CandidateAdapter(
            onCandidateClick = { globalIndex -> handleCandidateSelected(globalIndex) }
        )
        candidateAdapter = adapter

        candidateRecyclerView?.apply {
            layoutManager = LinearLayoutManager(this@BlackBerryImeService, RecyclerView.HORIZONTAL, false)
            this.adapter = adapter
            itemAnimator = null
            addOnLayoutChangeListener { v, left, _, right, _, oldLeft, _, oldRight, _ ->
                val newW = right - left
                val oldW = oldRight - oldLeft
                if (newW > 0 && newW != oldW && newW != lastMeasuredRvWidth) {
                    lastMeasuredRvWidth = newW
                    v.post { renderCurrentCandidatePage() }
                }
            }
        }

        applyAppearance(currentSettings)
        renderStatusBadge()
        renderRimeState(currentRimeState)
        symbolPanelView?.render(symbolPanelState)
        return view
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        cancelLongPressTimer()
        cancelShiftLongPressTimer()
        longPressController.reset()
        closeSymbolPanelIfOpen()
        consumedKeyDowns.clear()
        stateMachine.resetTransientModifiers()
        clearRimeComposition()
        val overrideType = detectFieldOverride(attribute?.inputType ?: 0)
        stateMachine.applyFieldOverride(overrideType)
        syncRimeSchemaForCurrentMode()
        renderStatusBadge()
        // Hardware-keyboard device: focus alone does not make the system show
        // the input view (only a tap / showSoftInput does), so keys would be
        // composed invisibly until the user taps the field. Force-show the
        // candidate bar whenever a new input session starts.
        ensureInputViewShown()
    }

    /**
     * Show the candidate bar if it is currently hidden. Called when an input
     * session starts and on every hardware key press, so pressing Back to
     * dismiss the bar does not leave the IME composing invisibly: the next
     * key press brings the bar back.
     */
    private fun ensureInputViewShown() {
        if (isInputViewShown) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            requestShowSelf(0)
        } else {
            @Suppress("DEPRECATION")
            showWindow(true)
        }
    }

    override fun onFinishInput() {
        super.onFinishInput()
        cancelLongPressTimer()
        cancelShiftLongPressTimer()
        longPressController.reset()
        closeSymbolPanelIfOpen()
        consumedKeyDowns.clear()
        stateMachine.resetTransientModifiers()
        clearRimeComposition()
        stateMachine.clearFieldOverride()
        syncRimeSchemaForCurrentMode()
        renderStatusBadge()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        cancelLongPressTimer()
        cancelShiftLongPressTimer()
        longPressController.reset()
        closeSymbolPanelIfOpen()
        consumedKeyDowns.clear()
        stateMachine.resetTransientModifiers()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyAppearance(currentSettings)
        renderStatusBadge()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        KeyEventLogger.logIfEnabled(currentSettings.debugKeyEvent, "DOWN", keyCode, event)
        if (event == null) return super.onKeyDown(keyCode, event)

        // Keys still reach the IME while the bar is hidden (e.g. after Back),
        // but nothing is visible; bring the bar back on the first key press.
        // Back itself is excluded so dismissing the bar still works.
        if (keyCode != KeyEvent.KEYCODE_BACK) {
            ensureInputViewShown()
        }

        if (KeyTesterBus.isTesterActive && keyCode != KeyEvent.KEYCODE_BACK) {
            KeyTesterBus.emit("DOWN", keyCode, event)
            return true
        }

        // Highest-priority SYM symbol panel interception
        if (symbolPanelState.isVisible) {
            cancelShiftLongPressTimer()
            if (handleSymbolPanelKeyDown(keyCode, event)) {
                consumedKeyDowns.add(keyCode)
                return true
            }
        } else if (KeyCodes.isSymKey(keyCode)) {
            cancelShiftLongPressTimer()
            if (event.repeatCount == 0) {
                openSymbolPanel()
            }
            consumedKeyDowns.add(keyCode)
            return true
        }

        // Long-press Shift alone (>= 400ms) toggles ZH <-> EN; pressing any other key cancels it
        if (KeyCodes.isShiftKey(keyCode)) {
            if (event.repeatCount == 0 && currentSettings.longPressShiftToggleLanguage) {
                scheduleShiftLongPress()
            }
        } else {
            cancelShiftLongPressTimer()
        }

        if (longPressController.isConsumedAfterLongPress(keyCode)) {
            return true
        }
        if (event.repeatCount > 0 && longPressController.onRepeatWhilePending(keyCode)) {
            return true
        }
        if (longPressController.hasPending() && !longPressController.isPendingKey(keyCode)) {
            cancelLongPressTimer()
            longPressController.flushPendingForRollover(keyCode)
        }

        if (event.repeatCount == 0 && tryStartLongPressQuickSelect(keyCode, event)) {
            consumedKeyDowns.add(keyCode)
            return true
        }

        val input = KeyInput(
            keyCode = keyCode,
            isShiftPressed = event.isShiftPressed,
            isAltPressed = event.isAltPressed,
            isCtrlPressed = event.isCtrlPressed,
            eventTimeMs = event.eventTime,
            repeatCount = event.repeatCount,
            hasPreedit = rimeEngine.hasPreedit()
        )
        val consumed = executeAction(stateMachine.onKeyDown(input))
        if (consumed) {
            consumedKeyDowns.add(keyCode)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        KeyEventLogger.logIfEnabled(currentSettings.debugKeyEvent, "UP", keyCode, event)
        if (event == null) return super.onKeyUp(keyCode, event)

        if (KeyTesterBus.isTesterActive && keyCode != KeyEvent.KEYCODE_BACK) {
            KeyTesterBus.emit("UP", keyCode, event)
            return true
        }

        if (symbolPanelState.isVisible) {
            consumedKeyDowns.remove(keyCode)
            return true
        }

        if (KeyCodes.isShiftKey(keyCode)) {
            cancelShiftLongPressTimer()
        }

        if (longPressController.isPendingKey(keyCode)) {
            cancelLongPressTimer()
        }
        if (longPressController.onKeyUp(keyCode)) {
            consumedKeyDowns.remove(keyCode)
            return true
        }

        val wasConsumedOnDown = consumedKeyDowns.remove(keyCode)
        val input = KeyInput(
            keyCode = keyCode,
            isShiftPressed = event.isShiftPressed,
            isAltPressed = event.isAltPressed,
            isCtrlPressed = event.isCtrlPressed,
            eventTimeMs = event.eventTime,
            repeatCount = event.repeatCount,
            hasPreedit = rimeEngine.hasPreedit()
        )
        val consumedByStateMachine = executeAction(stateMachine.onKeyUp(input))
        return consumedByStateMachine || wasConsumedOnDown || super.onKeyUp(keyCode, event)
    }

    private fun tryStartLongPressQuickSelect(keyCode: Int, event: KeyEvent): Boolean {
        if (!currentSettings.longPressLetterSelect) return false
        val badge = stateMachine.currentBadgeState()
        val candidateModeActive = badge.language == LanguageMode.ZH || stateMachine.isEnglishCandidateMode()
        if (!candidateModeActive || badge.altState != ModifierLockState.OFF) return false
        if (event.isAltPressed || event.isShiftPressed || event.isCtrlPressed) return false
        if (!rimeEngine.hasPreedit() || currentRimeState.candidates.isEmpty()) return false

        val letter = KeyCodes.toLowerAsciiLetter(keyCode) ?: return false

        // Long-press P flips to the next candidate page
        if (keyCode == KeyCodes.KEYCODE_P) {
            val hasNextPage = (paginator.currentStartIndex + paginator.currentPageSize) < currentRimeState.candidates.size ||
                currentRimeState.hasMoreCandidates
            if (!hasNextPage) return false
            cancelLongPressTimer()
            if (!longPressController.tryStartPendingNextPage(keyCode, letter)) return false
            val runnable = Runnable {
                longPressRunnable = null
                longPressController.onLongPressTimeout(keyCode)
            }
            longPressRunnable = runnable
            mainHandler.postDelayed(runnable, LONG_PRESS_SELECT_MS)
            return true
        }

        val localIndex = TOP_ROW_QUICK_SELECT_KEYCODES.indexOf(keyCode)
        if (localIndex < 0 || localIndex >= paginator.currentPageSize) return false
        val globalIndex = paginator.currentStartIndex + localIndex
        if (globalIndex !in currentRimeState.candidates.indices) {
            return false
        }

        cancelLongPressTimer()
        if (!longPressController.tryStartPending(keyCode, letter, globalIndex)) return false
        val runnable = Runnable {
            longPressRunnable = null
            longPressController.onLongPressTimeout(keyCode)
        }
        longPressRunnable = runnable
        mainHandler.postDelayed(runnable, LONG_PRESS_SELECT_MS)
        return true
    }

    private fun openSymbolPanel() {
        cancelLongPressTimer()
        longPressController.reset()
        // If currently composing, commit the highlighted candidate (without trailing space) before opening SYM
        if (rimeEngine.hasPreedit() && currentRimeState.candidates.isNotEmpty()) {
            handleCandidateSelected(selectedCandidateIndex, appendEnglishSpace = false)
        } else if (rimeEngine.hasPreedit()) {
            val raw = rimeEngine.getRawInput()
            if (raw.isNotEmpty()) currentInputConnection?.commitText(applyCapsLockCase(raw), 1)
            clearRimeComposition()
        }
        val useChineseSymbols = stateMachine.currentBadgeState().language == LanguageMode.ZH &&
            !currentSettings.useEnglishPunctuationInZh
        val pages = if (useChineseSymbols) symbolConfig.zhPages else symbolConfig.enPages
        symbolPanelState.open(pages, symbolConfig.columns)
        symbolPanelView?.render(symbolPanelState)
    }

    private fun handleSymbolPanelKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        return when (val action = symbolPanelState.onKeyDown(keyCode, event.isShiftPressed, event.repeatCount)) {
            SymbolPanelAction.NotHandled -> false
            SymbolPanelAction.Consumed -> true
            SymbolPanelAction.StateChanged -> {
                symbolPanelView?.render(symbolPanelState)
                true
            }
            SymbolPanelAction.Closed -> {
                symbolPanelView?.render(symbolPanelState)
                true
            }
            is SymbolPanelAction.CommitAndClose -> {
                currentInputConnection?.commitText(action.symbol, 1)
                symbolPanelView?.render(symbolPanelState)
                true
            }
        }
    }

    private fun closeSymbolPanelIfOpen() {
        if (symbolPanelState.isVisible) {
            symbolPanelState.close()
            symbolPanelView?.render(symbolPanelState)
        }
    }

    private fun cancelLongPressTimer() {
        longPressRunnable?.let { mainHandler.removeCallbacks(it) }
        longPressRunnable = null
    }

    private fun scheduleShiftLongPress() {
        cancelShiftLongPressTimer()
        val runnable = Runnable {
            shiftLongPressRunnable = null
            executeAction(stateMachine.toggleLanguageFromLongPressShift())
        }
        shiftLongPressRunnable = runnable
        mainHandler.postDelayed(runnable, LONG_PRESS_SHIFT_TOGGLE_MS)
    }

    private fun cancelShiftLongPressTimer() {
        shiftLongPressRunnable?.let { mainHandler.removeCallbacks(it) }
        shiftLongPressRunnable = null
    }

    /**
     * While English Caps Lock is engaged, melt_eng still returns lowercase
     * candidates and only capitalizes the first letter on commit, so force
     * preedit / candidates / committed English text to all-uppercase here.
     */
    private fun applyCapsLockCase(text: String): String =
        if (stateMachine.isEnglishCapsLock()) text.uppercase() else text

    private fun executeAction(action: KeyAction): Boolean {
        return when (action) {
            is KeyAction.CommitText -> {
                currentInputConnection?.commitText(action.text, 1)
                renderStatusBadge()
                true
            }
            is KeyAction.SendToRime -> {
                currentCandidateLimit = RimeEngine.DEFAULT_CANDIDATE_LIMIT
                val state = rimeEngine.processKey(action.keyCode, action.mask, currentCandidateLimit)
                if (state.commitText.isNotEmpty()) {
                    currentInputConnection?.commitText(applyCapsLockCase(state.commitText), 1)
                }
                renderRimeState(state)
                renderStatusBadge()
                true
            }
            is KeyAction.SelectCandidate -> {
                if (action.index in 0 until paginator.currentPageSize) {
                    handleCandidateSelected(paginator.currentStartIndex + action.index)
                }
                renderStatusBadge()
                true
            }
            is KeyAction.MoveCandidateSelection -> {
                moveCandidateSelection(action.delta)
                true
            }
            is KeyAction.PageCandidates -> {
                pageCandidates(action.deltaPages)
                true
            }
            KeyAction.SelectHighlightedCandidate -> {
                if (currentRimeState.candidates.isNotEmpty()) {
                    handleCandidateSelected(selectedCandidateIndex)
                } else if (stateMachine.isEnglishCandidateMode() && rimeEngine.hasPreedit()) {
                    val raw = rimeEngine.getRawInput()
                    if (raw.isNotEmpty()) {
                        currentInputConnection?.commitText(applyCapsLockCase("$raw "), 1)
                    }
                    clearRimeComposition()
                }
                renderStatusBadge()
                true
            }
            is KeyAction.CommitFirstThenCommitText -> {
                if (currentRimeState.candidates.isNotEmpty()) {
                    val state = rimeEngine.selectCandidate(0, RimeEngine.DEFAULT_CANDIDATE_LIMIT)
                    if (state.commitText.isNotEmpty()) {
                        currentInputConnection?.commitText(applyCapsLockCase(state.commitText), 1)
                    }
                    renderRimeState(state)
                } else if (stateMachine.isEnglishCandidateMode() && rimeEngine.hasPreedit()) {
                    val raw = rimeEngine.getRawInput()
                    if (raw.isNotEmpty()) {
                        currentInputConnection?.commitText(applyCapsLockCase(raw), 1)
                    }
                    clearRimeComposition()
                } else {
                    clearRimeComposition()
                }
                currentInputConnection?.commitText(action.text, 1)
                renderStatusBadge()
                true
            }
            is KeyAction.CommitRawInputAndClear -> {
                val raw = rimeEngine.getRawInput()
                val combined = raw + action.trailingText
                if (combined.isNotEmpty()) {
                    currentInputConnection?.commitText(applyCapsLockCase(combined), 1)
                }
                clearRimeComposition()
                renderStatusBadge()
                true
            }
            KeyAction.ClearComposition -> {
                clearRimeComposition()
                renderStatusBadge()
                true
            }
            KeyAction.ToggleLanguage -> {
                clearRimeComposition()
                syncRimeSchemaForCurrentMode()
                renderStatusBadge()
                true
            }
            KeyAction.ConsumeOnly -> {
                renderStatusBadge()
                true
            }
            KeyAction.PassThrough -> false
        }
    }

    private fun pageCandidates(deltaPages: Int) {
        if (currentRimeState.candidates.isEmpty()) return
        if (deltaPages > 0) {
            preloadCandidatesIfNeeded()
            if (paginator.nextPage(currentRimeState.candidates.size)) {
                selectedCandidateIndex = paginator.currentStartIndex
                renderCurrentCandidatePage()
            }
        } else if (deltaPages < 0) {
            if (paginator.prevPage()) {
                selectedCandidateIndex = paginator.currentStartIndex
                renderCurrentCandidatePage()
            }
        }
    }

    private fun moveCandidateSelection(delta: Int) {
        if (currentRimeState.candidates.isEmpty()) return
        if (delta > 0) preloadCandidatesIfNeeded()
        val maxIdx = currentRimeState.candidates.lastIndex
        val nextIdx = (selectedCandidateIndex + delta).coerceIn(0, maxIdx)
        if (nextIdx == selectedCandidateIndex) return

        val pageEnd = paginator.currentStartIndex + paginator.currentPageSize
        if (nextIdx >= pageEnd) {
            if (paginator.nextPage(currentRimeState.candidates.size)) {
                selectedCandidateIndex = paginator.currentStartIndex
                renderCurrentCandidatePage()
            }
        } else if (nextIdx < paginator.currentStartIndex) {
            if (paginator.prevPage()) {
                selectedCandidateIndex = nextIdx
                renderCurrentCandidatePage()
            }
        } else {
            selectedCandidateIndex = nextIdx
            candidateAdapter?.setSelectedIndex(selectedCandidateIndex)
        }
    }

    private fun preloadCandidatesIfNeeded() {
        val remaining = currentRimeState.candidates.size - (paginator.currentStartIndex + paginator.currentPageSize)
        if (remaining <= currentSettings.quickSelectCount && currentRimeState.hasMoreCandidates) {
            loadMoreCandidatesIfAvailable()
        }
    }

    private fun handleCandidateSelected(index: Int, appendEnglishSpace: Boolean = true) {
        if (index !in currentRimeState.candidates.indices) return
        currentCandidateLimit = RimeEngine.DEFAULT_CANDIDATE_LIMIT
        val state = rimeEngine.selectCandidate(index, currentCandidateLimit)
        if (state.commitText.isNotEmpty()) {
            val shouldAddSpace = appendEnglishSpace &&
                stateMachine.isEnglishCandidateMode() &&
                state.preedit.isEmpty()
            val textToCommit = applyCapsLockCase(if (shouldAddSpace) "${state.commitText} " else state.commitText)
            currentInputConnection?.commitText(textToCommit, 1)
        }
        renderRimeState(state)
    }

    private fun loadMoreCandidatesIfAvailable() {
        if (isLoadingMoreCandidates || !currentRimeState.hasMoreCandidates || !rimeEngine.hasPreedit()) return
        isLoadingMoreCandidates = true
        try {
            val nextLimit = currentCandidateLimit + RimeEngine.DEFAULT_CANDIDATE_LIMIT
            val fetched = rimeEngine.loadCandidates(nextLimit + 1)
            val hasMore = fetched.size > nextLimit
            val items = if (hasMore) fetched.take(nextLimit) else fetched
            currentCandidateLimit = nextLimit
            currentRimeState = currentRimeState.copy(
                candidates = items.map { applyCapsLockCase(it) },
                hasMoreCandidates = hasMore
            )
        } finally {
            isLoadingMoreCandidates = false
        }
    }

    private fun clearRimeComposition() {
        currentCandidateLimit = RimeEngine.DEFAULT_CANDIDATE_LIMIT
        val cleared = rimeEngine.clearComposition()
        renderRimeState(cleared)
    }

    private fun applySettings(settings: ImeSettings) {
        currentSettings = settings
        stateMachine.updateConfig(
            toggleShortcut = settings.toggleShortcut,
            altDoubleTapThresholdMs = settings.altDoubleTapThresholdMs.toLong(),
            quickSelectCount = settings.quickSelectCount,
            useEnglishPunctuationInZh = settings.useEnglishPunctuationInZh,
            englishCandidatesEnabled = settings.englishCandidatesEnabled,
            altKeyMap = KeyMapConfig.mergedMap(settings.customAltKeyMap)
        )

        syncRimeSchemaForCurrentMode()
        applyAppearance(settings)
        renderStatusBadge()
        renderCurrentCandidatePage()
    }

    private fun syncRimeSchemaForCurrentMode() {
        val targetSchema = if (stateMachine.isEnglishCandidateMode()) {
            ImeSettings.SCHEMA_MELT_ENG
        } else {
            currentSettings.schemaId
        }
        if (lastAppliedSchema != targetSchema) {
            lastAppliedSchema = targetSchema
            serviceScope.launch {
                RimeEngineHolder.selectSchema(targetSchema)
            }
        }
    }

    private fun applyAppearance(settings: ImeSettings) {
        val bar = rootBar ?: return
        val candidateRow = candidateRecyclerView
        val heightPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            settings.barHeightDp.toFloat(),
            resources.displayMetrics
        ).toInt()
        if (candidateRow != null) {
            candidateRow.layoutParams = (candidateRow.layoutParams ?: LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                heightPx
            )).apply {
                height = heightPx
            }
        }

        val dark = isDarkTheme(settings.themeMode)
        symbolPanelView?.applyTheme(dark)
        if (symbolPanelState.isVisible) {
            symbolPanelView?.render(symbolPanelState)
        }
        bar.setBackgroundColor(
            ContextCompat.getColor(this, if (dark) R.color.bar_bg_dark else R.color.bar_bg_light)
        )
        preeditView?.setTextColor(
            ContextCompat.getColor(this, if (dark) R.color.preedit_text_dark else R.color.preedit_text_light)
        )
        dividerView?.setBackgroundColor(
            ContextCompat.getColor(this, if (dark) R.color.divider_dark else R.color.divider_light)
        )

        val candidateColor = ContextCompat.getColor(
            this,
            if (dark) R.color.candidate_text_dark else R.color.candidate_text_light
        )
        val indexColor = ContextCompat.getColor(
            this,
            if (dark) R.color.candidate_index_dark else R.color.candidate_index_light
        )
        val pillBgColor = ContextCompat.getColor(
            this,
            if (dark) R.color.badge_bg_normal_dark else R.color.badge_bg_normal_light
        )
        val pillTextColor = ContextCompat.getColor(
            this,
            if (dark) R.color.badge_text_normal_dark else R.color.badge_text_normal_light
        )
        (candidatePageView?.background?.mutate() as? GradientDrawable)?.setColor(pillBgColor)
        candidatePageView?.setTextColor(pillTextColor)
        candidateAdapter?.updateAppearance(
            fontSizeSp = settings.candidateFontSizeSp.toFloat(),
            textColor = candidateColor,
            indexColor = indexColor
        )
    }

    private fun renderStatusBadge() {
        val badge = badgeView ?: return
        val state = stateMachine.currentBadgeState()
        badge.text = stateMachine.badgeLabel()

        val highlighted = state.altState != ModifierLockState.OFF ||
            state.shiftState != ModifierLockState.OFF
        val dark = isDarkTheme(currentSettings.themeMode)
        val bgColor = ContextCompat.getColor(
            this,
            when {
                highlighted -> R.color.badge_bg_accent
                dark -> R.color.badge_bg_normal_dark
                else -> R.color.badge_bg_normal_light
            }
        )
        val textColor = ContextCompat.getColor(
            this,
            when {
                highlighted -> R.color.badge_text_accent
                dark -> R.color.badge_text_normal_dark
                else -> R.color.badge_text_normal_light
            }
        )
        (badge.background.mutate() as? GradientDrawable)?.setColor(bgColor)
        badge.setTextColor(textColor)
    }

    private fun renderRimeState(state: RimeState) {
        val displayState = if (stateMachine.isEnglishCapsLock()) {
            state.copy(
                preedit = state.preedit.uppercase(),
                candidates = state.candidates.map { it.uppercase() }
            )
        } else {
            state
        }
        currentRimeState = displayState
        selectedCandidateIndex = 0
        paginator.reset()
        preeditView?.text = displayState.preedit
        renderCurrentCandidatePage()
    }

    private fun renderCurrentCandidatePage() {
        val candidates = currentRimeState.candidates
        if (candidates.isEmpty()) {
            paginator.reset()
            candidateAdapter?.submitPage(
                CandidatePageSlice(0, emptyList(), 0f),
                0,
                currentSettings.longPressLetterSelect
            )
            renderCandidatePageIndicator()
            return
        }

        val rv = candidateRecyclerView
        if (rv != null && rv.width == 0) {
            rv.post { renderCurrentCandidatePage() }
        }

        val dm = resources.displayMetrics
        val rvWidth = rv?.width?.takeIf { it > 0 } ?: dm.widthPixels
        lastMeasuredRvWidth = rvWidth
        val horizontalInsets = (rv?.paddingStart ?: 0) + (rv?.paddingEnd ?: 0)
        val availableWidth = (rvWidth - horizontalInsets).toFloat().coerceAtLeast(100f)

        val paint = TextPaint().apply {
            textSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                currentSettings.candidateFontSizeSp.toFloat(),
                dm
            )
        }
        // Item outer padding (5dp*2) + selected pill inner padding (6dp*2) = 22dp
        val itemExtraPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 22f, dm)

        val slice = paginator.computePage(
            candidates = candidates,
            availableWidthPx = availableWidth,
            maxPerPage = currentSettings.quickSelectCount,
            itemExtraWidthPx = itemExtraPx,
            prefixProvider = { localIdx ->
                CandidateAdapter.prefixFor(localIdx, currentSettings.longPressLetterSelect)
            },
            measureTextPx = { text -> paint.measureText(text) }
        )

        candidateAdapter?.submitPage(
            slice = slice,
            selectedGlobalIndex = selectedCandidateIndex,
            useTopRowLetterLabels = currentSettings.longPressLetterSelect
        )
        preloadCandidatesIfNeeded()
        renderCandidatePageIndicator()
    }

    private fun renderCandidatePageIndicator() {
        val pageView = candidatePageView ?: return
        val total = currentRimeState.candidates.size
        if (total == 0 || paginator.currentPageSize == 0) {
            pageView.visibility = View.GONE
            return
        }
        val currentPage = paginator.currentPageNumber()
        val remaining = (total - (paginator.currentStartIndex + paginator.currentPageSize)).coerceAtLeast(0)
        val remainingPages = if (remaining == 0) 0 else ((remaining - 1) / paginator.currentPageSize) + 1
        val totalPages = currentPage + remainingPages
        val suffix = if (currentRimeState.hasMoreCandidates) "+" else ""
        pageView.text = "$currentPage/$totalPages$suffix"
        pageView.visibility = View.VISIBLE
    }

    private fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> {
            val nightMask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            nightMask == Configuration.UI_MODE_NIGHT_YES
        }
    }

    private fun detectFieldOverride(inputType: Int): FieldOverrideType {
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        if (inputClass == InputType.TYPE_CLASS_NUMBER || inputClass == InputType.TYPE_CLASS_PHONE) {
            return FieldOverrideType.NUMERIC
        }
        if (inputClass == InputType.TYPE_CLASS_TEXT) {
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            ) {
                return FieldOverrideType.PASSWORD
            }
        }
        return FieldOverrideType.NONE
    }

    companion object {
        private const val LONG_PRESS_SELECT_MS = 250L
        private const val LONG_PRESS_SHIFT_TOGGLE_MS = 400L
        private val TOP_ROW_QUICK_SELECT_KEYCODES = intArrayOf(
            KeyCodes.KEYCODE_Q,
            KeyCodes.KEYCODE_W,
            KeyCodes.KEYCODE_E,
            KeyCodes.KEYCODE_R,
            KeyCodes.KEYCODE_T,
            KeyCodes.KEYCODE_Y,
            KeyCodes.KEYCODE_U,
            KeyCodes.KEYCODE_I,
            KeyCodes.KEYCODE_O
        )
    }
}
