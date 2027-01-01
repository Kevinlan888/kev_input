package com.kevinput.ime.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kevinput.ime.input.KeyCodes
import com.kevinput.ime.input.KeyMapConfig

@Composable
fun AltKeyMapEditorScreen(
    currentOverrides: Map<Int, String>,
    onSave: (Map<Int, String>) -> Unit,
    onResetDefaults: () -> Unit,
    onBack: () -> Unit
) {
    val p = LocalKevPalette.current
    val draftOverrides = remember(currentOverrides) {
        mutableStateMapOf<Int, String>().apply { putAll(currentOverrides) }
    }
    var editingKeyCode by remember { mutableStateOf<Int?>(null) }
    var editingText by remember { mutableStateOf("") }
    val orderedKeys = remember { KeyMapConfig.DEFAULT_ALT_MAP.keys.toList() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
    ) {
        SettingsTopBar(title = "Alt 映射表", onBack = onBack)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.surface)
                        .border(1.dp, p.border, RoundedCornerShape(14.dp))
                ) {
                    Column {
                        orderedKeys.forEachIndexed { index, keyCode ->
                            val defaultChar = KeyMapConfig.DEFAULT_ALT_MAP[keyCode].orEmpty()
                            val effectiveChar = draftOverrides[keyCode] ?: defaultChar
                            val isCustomized = draftOverrides.containsKey(keyCode) && effectiveChar != defaultChar

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        editingKeyCode = keyCode
                                        editingText = effectiveChar
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    KeycapChip("Alt")
                                    Text(" + ", color = p.textMuted, fontSize = 12.sp)
                                    KeycapChip(KeyCodes.displayLabel(keyCode))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = if (isCustomized) "默认: $defaultChar" else "默认",
                                        color = if (isCustomized) p.accentText else p.textMuted,
                                        fontSize = 11.5.sp
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(p.accentSoft)
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = effectiveChar,
                                        color = p.accentText,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (index < orderedKeys.lastIndex) {
                                SettingsCardDivider()
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(12.dp)) }
        }

        SettingsCardDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.surface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KevGhostButton(
                text = "恢复默认",
                modifier = Modifier.weight(1f),
                onClick = {
                    draftOverrides.clear()
                    onResetDefaults()
                }
            )
            KevPrimaryButton(
                text = "保存",
                modifier = Modifier.weight(1f),
                onClick = {
                    val cleaned = draftOverrides.filter { (k, v) ->
                        v.isNotEmpty() && v != KeyMapConfig.DEFAULT_ALT_MAP[k]
                    }
                    onSave(cleaned)
                }
            )
        }
    }

    val targetKey = editingKeyCode
    if (targetKey != null) {
        AlertDialog(
            onDismissRequest = { editingKeyCode = null },
            containerColor = p.surface,
            titleContentColor = p.text,
            textContentColor = p.text,
            title = { Text("编辑 Alt + ${KeyCodes.displayLabel(targetKey)}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = editingText,
                    onValueChange = { if (it.length <= 4) editingText = it },
                    label = { Text("输入映射字符") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (editingText.isNotEmpty()) {
                            if (editingText == KeyMapConfig.DEFAULT_ALT_MAP[targetKey]) {
                                draftOverrides.remove(targetKey)
                            } else {
                                draftOverrides[targetKey] = editingText
                            }
                        }
                        editingKeyCode = null
                    }
                ) {
                    Text("确定", color = p.accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingKeyCode = null }) {
                    Text("取消", color = p.textMuted)
                }
            }
        )
    }
}

@Composable
private fun KeycapChip(label: String) {
    val p = LocalKevPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(p.keycapBg)
            .border(1.dp, p.keycapBorder, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = p.text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
