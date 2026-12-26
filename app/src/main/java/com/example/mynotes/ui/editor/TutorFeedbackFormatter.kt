package com.example.mynotes.ui.editor

import com.example.mynotes.domain.model.RichTextMathBlock
import com.example.mynotes.engine.ai.TutorMode
import com.example.mynotes.engine.ai.TutorResponse
import com.example.mynotes.engine.ink.InkColorPalette

/**
 * Pure-Kotlin formatter serializing a [TutorResponse] into `$ ... $` inline mixed markup so it
 * can be pinned onto the page as a standard [RichTextMathBlock] / `TextBlock` (persisted in
 * `{pageId}.text.json` with full Undo/Redo, drag/resize, and backup support).
 */
object TutorFeedbackFormatter {

    const val DEFAULT_PINNED_FONT_SIZE_WORLD = 28f
    const val DEFAULT_PINNED_MAX_WIDTH_WORLD = 460f

    /**
     * Converts an `overallVerdict` wire string (`"valid"`, `"has_gap"`, `"invalid"`) into a
     * concise Traditional Chinese display label.
     */
    fun verdictLabelZh(verdict: String): String = when (verdict.lowercase()) {
        "valid" -> "證明完整"
        "invalid" -> "證明有誤"
        else -> "有跳步／待補強"
    }

    /**
     * Formats [response] into a readable multi-line string mixing Traditional Chinese prose and
     * `$ ... $` inline LaTeX formulas suitable for [RichTextMathBlock].
     */
    fun formatAsRichTextContent(
        mode: TutorMode,
        response: TutorResponse,
    ): String {
        val lines = mutableListOf<String>()
        lines.add("[${mode.titleZh}] 結論：${verdictLabelZh(response.overallVerdict)}")

        val cleanQuestion = stripOuterDollarDelimiters(response.questionLatex)
        if (cleanQuestion.isNotEmpty()) {
            lines.add("題目：${wrapInlineMath(cleanQuestion)}")
        }

        response.steps.forEach { step ->
            val prefixParts = mutableListOf<String>()
            if (step.lineId != null) {
                prefixParts.add("L${step.lineId}")
            }
            val symbol = when (step.status.lowercase()) {
                "ok" -> "✓"
                "error" -> "✗"
                else -> "⚠"
            }
            prefixParts.add(symbol)
            step.issueType?.let { issue ->
                prefixParts.add("【${issue.displayNameZh}】")
            }

            val explanation = step.explanation.trim()
            val header = prefixParts.joinToString(" ")
            if (explanation.isNotEmpty()) {
                lines.add("$header $explanation")
            } else {
                lines.add(header)
            }

            val cleanWrote = step.youWroteLatex?.let(::stripOuterDollarDelimiters).orEmpty()
            val cleanShould = step.shouldBeLatex?.let(::stripOuterDollarDelimiters).orEmpty()
            when {
                cleanWrote.isNotEmpty() && cleanShould.isNotEmpty() -> {
                    lines.add("  原寫：${wrapInlineMath(cleanWrote)} → 應為：${wrapInlineMath(cleanShould)}")
                }
                cleanWrote.isNotEmpty() -> {
                    lines.add("  原寫：${wrapInlineMath(cleanWrote)}")
                }
                cleanShould.isNotEmpty() -> {
                    lines.add("  應為：${wrapInlineMath(cleanShould)}")
                }
            }

            val cleanCounter = step.counterexampleLatex?.let(::stripOuterDollarDelimiters).orEmpty()
            if (cleanCounter.isNotEmpty()) {
                lines.add("  反例：${wrapInlineMath(cleanCounter)}")
            }
        }

        return lines.joinToString("\n").trim()
    }

    private fun wrapInlineMath(latex: String): String = "$" + latex + "$"

    /**
     * Convenience factory creating a pinned [RichTextMathBlock] ready for `.toTextBlock()` storage.
     */
    fun toPinnedRichTextMathBlock(
        id: String,
        pageId: String,
        mode: TutorMode,
        response: TutorResponse,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        fontSize: Float = DEFAULT_PINNED_FONT_SIZE_WORLD,
        colorArgb: Int = InkColorPalette.BLACK_ARGB,
    ): RichTextMathBlock = RichTextMathBlock(
        id = id,
        pageId = pageId,
        content = formatAsRichTextContent(mode = mode, response = response),
        x = x,
        y = y,
        width = width,
        height = height,
        fontSize = fontSize,
        colorArgb = colorArgb,
    )

    internal fun stripOuterDollarDelimiters(raw: String): String {
        var trimmed = raw.trim()
        if (trimmed.startsWith("$$") && trimmed.endsWith("$$") && trimmed.length >= 4) {
            trimmed = trimmed.substring(2, trimmed.length - 2).trim()
        } else if (trimmed.startsWith("$") && trimmed.endsWith("$") && trimmed.length >= 2) {
            trimmed = trimmed.substring(1, trimmed.length - 1).trim()
        }
        return trimmed
    }
}
