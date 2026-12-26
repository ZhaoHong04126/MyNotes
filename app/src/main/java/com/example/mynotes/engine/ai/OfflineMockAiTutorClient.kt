package com.example.mynotes.engine.ai

import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * Deterministic offline demo client mirroring `MockMathRecognizer`.
 *
 * Used automatically whenever no FastAPI backend URL is configured, allowing full UI testing of
 * `ok` / `warning` / `error` badges, `MISSING_HYPOTHESIS` + counterexample cards, `Show on page`
 * line highlighting, and `Keep` offline pinning without network access or API keys.
 *
 * All LaTeX strings strictly conform to `JLaTeXMath 0.2.0` (no `\implies`, `\iff`, `\operatorname`,
 * `\begin{align*}`, `\xrightarrow`, `tikz`, or CJK characters inside `\text{...}`).
 */
class OfflineMockAiTutorClient(
    private val simulatedDelayMs: Long = 350L,
) : AiTutorClient {

    override val isOfflineDemo: Boolean = true

    override suspend fun requestFeedback(request: TutorRequest): Result<TutorResponse> {
        if (simulatedDelayMs > 0L) {
            delay(simulatedDelayMs.milliseconds)
        }
        val availableIds = request.lines.map { it.lineId }.distinct().sorted()
        fun lineAt(index: Int): Int? = availableIds.getOrNull(index)
            ?: availableIds.lastOrNull()?.takeIf { index < 3 }

        val response = when (request.mode) {
            TutorMode.CHECK_PROOF -> buildCheckProofDemo(::lineAt)
            TutorMode.EXPLAIN -> buildExplainDemo(::lineAt)
            TutorMode.CALCULATE -> buildCalculateDemo(::lineAt)
            TutorMode.GRAPH -> buildGraphDemo(::lineAt)
        }
        return Result.success(response)
    }

    private fun buildCheckProofDemo(lineAt: (Int) -> Int?): TutorResponse = TutorResponse(
        questionLatex = """\lim_{n \to \infty} \int_{0}^{1} f_n(x)\,dx = \int_{0}^{1} \lim_{n \to \infty} f_n(x)\,dx""",
        overallVerdict = "invalid",
        recognizedLines = listOf(
            """f_n(x) \to 0 \text{ on } (0,1)""",
            """\lim_{n \to \infty} \int_{0}^{1} f_n(x)\,dx = \int_{0}^{1} \lim_{n \to \infty} f_n(x)\,dx""",
            """\int_{0}^{1} 0\,dx = 0""",
        ),
        steps = listOf(
            TutorStepFeedback(
                lineId = lineAt(0),
                status = "ok",
                explanation = $$"""逐點收斂觀察正確：對每個固定的 $x \in (0,1)$，當 $n > 1/x$ 時有 $f_n(x) = 0$，因此 $\lim_{n \to \infty} f_n(x) = 0$。""",
            ),
            TutorStepFeedback(
                lineId = lineAt(1),
                status = "error",
                issueType = ProofIssueType.MISSING_HYPOTHESIS,
                youWroteLatex = """\lim_{n \to \infty} \int_{0}^{1} f_n(x)\,dx = \int_{0}^{1} \lim_{n \to \infty} f_n(x)\,dx""",
                shouldBeLatex = """\sup_{x \in (0,1)} |f_n(x) - f(x)| \to 0 \;\Rightarrow\; \lim_{n \to \infty} \int_{0}^{1} f_n = \int_{0}^{1} f""",
                counterexampleLatex = """f_n(x) = n \cdot \mathbf{1}_{(0, 1/n)}(x), \quad \int_{0}^{1} f_n(x)\,dx = 1 \neq 0""",
                explanation = $$"""這裡直接交換極限與積分，但漏驗定理前提：僅有逐點收斂不足以交換，需驗證均勻收斂（黎曼積分）或控制收斂定理的可積主控函數 $g \in L^1(0,1)$。右側反例滿足逐點收斂到 $0$，但積分恆為 $1$。""",
            ),
            TutorStepFeedback(
                lineId = lineAt(2),
                status = "warning",
                issueType = ProofIssueType.LOGIC_GAP,
                youWroteLatex = """\int_{0}^{1} 0\,dx = 0""",
                shouldBeLatex = """|f_n(x)| \le g(x) \in L^1(0,1) \;\Rightarrow\; \lim_{n \to \infty} \int_{0}^{1} f_n(x)\,dx = 0""",
                explanation = $$"""等式 $\int_{0}^{1} 0\,dx = 0$ 本身成立，但在補齊均勻收斂或控制條件（如 $|f_n(x)| \le M$）之前，不能推出原積分極限等於 $0$。""",
            ),
        ),
    )

    private fun buildExplainDemo(lineAt: (Int) -> Int?): TutorResponse = TutorResponse(
        questionLatex = """\forall \varepsilon > 0,\; \exists N \in \mathbb{N},\; \forall n \ge N,\; \forall x \in E:\; |f_n(x) - f(x)| < \varepsilon""",
        overallVerdict = "has_gap",
        recognizedLines = listOf(
            """\forall x \in E,\; \forall \varepsilon > 0,\; \exists N:\; |f_n(x)-f(x)| < \varepsilon""",
        ),
        steps = listOf(
            TutorStepFeedback(
                lineId = lineAt(0),
                status = "warning",
                issueType = ProofIssueType.QUANTIFIER_ERROR,
                youWroteLatex = """\forall x \in E,\; \forall \varepsilon > 0,\; \exists N:\; |f_n(x) - f(x)| < \varepsilon""",
                shouldBeLatex = """\forall \varepsilon > 0,\; \exists N,\; \forall n \ge N,\; \forall x \in E:\; |f_n(x) - f(x)| < \varepsilon""",
                explanation = $$"""關鍵差異在量詞順序：逐點收斂的 $N$ 可以依賴 $x$；均勻收斂要求存在同一個 $N(\varepsilon)$ 對所有 $x \in E$ 同時成立。建議在草稿旁標註依賴關係 $N = N(\varepsilon)$ vs $N = N(\varepsilon, x)$。""",
            ),
            TutorStepFeedback(
                lineId = lineAt(1),
                status = "ok",
                explanation = $$"""幾何直觀：均勻收斂代表當 $n \ge N$ 時，整條函數圖形 $y = f_n(x)$ 都落入以 $y = f(x)$ 為中心、上下寬度為 $\varepsilon$ 的管狀帶內。""",
            ),
        ),
    )

    private fun buildCalculateDemo(lineAt: (Int) -> Int?): TutorResponse = TutorResponse(
        questionLatex = """\int_{0}^{1} n \cdot \mathbf{1}_{(0, 1/n)}(x)\,dx""",
        overallVerdict = "valid",
        recognizedLines = listOf(
            """\int_{0}^{1/n} n\,dx = n \cdot \frac{1}{n} = 1""",
        ),
        steps = listOf(
            TutorStepFeedback(
                lineId = lineAt(0),
                status = "ok",
                youWroteLatex = """\int_{0}^{1} n \cdot \mathbf{1}_{(0, 1/n)}(x)\,dx""",
                shouldBeLatex = """\int_{0}^{1/n} n\,dx = \left[ nx \right]_{0}^{1/n} = 1""",
                explanation = $$"""驗算正確：指示函數 $\mathbf{1}_{(0,1/n)}(x)$ 將積分區間縮為 $(0, 1/n)$，面積為底 $1/n$ 乘高 $n$，因此對所有 $n \ge 1$ 皆有 $\int_{0}^{1} f_n(x)\,dx = 1$。""",
            ),
            TutorStepFeedback(
                lineId = lineAt(1),
                status = "ok",
                explanation = $$"""對照逐點極限：$\lim_{n \to \infty} f_n(x) = 0$ 對所有 $x \in (0,1)$ 成立，故兩側分別為 $1$ 與 $0$，確認不可交換極限與積分。""",
            ),
        ),
    )

    private fun buildGraphDemo(lineAt: (Int) -> Int?): TutorResponse = TutorResponse(
        questionLatex = """f_n(x) = n \cdot \mathbf{1}_{(0, 1/n)}(x)""",
        overallVerdict = "has_gap",
        recognizedLines = listOf("""f_n(x) = n \cdot \mathbf{1}_{(0, 1/n)}(x)"""),
        steps = listOf(
            TutorStepFeedback(
                lineId = lineAt(0),
                status = "ok",
                explanation = $$"""函數繪圖功能將於後續版本開放；本階段已確認可觀察 $n=2, 4, 8$ 時尖峰變窄變高但面積維持 $1$。""",
            ),
        ),
        plotExpressions = listOf("2*(0<x<0.5)", "4*(0<x<0.25)", "8*(0<x<0.125)"),
    )
}
