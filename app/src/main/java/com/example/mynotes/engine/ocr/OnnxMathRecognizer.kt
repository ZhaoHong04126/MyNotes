package com.example.mynotes.engine.ocr

import android.graphics.Bitmap

/**
 * A single ranked LaTeX recognition hypothesis returned by beam search.
 */
data class MathRecognitionCandidate(
    val latex: String,
    val confidence: Float,
)

/**
 * Result of offline handwritten math recognition.
 */
data class MathRecognitionResult(
    val latex: String,
    val confidence: Float,
    val usedMockFallback: Boolean,
    val candidates: List<MathRecognitionCandidate> = emptyList(),
)

/**
 * Offline handwritten math-to-LaTeX recognition service contract.
 * Phase 4 provides the ONNX Runtime implementation (loading from assets/) with a deterministic
 * fallback when the quantized `.onnx` model is not bundled yet.
 */
interface OnnxMathRecognizer {
    val isModelLoaded: Boolean
    suspend fun recognize(croppedBitmap: Bitmap): MathRecognitionResult
    fun close()
}
