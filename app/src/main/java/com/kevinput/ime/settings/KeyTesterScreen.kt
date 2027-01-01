package com.kevinput.ime.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

@Composable
fun KeyTesterScreen(
    latestEvent: KeyTestRecord?,
    history: List<KeyTestRecord>,
    onClearHistory: () -> Unit,
    onBack: () -> Unit
) {
    val p = LocalKevPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
    ) {
        SettingsTopBar(
            title = "按键检测",
            onBack = onBack,
            trailing = { TopPillButton("清空", onClick = onClearHistory) }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Cyan-bordered hero card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.surface)
                    .border(1.dp, p.accent, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (latestEvent == null) {
                    Text(
                        text = "按下任意实体按键开始检测",
                        color = p.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "实时显示 keyCode / scanCode / metaState 与修饰键状态",
                        color = p.textMuted,
                        fontSize = 11.5.sp
                    )
                } else {
                    Text(
                        text = "${latestEvent.action}  ${latestEvent.keyCodeName}",
                        color = p.accentText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "keyCode=${latestEvent.keyCode}  scan=${latestEvent.scanCode}  meta=0x${latestEvent.metaState.toString(16)}",
                        color = p.text,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModifierTag("Alt", latestEvent.isAltPressed)
                        ModifierTag("Shift", latestEvent.isShiftPressed)
                        ModifierTag("Ctrl", latestEvent.isCtrlPressed)
                    }
                }
            }

            SettingsCard(modifier = Modifier.weight(1f)) {
                if (history.isEmpty()) {
                    Box(modifier = Modifier.padding(14.dp)) {
                        Text("暂无按键记录", color = p.textMuted, fontSize = 12.sp)
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(history) { idx, item ->
                            val flags = buildList {
                                if (item.isAltPressed) add("ALT")
                                if (item.isShiftPressed) add("SHIFT")
                                if (item.isCtrlPressed) add("CTRL")
                            }.joinToString("+").ifEmpty { "-" }

                            Text(
                                text = "[${item.action}] ${item.keyCodeName}(${item.keyCode}) scan=${item.scanCode} [$flags]",
                                color = p.text,
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                            if (idx < history.lastIndex) {
                                SettingsCardDivider()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModifierTag(name: String, active: Boolean) {
    val p = LocalKevPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) p.accentSoft else p.surfaceElevated)
            .border(1.dp, if (active) p.accent else p.border, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = if (active) "$name: ON" else "$name: off",
            color = if (active) p.accentText else p.textMuted,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
