package com.example.mynotes.engine.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect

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
     * FloatArray of length `1 * 3 * 384 * 384` ready for `encoder_model.onnx` (`pixel_values`).
     */
    fun preprocess(source: Bitmap): FloatArray {
        val targetBitmap = Bitmap.createBitmap(INPUT_WIDTH, INPUT_HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(targetBitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            val srcRect = Rect(0, 0, source.width, source.height)
            val dstRect = Rect(0, 0, INPUT_WIDTH, INPUT_HEIGHT)
            canvas.drawBitmap(source, srcRect, dstRect, paint)

            val pixels = IntArray(INPUT_WIDTH * INPUT_HEIGHT)
            targetBitmap.getPixels(pixels, 0, INPUT_WIDTH, 0, 0, INPUT_WIDTH, INPUT_HEIGHT)
            return argbPixelsToNormalizedNchw(pixels, INPUT_WIDTH, INPUT_HEIGHT)
        } finally {
            targetBitmap.recycle()
        }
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
