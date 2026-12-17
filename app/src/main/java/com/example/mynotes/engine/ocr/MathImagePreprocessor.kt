package com.example.mynotes.engine.ocr

import android.graphics.Bitmap

/**
 * Preprocesses a cropped stroke bitmap to match Pix2Text MFR 1.5's `DeiTImageProcessor`
 * (`preprocessor_config.json`):
 * - Composites onto an opaque white RGB background
 * - Resizes to 384 x 384
 * - Converts to NCHW Float32 tensor `[1, 3, 384, 384]`
 * - Rescales by `1 / 255` and normalizes with `mean = [0.5, 0.5, 0.5]`, `std = [0.5, 0.5, 0.5]`
 *   (mapping `[0, 255]` -> `[-1.0, 1.0]`).
 */
object MathImagePreprocessor {
    const val INPUT_WIDTH = 384
    const val INPUT_HEIGHT = 384
    const val NUM_CHANNELS = 3

    private const val RESCALE_FACTOR = 1f / 255f
    private const val MEAN = 0.5f
    private const val STD = 0.5f

    /**
     * Converts any input [Bitmap] (including transparent stroke bitmaps) into a flat NCHW
     * FloatArray of length `1 * 3 * 384 * 384` ready for Pix2Text's `encoder_model.onnx`
     * (`pixel_values`).
     *
     * Trims excess white margins, caps extreme wide/tall aspect ratios with subtle white padding
     * (preventing severe 3x vertical distortion of single-line handwritten formulas), and resamples
     * with Catmull-Rom bicubic filtering (matching `preprocessor_config.json` `resample: 3`).
     */
    fun preprocess(source: Bitmap): FloatArray {
        val srcW = source.width.coerceAtLeast(1)
        val srcH = source.height.coerceAtLeast(1)
        val pixels = IntArray(srcW * srcH)
        source.getPixels(pixels, 0, srcW, 0, 0, srcW, srcH)

        // Convert to opaque grayscale-preserved RGB over white and find tight ink bounding box
        val gray = FloatArray(srcW * srcH)
        var minX = srcW
        var minY = srcH
        var maxX = -1
        var maxY = -1
        for (y in 0 until srcH) {
            val row = y * srcW
            for (x in 0 until srcW) {
                val argb = pixels[row + x]
                val a = (argb ushr 24) and 0xFF
                var r = (argb ushr 16) and 0xFF
                var g = (argb ushr 8) and 0xFF
                var b = argb and 0xFF
                if (a < 255) {
                    val invA = 255 - a
                    r = (r * a + 255 * invA) / 255
                    g = (g * a + 255 * invA) / 255
                    b = (b * a + 255 * invA) / 255
                }
                val lum = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 255f)
                gray[row + x] = lum
                if (lum < 220f) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        val (cropX0, cropY0, cropW, cropH) = if (maxX >= minX && maxY >= minY) {
            val pad = 6
            val x0 = (minX - pad).coerceAtLeast(0)
            val y0 = (minY - pad).coerceAtLeast(0)
            val x1 = (maxX + pad).coerceAtMost(srcW - 1)
            val y1 = (maxY + pad).coerceAtMost(srcH - 1)
            intArrayOf(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
        } else {
            intArrayOf(0, 0, srcW, srcH)
        }

        // Prevent extreme aspect ratios (> 2.2:1) from severely distorting characters when stretched to 384x384
        val targetCropW = cropW.coerceAtLeast((cropH * 0.45f).toInt().coerceAtLeast(1))
        val targetCropH = cropH.coerceAtLeast((cropW / 2.2f).toInt().coerceAtLeast(1))
        val padded = FloatArray(targetCropW * targetCropH) { 255f }
        val offsetX = (targetCropW - cropW) / 2
        val offsetY = (targetCropH - cropH) / 2
        for (y in 0 until cropH) {
            System.arraycopy(
                gray,
                (cropY0 + y) * srcW + cropX0,
                padded,
                (offsetY + y) * targetCropW + offsetX,
                cropW,
            )
        }

        val resized = TexletImagePreprocessor.resampleGrayscale(
            src = padded,
            srcW = targetCropW,
            srcH = targetCropH,
            dstW = INPUT_WIDTH,
            dstH = INPUT_HEIGHT,
        )

        val planeSize = INPUT_WIDTH * INPUT_HEIGHT
        val output = FloatArray(NUM_CHANNELS * planeSize)
        val gOffset = planeSize
        val bOffset = planeSize * 2
        for (i in 0 until planeSize) {
            val norm = ((resized[i] * RESCALE_FACTOR) - MEAN) / STD
            output[i] = norm
            output[gOffset + i] = norm
            output[bOffset + i] = norm
        }
        return output
    }

    /**
     * Pure-Kotlin pixel-to-tensor conversion (unit-testable on JVM without Android Graphics).
     * Alpha-blends non-opaque pixels over white (255, 255, 255) and normalizes RGB channels
     * into planar NCHW order (`[R_plane, G_plane, B_plane]`).
     */
    fun argbPixelsToNormalizedNchw(
        argbPixels: IntArray,
        width: Int = INPUT_WIDTH,
        height: Int = INPUT_HEIGHT,
    ): FloatArray {
        val planeSize = width * height
        require(argbPixels.size == planeSize) {
            "Expected $planeSize pixels for ${width}x${height}, got ${argbPixels.size}"
        }
        val output = FloatArray(NUM_CHANNELS * planeSize)
        val gOffset = planeSize
        val bOffset = planeSize * 2

        for (i in 0 until planeSize) {
            val argb = argbPixels[i]
            val a = (argb ushr 24) and 0xFF
            var r = (argb ushr 16) and 0xFF
            var g = (argb ushr 8) and 0xFF
            var b = argb and 0xFF

            if (a < 255) {
                val invA = 255 - a
                r = (r * a + 255 * invA) / 255
                g = (g * a + 255 * invA) / 255
                b = (b * a + 255 * invA) / 255
            }

            output[i] = ((r * RESCALE_FACTOR) - MEAN) / STD
            output[gOffset + i] = ((g * RESCALE_FACTOR) - MEAN) / STD
            output[bOffset + i] = ((b * RESCALE_FACTOR) - MEAN) / STD
        }
        return output
    }
}
