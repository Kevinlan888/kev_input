package com.kevinput.ime.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kevinput.ime.input.KeyCodes
import com.kevinput.ime.input.KeyMapConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AltKeyMapEditorScreen(
    currentOverrides: Map<Int, String>,
    onSave: (Map<Int, String>) -> Unit,
    onResetDefaults: () -> Unit,
    onBack: () -> Unit
) {
    val draftOverrides = remember(currentOverrides) {
        mutableStateMapOf<Int, String>().apply { putAll(currentOverrides) }
    }
    var editingKeyCode by remember { mutableStateOf<Int?>(null) }
    var editingText by remember { mutableStateOf("") }

    val orderedKeys = remember { KeyMapConfig.DEFAULT_ALT_MAP.keys.toList() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Alt 数字/符号映射表") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        draftOverrides.clear()
                        onResetDefaults()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("恢复默认")
                }
                Button(
                    onClick = {
                        val cleaned = draftOverrides.filter { (k, v) ->
                            v.isNotEmpty() && v != KeyMapConfig.DEFAULT_ALT_MAP[k]
                        }
                        onSave(cleaned)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("保存配置")
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            items(orderedKeys) { keyCode ->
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
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Alt + ${KeyCodes.displayLabel(keyCode)}",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (isCustomized) "默认: $defaultChar（已自定义）" else "默认映射",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isCustomized) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = effectiveChar,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                HorizontalDivider()
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    val targetKey = editingKeyCode
    if (targetKey != null) {
        AlertDialog(
            onDismissRequest = { editingKeyCode = null },
            title = { Text("编辑 Alt + ${KeyCodes.displayLabel(targetKey)}") },
            text = {
                OutlinedTextField(
                    value = editingText,
                    onValueChange = { if (it.length <= 4) editingText = it },
                    label = { Text("映射输出字符") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = editingText
                        if (trimmed.isNotEmpty()) {
                            if (trimmed == KeyMapConfig.DEFAULT_ALT_MAP[targetKey]) {
                                draftOverrides.remove(targetKey)
                            } else {
                                draftOverrides[targetKey] = trimmed
                            }
                        }
                        editingKeyCode = null
                    }
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingKeyCode = null }) {
                    Text("取消")
                }
            }
        )
    }
}
