package com.example.mynotes.engine.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Shared JSON serializer configured leniently for forward compatibility with the FastAPI backend.
 */
object AiTutorJson {
    val codec: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }
}

/**
 * Tutoring action requested from the proof tutor.
 */
@Serializable
enum class TutorMode(
    val shortLabelZh: String,
    val titleZh: String,
) {
    @SerialName("check_proof")
    CHECK_PROOF(shortLabelZh = "批改", titleZh = "AI 證明批改"),

    @SerialName("explain")
    EXPLAIN(shortLabelZh = "解釋", titleZh = "AI 概念解釋"),

    @SerialName("calculate")
    CALCULATE(shortLabelZh = "驗算", titleZh = "AI 逐步驗算"),

    @SerialName("graph")
    GRAPH(shortLabelZh = "繪圖", titleZh = "AI 函數繪圖"),
}

/**
 * Categorized undergraduate math proof issue types emitted by the tutor.
 */
@Serializable
enum class ProofIssueType(
    val displayNameZh: String,
) {
    @SerialName("calculation")
    CALCULATION("計算錯誤"),

    @SerialName("logic_gap")
    LOGIC_GAP("跳步"),

    @SerialName("missing_hypothesis")
    MISSING_HYPOTHESIS("漏驗前提"),

    @SerialName("quantifier_error")
    QUANTIFIER_ERROR("量詞錯誤"),

    @SerialName("symbol_misread")
    SYMBOL_MISREAD("手寫誤讀"),

    @SerialName("counterexample")
    COUNTEREXAMPLE("反例"),
}

/**
 * Per-line local OCR hint paired with its Set-of-Mark line number (`L1`, `L2`, ...).
 */
@Serializable
data class TutorLinePayload(
    @SerialName("line_id")
    val lineId: Int,
    @SerialName("local_transcript")
    val localTranscript: String = "",
)

/**
 * Multimodal request payload sent to `POST /v1/tutor/check`.
 */
@Serializable
data class TutorRequest(
    val mode: TutorMode,
    @SerialName("image_png_base64")
    val imagePngBase64: String,
    val lines: List<TutorLinePayload> = emptyList(),
    @SerialName("pdf_context")
    val pdfContext: String? = null,
    @SerialName("user_question")
    val userQuestion: String? = null,
)

/**
 * Line-anchored feedback card entry returned by the tutor.
 *
 * [status] is one of `"ok"`, `"warning"`, or `"error"`.
 */
@Serializable
data class TutorStepFeedback(
    @SerialName("line_id")
    val lineId: Int? = null,
    val status: String = "warning",
    @SerialName("issue_type")
    val issueType: ProofIssueType? = null,
    @SerialName("you_wrote_latex")
    val youWroteLatex: String? = null,
    @SerialName("should_be_latex")
    val shouldBeLatex: String? = null,
    @SerialName("counterexample_latex")
    val counterexampleLatex: String? = null,
    val explanation: String = "",
)

/**
 * Structured response from `POST /v1/tutor/check` (or [OfflineMockAiTutorClient]).
 *
 * [overallVerdict] is one of `"valid"`, `"has_gap"`, or `"invalid"`.
 */
@Serializable
data class TutorResponse(
    @SerialName("question_latex")
    val questionLatex: String = "",
    @SerialName("overall_verdict")
    val overallVerdict: String = "has_gap",
    @SerialName("recognized_lines")
    val recognizedLines: List<String> = emptyList(),
    val steps: List<TutorStepFeedback> = emptyList(),
    @SerialName("plot_expressions")
    val plotExpressions: List<String> = emptyList(),
)
