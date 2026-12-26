package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import com.example.mynotes.engine.ai.TutorResponse
import com.example.mynotes.engine.ai.TutorStepFeedback
import com.example.mynotes.engine.ocr.LatexDrawableRenderer

/**
 * Floating One UI-styled AI Proof Tutor feedback card positioned alongside the selected ink
 * region via [MathPreviewPositioning.computeCardScreenPosition].
 *
 * All LaTeX blocks degrade safely to monospace plain text whenever `LatexDrawableRenderer`
 * returns `null`, preventing crashes or empty boxes on unsupported commands.
 */
@Composable
fun TutorFeedbackCard(
    cardState: TutorCardState,
    onHighlightLine: (Int) -> Unit,
    onKeepFeedback: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val response = cardState.response
    val canKeep = !cardState.isLoading && response != null

    Surface(
        modifier = modifier
            .width(376.dp)
            .heightIn(max = 540.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header bar: Mode title + Offline Demo badge + Keep (Pin) + Close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = cardState.mode.titleZh,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    if (cardState.usedMockFallback) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isDark) Color(0xFF3E3420) else Color(0xFFFFF3CD),
                            border = BorderStroke(
                                0.75.dp,
                                if (isDark) Color(0xFF8C7233) else Color(0xFFF0C36D),
                            ),
                        ) {
                            Text(
                                text = "示範資料",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = if (isDark) Color(0xFFFFDF8A) else Color(0xFF7A5200),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1,
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (canKeep) {
                        TextButton(
                            onClick = onKeepFeedback,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "釘選",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                    if (onOpenSettings != null) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "AI 後端連線設定",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "關閉 AI 批改卡片",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            // Body
            when {
                cardState.isLoading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                        )
                        Text(
                            text = if (cardState.usedMockFallback) {
                                "正在準備離線示範批改…"
                            } else {
                                "正在標記行號並請求 AI 助教…"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                cardState.errorMessage != null && response == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = cardState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (onRetry != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(onClick = onRetry) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "重試",
                                        modifier = Modifier.padding(start = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                response != null -> {
                    TutorFeedbackBody(
                        response = response,
                        availableLineIds = cardState.linesById.keys,
                        isDark = isDark,
                        onHighlightLine = onHighlightLine,
                    )
                }
            }
        }
    }
}

@Composable
private fun TutorFeedbackBody(
    response: TutorResponse,
    availableLineIds: Set<Int>,
    isDark: Boolean,
    onHighlightLine: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Verdict badge row
        val verdictStyle = resolveVerdictStyle(response.overallVerdict, isDark)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "整體結論",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = verdictStyle.container,
                border = BorderStroke(0.75.dp, verdictStyle.border),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = verdictStyle.icon,
                        contentDescription = null,
                        tint = verdictStyle.content,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = TutorFeedbackFormatter.verdictLabelZh(response.overallVerdict),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = verdictStyle.content,
                    )
                }
            }
        }

        // QUESTION section
        if (response.questionLatex.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    0.75.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "QUESTION",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SafeLatexView(
                        latex = response.questionLatex,
                        color = MaterialTheme.colorScheme.onSurface,
                        textSizePx = 42f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Step-by-step line feedback cards
        response.steps.forEach { step ->
            TutorStepCard(
                step = step,
                canHighlight = step.lineId != null && step.lineId in availableLineIds,
                isDark = isDark,
                onHighlightLine = onHighlightLine,
            )
        }
    }
}

@Composable
private fun TutorStepCard(
    step: TutorStepFeedback,
    canHighlight: Boolean,
    isDark: Boolean,
    onHighlightLine: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val style = resolveStepStyle(step.status, isDark)
    val onSurfaceColorArgb = MaterialTheme.colorScheme.onSurface.toArgb()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = style.container,
        border = BorderStroke(1.dp, style.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            // Top row: status icon + L{id} + Issue type chip + Locate ("定位") button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = style.icon,
                        contentDescription = null,
                        tint = style.accent,
                        modifier = Modifier.size(17.dp),
                    )
                    if (step.lineId != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = style.accent.copy(alpha = if (isDark) 0.25f else 0.12f),
                        ) {
                            Text(
                                text = "L${step.lineId}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = style.accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    step.issueType?.let { issue ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.55f else 0.85f),
                            border = BorderStroke(0.6.dp, style.accent.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = issue.displayNameZh,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = style.accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                if (canHighlight && step.lineId != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.65f else 0.9f),
                        border = BorderStroke(
                            0.75.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier.clickable { onHighlightLine(step.lineId) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MyLocation,
                                contentDescription = "在頁面上定位 L${step.lineId}",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "定位",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            // YOU WROTE (red tint)
            if (!step.youWroteLatex.isNullOrBlank()) {
                LabeledLatexComparisonBox(
                    label = "YOU WROTE",
                    latex = step.youWroteLatex,
                    containerColor = if (isDark) Color(0xFF3A1F23) else Color(0xFFFDECEC),
                    borderColor = if (isDark) Color(0xFF7D3B43) else Color(0xFFF1B3B3),
                    labelColor = if (isDark) Color(0xFFFFA8B0) else Color(0xFFB71C1C),
                    textColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            // SHOULD BE (green tint)
            if (!step.shouldBeLatex.isNullOrBlank()) {
                LabeledLatexComparisonBox(
                    label = "SHOULD BE",
                    latex = step.shouldBeLatex,
                    containerColor = if (isDark) Color(0xFF1D3525) else Color(0xFFEAF7EE),
                    borderColor = if (isDark) Color(0xFF3D7350) else Color(0xFFA9DFBF),
                    labelColor = if (isDark) Color(0xFF9BE7B3) else Color(0xFF1B5E20),
                    textColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            // COUNTEREXAMPLE block (optional)
            if (!step.counterexampleLatex.isNullOrBlank()) {
                LabeledLatexComparisonBox(
                    label = "反例 COUNTEREXAMPLE",
                    latex = step.counterexampleLatex,
                    containerColor = if (isDark) Color(0xFF3A2B18) else Color(0xFFFFF4E5),
                    borderColor = if (isDark) Color(0xFF8C6432) else Color(0xFFF5C682),
                    labelColor = if (isDark) Color(0xFFFFCE85) else Color(0xFF9A4D00),
                    textColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            // Traditional Chinese explanation with inline $...$ formulas
            if (step.explanation.isNotBlank()) {
                InlineMathTextView(
                    content = step.explanation,
                    fontSizePx = with(density) { 13.5.sp.toPx() },
                    colorArgb = onSurfaceColorArgb,
                    lineHeightMultiplier = 1.38f,
                    wrapLines = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun LabeledLatexComparisonBox(
    label: String,
    latex: String,
    containerColor: Color,
    borderColor: Color,
    labelColor: Color,
    textColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(0.75.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = labelColor,
            )
            SafeLatexView(
                latex = latex,
                color = textColor,
                textSizePx = 38f,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Renders a LaTeX expression using `JLatexMathDrawable`, safely falling back to monospace text
 * whenever `LatexDrawableRenderer.createDrawable` returns `null`.
 */
@Composable
internal fun SafeLatexView(
    latex: String,
    color: Color,
    textSizePx: Float,
    modifier: Modifier = Modifier,
) {
    val cleanLatex = remember(latex) {
        TutorFeedbackFormatter.stripOuterDollarDelimiters(latex)
    }
    val colorArgb = color.toArgb()
    val bitmap = rememberSafeLatexBitmap(
        latex = cleanLatex,
        textSizePx = textSizePx,
        colorArgb = colorArgb,
    )

    if (bitmap != null) {
        val density = LocalDensity.current
        BoxWithConstraints(
            modifier = modifier,
            contentAlignment = Alignment.CenterStart,
        ) {
            val naturalWidthPx = bitmap.width.toFloat().coerceAtLeast(1f)
            val naturalHeightPx = bitmap.height.toFloat().coerceAtLeast(1f)
            val maxHeightPx = with(density) { 64.dp.toPx() }
            val heightFitScale = (maxHeightPx / naturalHeightPx).coerceAtMost(1f)
            val availableWidthPx = with(density) { maxWidth.toPx() }.takeIf { it.isFinite() && it > 0f }
            val widthFitScale = if (availableWidthPx != null) {
                (availableWidthPx / (naturalWidthPx * heightFitScale)).coerceIn(0.60f, 1f)
            } else {
                1f
            }
            val finalScale = heightFitScale * widthFitScale
            val displayWidthDp = with(density) { (naturalWidthPx * finalScale).toDp() }
            val displayHeightDp = with(density) { (naturalHeightPx * finalScale).toDp() }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                contentAlignment = Alignment.CenterStart,
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = cleanLatex,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .width(displayWidthDp)
                        .height(displayHeightDp),
                )
            }
        }
    } else {
        Text(
            text = cleanLatex,
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = color,
            ),
            modifier = modifier,
        )
    }
}

@Composable
private fun rememberSafeLatexBitmap(
    latex: String,
    textSizePx: Float,
    colorArgb: Int,
): Bitmap? {
    val bitmap = remember(latex, textSizePx, colorArgb) {
        if (latex.isBlank()) {
            null
        } else {
            val drawable = LatexDrawableRenderer.createDrawable(
                latex = latex,
                textSizePx = textSizePx,
                colorArgb = colorArgb,
                paddingPx = 4,
                backgroundColorArgb = android.graphics.Color.TRANSPARENT,
            ) ?: return@remember null
            runCatching {
                val width = drawable.intrinsicWidth.coerceAtLeast(1)
                val height = drawable.intrinsicHeight.coerceAtLeast(1)
                val bmp = createBitmap(width, height)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, width, height)
                drawable.draw(canvas)
                bmp
            }.getOrNull()
        }
    }
    DisposableEffect(bitmap) {
        onDispose {
            bitmap?.recycle()
        }
    }
    return bitmap
}

private data class TutorStatusStyle(
    val container: Color,
    val border: Color,
    val accent: Color,
    val content: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

private fun resolveStepStyle(status: String, isDark: Boolean): TutorStatusStyle =
    when (status.lowercase()) {
        "ok" -> TutorStatusStyle(
            container = if (isDark) Color(0xFF19261E) else Color(0xFFF3FAF5),
            border = if (isDark) Color(0xFF2F5E3F) else Color(0xFFC8E6C9),
            accent = if (isDark) Color(0xFF81C784) else Color(0xFF2E7D32),
            content = if (isDark) Color(0xFFA5D6A7) else Color(0xFF1B5E20),
            icon = Icons.Rounded.CheckCircle,
        )
        "error" -> TutorStatusStyle(
            container = if (isDark) Color(0xFF2B1A1D) else Color(0xFFFFF5F5),
            border = if (isDark) Color(0xFF6E353B) else Color(0xFFF5C6CB),
            accent = if (isDark) Color(0xFFEF9A9A) else Color(0xFFC62828),
            content = if (isDark) Color(0xFFFFCDD2) else Color(0xFFB71C1C),
            icon = Icons.Rounded.ErrorOutline,
        )
        else -> TutorStatusStyle(
            container = if (isDark) Color(0xFF2B2416) else Color(0xFFFFFBF0),
            border = if (isDark) Color(0xFF6B562B) else Color(0xFFF5DEB3),
            accent = if (isDark) Color(0xFFFFD54F) else Color(0xFFB26A00),
            content = if (isDark) Color(0xFFFFE082) else Color(0xFF8A5000),
            icon = Icons.Rounded.WarningAmber,
        )
    }

private fun resolveVerdictStyle(verdict: String, isDark: Boolean): TutorStatusStyle =
    when (verdict.lowercase()) {
        "valid" -> resolveStepStyle("ok", isDark)
        "invalid" -> resolveStepStyle("error", isDark)
        else -> resolveStepStyle("warning", isDark)
    }
