package com.example.mynotes.ui.editor

import com.example.mynotes.data.local.TextBlockJsonCodec
import com.example.mynotes.domain.model.InlineContentSegment
import com.example.mynotes.domain.model.InlineMathContentParser
import com.example.mynotes.domain.model.RichTextMathBlock
import com.example.mynotes.engine.ai.OfflineMockAiTutorClient
import com.example.mynotes.engine.ai.ProofIssueType
import com.example.mynotes.engine.ai.TutorLinePayload
import com.example.mynotes.engine.ai.TutorMode
import com.example.mynotes.engine.ai.TutorRequest
import com.example.mynotes.engine.ai.TutorResponse
import com.example.mynotes.engine.ai.TutorStepFeedback
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorFeedbackFormattingTest {

    @Test
    fun formatAsRichTextContent_producesValidInlineMathMarkupAndRoundTrips() {
        val response = TutorResponse(
            questionLatex = """\lim_{n \to \infty} \int_0^1 f_n(x)\,dx""",
            overallVerdict = "invalid",
            steps = listOf(
                TutorStepFeedback(
                    lineId = 1,
                    status = "ok",
                    explanation = "逐點收斂至 $0$。",
                ),
                TutorStepFeedback(
                    lineId = 2,
                    status = "error",
                    issueType = ProofIssueType.MISSING_HYPOTHESIS,
                    youWroteLatex = """$\lim \int f_n = \int \lim f_n$""",
                    shouldBeLatex = """\sup |f_n - f| \to 0""",
                    counterexampleLatex = """f_n(x) = n \cdot \mathbf{1}_{(0,1/n)}(x)""",
                    explanation = "漏驗均勻收斂前提。",
                ),
            ),
        )

        val formatted = TutorFeedbackFormatter.formatAsRichTextContent(
            mode = TutorMode.CHECK_PROOF,
            response = response,
        )

        assertTrue(formatted.contains("[AI 證明批改] 結論：證明有誤"))
        assertTrue(formatted.contains("""題目：$\lim_{n \to \infty} \int_0^1 f_n(x)\,dx$"""))
        assertTrue(formatted.contains("L1 ✓ 逐點收斂至 $0$。"))
        assertTrue(formatted.contains("L2 ✗ 【漏驗前提】 漏驗均勻收斂前提。"))
        // Outer $ on youWroteLatex must be stripped so we never emit $$...$$
        assertFalse(formatted.contains("$$"))
        assertTrue(formatted.contains("""原寫：$\lim \int f_n = \int \lim f_n$ → 應為：$\sup |f_n - f| \to 0$"""))
        assertTrue(formatted.contains($$"""反例：$f_n(x) = n \cdot \mathbf{1}_{(0,1/n)}(x)$"""))

        val segments = InlineMathContentParser.parseLines(formatted).flatten()
        assertTrue(segments.any { it is InlineContentSegment.Math })

        val pinned = TutorFeedbackFormatter.toPinnedRichTextMathBlock(
            id = "pin-1",
            pageId = "page-1",
            mode = TutorMode.CHECK_PROOF,
            response = response,
            x = 420f,
            y = 120f,
            width = 460f,
            height = 240f,
        )
        val encoded = TextBlockJsonCodec.encode(listOf(pinned.toTextBlock()))
        val decoded = TextBlockJsonCodec.decode(encoded, fallbackPageId = "page-1")
        assertEquals(1, decoded.size)
        assertEquals(pinned, RichTextMathBlock.fromTextBlock(decoded.first()))
    }

    @Test
    fun latexDrawableRenderer_failsSafelyWithoutThrowingOnInvalidOrBlankLatex() {
        assertNull(LatexDrawableRenderer.createDrawable(""))
        assertNull(LatexDrawableRenderer.createDrawable("   "))
        assertNull(LatexDrawableRenderer.createDrawable("""\nonexistentcommand{"""))
    }

    @Test
    fun offlineMockResponses_avoidBannedJLatexMathCommands() = runTest {
        val mock = OfflineMockAiTutorClient(simulatedDelayMs = 0L)
        val bannedPatterns = listOf(
            """\implies""",
            """\iff""",
            """\operatorname""",
            """\begin{align""",
            """\xrightarrow""",
            "tikz",
        )
        val cjkInTextRegex = Regex("""\\text\{[^}]*[\u4E00-\u9FFF]""")

        for (mode in TutorMode.entries) {
            val result = mock.requestFeedback(
                TutorRequest(
                    mode = mode,
                    imagePngBase64 = "demo",
                    lines = listOf(
                        TutorLinePayload(1, ""),
                        TutorLinePayload(2, ""),
                        TutorLinePayload(3, ""),
                    ),
                ),
            )
            assertTrue(result.isSuccess)
            val response = result.getOrThrow()
            val allLatex = buildList {
                add(response.questionLatex)
                addAll(response.recognizedLines)
                response.steps.forEach { step ->
                    step.youWroteLatex?.let(::add)
                    step.shouldBeLatex?.let(::add)
                    step.counterexampleLatex?.let(::add)
                }
            }
            for (latex in allLatex) {
                for (banned in bannedPatterns) {
                    assertFalse(
                        "Found banned JLaTeXMath command '$banned' in $mode: $latex",
                        latex.contains(banned),
                    )
                }
                assertFalse(
                    "Found CJK inside \\text{} in $mode: $latex",
                    cjkInTextRegex.containsMatchIn(latex),
                )
            }
        }
    }
}
