package com.kevinput.ime.settings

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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class KeyTestRecord(
    val action: String,
    val keyCodeName: String,
    val keyCode: Int,
    val scanCode: Int,
    val metaState: Int,
    val isAltPressed: Boolean,
    val isShiftPressed: Boolean,
    val isCtrlPressed: Boolean,
    val timestampMs: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyTesterScreen(
    latestEvent: KeyTestRecord?,
    history: List<KeyTestRecord>,
    onClearHistory: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("真机按键检测") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = onClearHistory) {
                        Text("清空")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (latestEvent == null) {
                        Text(
                            text = "请按下任意实体按键进行检测",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "页面会实时展示 keyCode 名称与数值、scanCode、metaState 以及 Alt / Shift 组合状态。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "${latestEvent.action}  ${latestEvent.keyCodeName}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "keyCode = ${latestEvent.keyCode}   |   scanCode = ${latestEvent.scanCode}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "metaState = 0x${latestEvent.metaState.toString(16)} (${latestEvent.metaState})",
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(
                                onClick = {},
                                label = { Text(if (latestEvent.isAltPressed) "Alt: ON" else "Alt: off") }
                            )
                            AssistChip(
                                onClick = {},
                                label = { Text(if (latestEvent.isShiftPressed) "Shift: ON" else "Shift: off") }
                            )
                            AssistChip(
                                onClick = {},
                                label = { Text(if (latestEvent.isCtrlPressed) "Ctrl: ON" else "Ctrl: off") }
                            )
                        }
                    }
                }
            }

            Text(
                text = "最近按键记录（${history.size}）",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(history) { item ->
                    val flags = buildList {
                        if (item.isAltPressed) add("ALT")
                        if (item.isShiftPressed) add("SHIFT")
                        if (item.isCtrlPressed) add("CTRL")
                    }.joinToString("+").ifEmpty { "-" }

                    Text(
                        text = "[${item.action}] ${item.keyCodeName}(${item.keyCode}) scan=${item.scanCode} meta=0x${item.metaState.toString(16)} [$flags]",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
