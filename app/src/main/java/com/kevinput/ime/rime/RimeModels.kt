package com.kevinput.ime.rime

data class RimeState(
    val preedit: String = "",
    val rawInput: String = "",
    val candidates: List<String> = emptyList(),
    val commitText: String = "",
    val hasMoreCandidates: Boolean = false
)
