package com.kevinput.ime.service

import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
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
    private var candidatePageContainer: LinearLayout? = null
    private var candidatePageView: TextView? = null
    private var pagePrevButton: TextView? = null
    private var pageNextButton: TextView? = null
    private var dividerView: View? = null
    private var candidateRecyclerView: RecyclerView? = null
    private var candidateAdapter: CandidateAdapter? = null

    private var currentRimeState: RimeState = RimeState()
    private var selectedCandidateIndex: Int = 0
    private var currentPageStartOffset: Int = 0
    private val pageStartHistory: MutableList<Int> = mutableListOf(0)
    private var currentCandidateLimit: Int = RimeEngine.DEFAULT_CANDIDATE_LIMIT
    private var isLoadingMoreCandidates: Boolean = false
    private val consumedKeyDowns: MutableSet<Int> = mutableSetOf()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var longPressRunnable: Runnable? = null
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
        candidatePageContainer = view.findViewById(R.id.candidate_page_container)
        candidatePageView = view.findViewById(R.id.tv_candidate_page)
        pagePrevButton = view.findViewById(R.id.btn_page_prev)
        pageNextButton = view.findViewById(R.id.btn_page_next)
        dividerView = view.findViewById(R.id.view_divider)

        pagePrevButton?.setOnClickListener { pageCandidates(-1) }
        pageNextButton?.setOnClickListener { pageCandidates(1) }
        candidateRecyclerView = view.findViewById(R.id.rv_candidates)

        badgeView?.setOnLongClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showInputMethodPicker()
            true
        }

        val adapter = CandidateAdapter(
            onCandidateClick = { index -> handleCandidateSelected(index) },
            onNeedMoreCandidates = { loadMoreCandidatesIfAvailable() }
        )
        candidateAdapter = adapter

        candidateRecyclerView?.apply {
            layoutManager = LinearLayoutManager(this@BlackBerryImeService, RecyclerView.HORIZONTAL, false)
            this.adapter = adapter
            itemAnimator = null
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
        longPressController.reset()
        closeSymbolPanelIfOpen()
        consumedKeyDowns.clear()
        stateMachine.resetTransientModifiers()
        clearRimeComposition()
        val overrideType = detectFieldOverride(attribute?.inputType ?: 0)
        stateMachine.applyFieldOverride(overrideType)
        renderStatusBadge()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        cancelLongPressTimer()
        longPressController.reset()
        closeSymbolPanelIfOpen()
        consumedKeyDowns.clear()
        stateMachine.resetTransientModifiers()
        clearRimeComposition()
        stateMachine.clearFieldOverride()
        renderStatusBadge()
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        cancelLongPressTimer()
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

        if (KeyTesterBus.isTesterActive && keyCode != KeyEvent.KEYCODE_BACK) {
            KeyTesterBus.emit("DOWN", keyCode, event)
            return true
        }

        // Highest-priority SYM symbol panel interception
        if (symbolPanelState.isVisible) {
            if (handleSymbolPanelKeyDown(keyCode, event)) {
                consumedKeyDowns.add(keyCode)
                return true
            }
        } else if (KeyCodes.isSymKey(keyCode)) {
            if (event.repeatCount == 0) {
                openSymbolPanel()
            }
            consumedKeyDowns.add(keyCode)
            return true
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
        if (badge.language != LanguageMode.ZH || badge.altState != ModifierLockState.OFF) return false
        if (event.isAltPressed || event.isShiftPressed || event.isCtrlPressed) return false
        if (!rimeEngine.hasPreedit() || currentRimeState.candidates.isEmpty()) return false

        val letter = KeyCodes.toLowerAsciiLetter(keyCode) ?: return false

        // Long-press P flips to the next candidate page (overlapping last item as first of next page)
        if (keyCode == KeyCodes.KEYCODE_P) {
            val pageStep = (currentSettings.quickSelectCount - 1).coerceAtLeast(1)
            val hasNextPage = (currentPageStartOffset + pageStep) < currentRimeState.candidates.size ||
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
        if (localIndex < 0 || localIndex >= currentSettings.quickSelectCount) return false
        val globalIndex = currentPageStartOffset + localIndex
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
        // If currently composing pinyin, commit the highlighted candidate first so no text is lost
        if (rimeEngine.hasPreedit() && currentRimeState.candidates.isNotEmpty()) {
            handleCandidateSelected(selectedCandidateIndex)
        } else if (rimeEngine.hasPreedit()) {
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
                    currentInputConnection?.commitText(state.commitText, 1)
                }
                renderRimeState(state)
                renderStatusBadge()
                true
            }
            is KeyAction.SelectCandidate -> {
                handleCandidateSelected(currentPageStartOffset + action.index)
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
                handleCandidateSelected(selectedCandidateIndex)
                renderStatusBadge()
                true
            }
            is KeyAction.CommitFirstThenCommitText -> {
                if (currentRimeState.candidates.isNotEmpty()) {
                    val state = rimeEngine.selectCandidate(0, RimeEngine.DEFAULT_CANDIDATE_LIMIT)
                    if (state.commitText.isNotEmpty()) {
                        currentInputConnection?.commitText(state.commitText, 1)
                    }
                    renderRimeState(state)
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
                    currentInputConnection?.commitText(combined, 1)
                }
                clearRimeComposition()
                renderStatusBadge()
                true
            }
            KeyAction.ClearComposition, KeyAction.ToggleLanguage -> {
                clearRimeComposition()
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
        val pageSize = currentSettings.quickSelectCount
        val lm = candidateRecyclerView?.layoutManager as? LinearLayoutManager

        if (deltaPages > 0) {
            val lastComplete = lm?.findLastCompletelyVisibleItemPosition() ?: -1
            val visibleNext = if (lastComplete >= currentPageStartOffset) {
                lastComplete + 1
            } else {
                currentPageStartOffset + (pageSize - 1).coerceAtLeast(1)
            }
            val maxStep = currentPageStartOffset + pageSize
            val targetOffset = minOf(visibleNext, maxStep)

            if (targetOffset + pageSize >= currentRimeState.candidates.size) {
                loadMoreCandidatesIfAvailable()
            }
            if (targetOffset >= currentRimeState.candidates.size) return

            pageStartHistory.add(targetOffset)
            currentPageStartOffset = targetOffset
            selectedCandidateIndex = targetOffset
            candidateAdapter?.setPageAndSelection(currentPageStartOffset, selectedCandidateIndex)
            lm?.scrollToPositionWithOffset(currentPageStartOffset, 0)
            renderCandidatePageIndicator()
        } else if (deltaPages < 0) {
            if (pageStartHistory.size <= 1) return
            pageStartHistory.removeAt(pageStartHistory.lastIndex)
            val prevOffset = pageStartHistory.last()
            currentPageStartOffset = prevOffset
            selectedCandidateIndex = prevOffset
            candidateAdapter?.setPageAndSelection(currentPageStartOffset, selectedCandidateIndex)
            lm?.scrollToPositionWithOffset(currentPageStartOffset, 0)
            renderCandidatePageIndicator()
        }
    }

    private fun moveCandidateSelection(delta: Int) {
        if (currentRimeState.candidates.isEmpty()) return
        if (delta > 0 && selectedCandidateIndex >= currentRimeState.candidates.size - 5) {
            loadMoreCandidatesIfAvailable()
        }
        val maxIdx = currentRimeState.candidates.lastIndex
        val nextIdx = (selectedCandidateIndex + delta).coerceIn(0, maxIdx)
        if (nextIdx != selectedCandidateIndex) {
            selectedCandidateIndex = nextIdx
            val pageSize = currentSettings.quickSelectCount
            val pageStep = (pageSize - 1).coerceAtLeast(1)
            val newPageOffset = when {
                selectedCandidateIndex >= currentPageStartOffset + pageSize ->
                    currentPageStartOffset + pageStep
                selectedCandidateIndex < currentPageStartOffset ->
                    (currentPageStartOffset - pageStep).coerceAtLeast(0)
                else -> currentPageStartOffset
            }
            if (newPageOffset != currentPageStartOffset) {
                currentPageStartOffset = newPageOffset
                candidateAdapter?.setPageAndSelection(currentPageStartOffset, selectedCandidateIndex)
                (candidateRecyclerView?.layoutManager as? LinearLayoutManager)
                    ?.scrollToPositionWithOffset(currentPageStartOffset, 0)
                renderCandidatePageIndicator()
            } else {
                candidateAdapter?.setSelectedIndex(selectedCandidateIndex)
                candidateRecyclerView?.smoothScrollToPosition(selectedCandidateIndex)
            }
        }
    }

    private fun handleCandidateSelected(index: Int) {
        if (index !in currentRimeState.candidates.indices) return
        currentCandidateLimit = RimeEngine.DEFAULT_CANDIDATE_LIMIT
        val state = rimeEngine.selectCandidate(index, currentCandidateLimit)
        if (state.commitText.isNotEmpty()) {
            currentInputConnection?.commitText(state.commitText, 1)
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
                candidates = items,
                hasMoreCandidates = hasMore
            )
            candidateAdapter?.appendCandidates(
                items,
                currentSettings.quickSelectCount,
                currentSettings.longPressLetterSelect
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
            altKeyMap = KeyMapConfig.mergedMap(settings.customAltKeyMap)
        )

        if (lastAppliedSchema != settings.schemaId) {
            lastAppliedSchema = settings.schemaId
            serviceScope.launch {
                RimeEngineHolder.selectSchema(settings.schemaId)
            }
        }

        applyAppearance(settings)
        renderStatusBadge()
        candidateAdapter?.submitCandidates(
            currentRimeState.candidates,
            settings.quickSelectCount,
            selectedCandidateIndex,
            settings.longPressLetterSelect,
            currentPageStartOffset
        )
        renderCandidatePageIndicator()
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
        (candidatePageContainer?.background?.mutate() as? GradientDrawable)?.setColor(pillBgColor)
        candidatePageView?.setTextColor(pillTextColor)
        pagePrevButton?.setTextColor(pillTextColor)
        pageNextButton?.setTextColor(pillTextColor)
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
        currentRimeState = state
        selectedCandidateIndex = 0
        currentPageStartOffset = 0
        pageStartHistory.clear()
        pageStartHistory.add(0)
        preeditView?.text = state.preedit
        candidateAdapter?.submitCandidates(
            state.candidates,
            currentSettings.quickSelectCount,
            selectedCandidateIndex,
            currentSettings.longPressLetterSelect,
            currentPageStartOffset
        )
        if (state.candidates.isNotEmpty()) {
            candidateRecyclerView?.scrollToPosition(0)
        }
        renderCandidatePageIndicator()
    }

    private fun renderCandidatePageIndicator() {
        val container = candidatePageContainer ?: return
        val pageView = candidatePageView ?: return
        val total = currentRimeState.candidates.size
        if (total == 0) {
            container.visibility = View.GONE
            return
        }
        val lm = candidateRecyclerView?.layoutManager as? LinearLayoutManager
        val lastComplete = lm?.findLastCompletelyVisibleItemPosition() ?: -1
        val visibleCount = if (lastComplete >= currentPageStartOffset) {
            (lastComplete - currentPageStartOffset + 1).coerceIn(1, currentSettings.quickSelectCount)
        } else {
            currentSettings.quickSelectCount
        }
        val currentPage = pageStartHistory.size
        val remaining = (total - (currentPageStartOffset + visibleCount)).coerceAtLeast(0)
        val remainingPages = if (remaining == 0) 0 else ((remaining - 1) / visibleCount) + 1
        val totalPages = currentPage + remainingPages
        val suffix = if (currentRimeState.hasMoreCandidates) "+" else ""
        pageView.text = "$currentPage/$totalPages$suffix"
        container.visibility = View.VISIBLE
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
