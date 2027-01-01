package com.kevinput.ime.symbol

data class SymbolItem(
    val keyLabel: String,
    val keyCode: Int,
    val symbol: String
)

data class SymbolPage(
    val category: String,
    val items: List<SymbolItem>
)

data class SymbolConfig(
    val columns: Int,
    val zhPages: List<SymbolPage>,
    val enPages: List<SymbolPage>
)

sealed interface SymbolPanelAction {
    data object NotHandled : SymbolPanelAction
    data object Consumed : SymbolPanelAction
    data object StateChanged : SymbolPanelAction
    data object Closed : SymbolPanelAction
    data class CommitAndClose(val symbol: String) : SymbolPanelAction
}
