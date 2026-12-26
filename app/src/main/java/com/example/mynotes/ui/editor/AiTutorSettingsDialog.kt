package com.example.mynotes.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mynotes.engine.ai.AiTutorHealthResult
import kotlinx.coroutines.launch

private sealed interface ConnectionCheckState {
    data object Idle : ConnectionCheckState
    data object Checking : ConnectionCheckState
    data class Success(val health: AiTutorHealthResult) : ConnectionCheckState
    data class Failure(val message: String) : ConnectionCheckState
}

/**
 * Dialog allowing users to configure the optional FastAPI proxy URL (`http://10.0.2.2:8000` for
 * Android emulator, LAN IP or HTTPS URL for a physical tablet, or blank for offline demo mode)
 * and probe `GET /health` live without restarting the app.
 */
@Composable
fun AiTutorSettingsDialog(
    initialBaseUrl: String,
    onTestConnection: suspend (String) -> Result<AiTutorHealthResult>,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val urlState = rememberTextFieldState(initialText = initialBaseUrl)
    val scope = rememberCoroutineScope()
    var checkState by remember { mutableStateOf<ConnectionCheckState>(ConnectionCheckState.Idle) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val currentText = urlState.text.toString().trim()
    val isValidForSave = currentText.isEmpty() ||
        currentText.startsWith("http://") ||
        currentText.startsWith("https://")

    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "AI 助教後端設定",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "輸入本機或自架 FastAPI 代理網址；留空則使用離線示範資料（App 內不儲存任何 API Key）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (validationError != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            state = urlState,
                            inputTransformation = InputTransformation {
                                val text = asCharSequence()
                                for (i in text.length - 1 downTo 0) {
                                    val ch = text[i]
                                    if (ch == '\n' || ch == '\r' || ch == ' ') {
                                        replace(i, i + 1, "")
                                    }
                                }
                            },
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            decorator = { innerTextField ->
                                if (urlState.text.isEmpty()) {
                                    Text(
                                        text = "http://10.0.2.2:8000",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        ),
                                    )
                                }
                                innerTextField()
                            },
                        )
                    }
                }

                // Quick-fill preset chips
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PresetUrlChip(
                        label = "模擬器 (10.0.2.2:8000)",
                        onClick = {
                            urlState.setTextAndPlaceCursorAtEnd("http://10.0.2.2:8000")
                            validationError = null
                            checkState = ConnectionCheckState.Idle
                        },
                    )
                    PresetUrlChip(
                        label = "離線示範（留空）",
                        onClick = {
                            urlState.setTextAndPlaceCursorAtEnd("")
                            validationError = null
                            checkState = ConnectionCheckState.Idle
                        },
                    )
                }

                if (validationError != null) {
                    Text(
                        text = validationError.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                // Live /health test row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (currentText.isEmpty()) "目前將使用：離線示範模式" else "點擊可驗證 /health",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        enabled = currentText.isNotEmpty() && checkState !is ConnectionCheckState.Checking,
                        onClick = {
                            validationError = null
                            checkState = ConnectionCheckState.Checking
                            scope.launch {
                                val result = onTestConnection(currentText)
                                checkState = result.fold(
                                    onSuccess = { ConnectionCheckState.Success(it) },
                                    onFailure = {
                                        ConnectionCheckState.Failure(it.message ?: "連線測試失敗")
                                    },
                                )
                            }
                        },
                    ) {
                        if (checkState is ConnectionCheckState.Checking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = "測試中…",
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        } else {
                            Text("測試連線")
                        }
                    }
                }

                when (val state = checkState) {
                    is ConnectionCheckState.Success -> {
                        val ready = state.health.isFullyReady
                        val container = when {
                            ready && isDark -> Color(0xFF1D3525)
                            ready -> Color(0xFFEAF7EE)
                            isDark -> Color(0xFF3A2B18)
                            else -> Color(0xFFFFF4E5)
                        }
                        val accent = when {
                            ready && isDark -> Color(0xFF81C784)
                            ready -> Color(0xFF2E7D32)
                            isDark -> Color(0xFFFFD54F)
                            else -> Color(0xFF9A4D00)
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = container,
                            border = BorderStroke(0.75.dp, accent.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (ready) {
                                        "連線成功：${state.health.provider}，金鑰與模型皆已就緒。"
                                    } else {
                                        "已連上後端（${state.health.provider}），但金鑰或模型尚未設定完成。"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                )
                            }
                        }
                    }

                    is ConnectionCheckState.Failure -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isDark) Color(0xFF3A1F23) else Color(0xFFFDECEC),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    else -> Unit
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (!isValidForSave) {
                        validationError = "網址必須以 http:// 或 https:// 開頭，或留空以使用離線示範模式。"
                        return@TextButton
                    }
                    onSave(currentText.trimEnd('/'))
                },
            ) {
                Text("儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun PresetUrlChip(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
        )
    }
}
