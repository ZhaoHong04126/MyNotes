package com.example.mynotes.engine.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTutorModelsSerializationTest {

    @Test
    fun tutorRequest_roundTripsWithSnakeCaseWireNames() {
        val original = TutorRequest(
            mode = TutorMode.CHECK_PROOF,
            imagePngBase64 = "iVBORw0KGgo=",
            lines = listOf(
                TutorLinePayload(lineId = 1, localTranscript = """\int_0^1 f_n(x)\,dx"""),
                TutorLinePayload(lineId = 2, localTranscript = ""),
            ),
            pdfContext = null,
            userQuestion = "這一步可以交換極限嗎？",
        )

        val encoded = AiTutorJson.codec.encodeToString(TutorRequest.serializer(), original)
        assertTrue(encoded.contains(""""mode":"check_proof""""))
        assertTrue(encoded.contains(""""image_png_base64":"iVBORw0KGgo=""""))
        assertTrue(encoded.contains(""""line_id":1"""))
        assertTrue(encoded.contains(""""local_transcript":"""))
        assertTrue(encoded.contains(""""user_question":"這一步可以交換極限嗎？""""))

        val decoded = AiTutorJson.codec.decodeFromString(TutorRequest.serializer(), encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun tutorResponse_decodesWithUnknownKeysAndNullableFields() {
        val json = """
            {
              "question_latex": "\\lim_{n \\to \\infty} \\int_0^1 f_n(x)\\,dx",
              "overall_verdict": "invalid",
              "recognized_lines": ["L1", "L2"],
              "future_server_field": {"nested": 42},
              "steps": [
                {
                  "line_id": 1,
                  "status": "ok",
                  "explanation": "第一步正確。",
                  "unknown_step_flag": true
                },
                {
                  "line_id": null,
                  "status": "error",
                  "issue_type": "missing_hypothesis",
                  "you_wrote_latex": "\\lim \\int f_n = \\int \\lim f_n",
                  "should_be_latex": "\\sup |f_n - f| \\to 0",
                  "counterexample_latex": "f_n(x) = n \\cdot \\mathbf{1}_{(0,1/n)}(x)",
                  "explanation": "漏驗均勻收斂前提。"
                }
              ],
              "plot_expressions": []
            }
        """.trimIndent()

        val decoded = AiTutorJson.codec.decodeFromString(TutorResponse.serializer(), json)
        assertEquals("invalid", decoded.overallVerdict)
        assertEquals(2, decoded.steps.size)
        assertEquals(1, decoded.steps[0].lineId)
        assertNull(decoded.steps[0].issueType)
        assertNull(decoded.steps[0].youWroteLatex)
        assertNull(decoded.steps[1].lineId)
        assertEquals(ProofIssueType.MISSING_HYPOTHESIS, decoded.steps[1].issueType)
        assertEquals("""f_n(x) = n \cdot \mathbf{1}_{(0,1/n)}(x)""", decoded.steps[1].counterexampleLatex)
    }

    @Test
    fun allProofIssueTypesAndModes_serializeAndDeserializeCleanly() {
        for (mode in TutorMode.entries) {
            val encoded = AiTutorJson.codec.encodeToString(TutorMode.serializer(), mode)
            val decoded = AiTutorJson.codec.decodeFromString(TutorMode.serializer(), encoded)
            assertEquals(mode, decoded)
        }
        for (issue in ProofIssueType.entries) {
            val encoded = AiTutorJson.codec.encodeToString(ProofIssueType.serializer(), issue)
            val decoded = AiTutorJson.codec.decodeFromString(ProofIssueType.serializer(), encoded)
            assertEquals(issue, decoded)
        }
    }

    @Test
    fun healthResult_decodesGeminiHealthPayloadCleanly() {
        val json = """
            {
              "status": "ok",
              "provider": "gemini",
              "base_url": "https://generativelanguage.googleapis.com/v1beta/openai",
              "api_key_configured": true,
              "model_check_configured": true,
              "model_fast_configured": true,
              "extra_field": "ignored"
            }
        """.trimIndent()
        val health = AiTutorJson.codec.decodeFromString(AiTutorHealthResult.serializer(), json)
        assertEquals("gemini", health.provider)
        assertTrue(health.isFullyReady)
    }
}
