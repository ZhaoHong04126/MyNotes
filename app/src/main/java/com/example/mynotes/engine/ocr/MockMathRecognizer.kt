package com.example.mynotes.engine.ocr

import android.graphics.Bitmap

/**
 * Deterministic offline fallback used when the ONNX models are not bundled in `assets/math_ocr/`
 * or fail to initialize on the current device.
 */
class MockMathRecognizer : OnnxMathRecognizer {
    override val isModelLoaded: Boolean = false

    override suspend fun recognize(croppedBitmap: Bitmap): MathRecognitionResult {
        val aspectRatio = if (croppedBitmap.height > 0) {
            croppedBitmap.width.toFloat() / croppedBitmap.height.toFloat()
        } else {
            1f
        }
        val mockLatex = when {
            aspectRatio >= 3.0f -> """\int_{0}^{\infty} e^{-x^2}\,dx = \frac{\sqrt{\pi}}{2}"""
            aspectRatio >= 1.8f -> """x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}"""
            else -> """\sum_{i=1}^{n} i = \frac{n(n+1)}{2}"""
        }
        return MathRecognitionResult(
            latex = mockLatex,
            confidence = 0.0f,
            usedMockFallback = true,
        )
    }

    override fun close() = Unit
}
