package com.example.mynotes.engine.ocr

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Exact UniMERNet / PP-FormulaNet / TeXlet image preprocessor (`preprocess.json`):
 * 1. Alpha-composites onto opaque white and converts to Rec.601 grayscale (`L`)
 * 2. Trims surrounding white margins (`crop_margin`: normalizes to `[0, 255]`, tight box of `< 200`)
 * 3. Aspect-ratio-preserving resize so the cropped formula fits cleanly inside `384 x 384`
 *    (longest edge = 384, zero aspect-ratio distortion!) using sharp bicubic/area resampling
 * 4. Center-pads onto a `384 x 384` canvas with `pad_fill = 0` (black)
 * 5. Normalizes into `[1, 1, 384, 384]` Float32 tensor with `mean = 0.7931`, `std = 0.1738`
 */
object TexletImagePreprocessor {
    const val INPUT_SIZE = 384
    const val IMAGE_MEAN = 0.7931f
    const val IMAGE_STD = 0.1738f
    const val PAD_FILL = 0f

    private const val INK_THRESHOLD = 200f
    private const val MAX_ASPECT_RATIO = 200f

    /**
     * Converts any Android [Bitmap] into a flat `[1, 1, 384, 384]` Float32 tensor for TeXlet's
     * `encoder.onnx` (`pixel_values`).
     */
    fun preprocess(source: Bitmap): FloatArray {
        val width = source.width.coerceAtLeast(1)
        val height = source.height.coerceAtLeast(1)
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        return preprocessArgbPixels(pixels, width, height)
    }

    /**
     * Pure-Kotlin preprocessing entry point (unit-testable on JVM without Android Graphics).
     */
    fun preprocessArgbPixels(
        argbPixels: IntArray,
        width: Int,
        height: Int,
        targetSize: Int = INPUT_SIZE,
    ): FloatArray {
        require(width > 0 && height > 0) { "Invalid image dimensions ${width}x${height}" }
        require(argbPixels.size == width * height) {
            "Expected ${width * height} pixels, got ${argbPixels.size}"
        }

        // 1. Alpha-blend onto white and convert to grayscale [0f..255f]
        val gray = FloatArray(width * height)
        var minVal = 255f
        var maxVal = 0f
        for (i in argbPixels.indices) {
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
            val lum = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 255f)
            gray[i] = lum
            if (lum < minVal) minVal = lum
            if (lum > maxVal) maxVal = lum
        }

        // 2. crop_margin: find tight bounding box of ink pixels (< 200 after min-max stretch)
        var cropX0 = 0
        var cropY0 = 0
        var cropW = width
        var cropH = height

        if (maxVal > minVal) {
            val invSpan = 255f / (maxVal - minVal)
            var minX = width
            var minY = height
            var maxX = -1
            var maxY = -1
            for (y in 0 until height) {
                val rowOffset = y * width
                for (x in 0 until width) {
                    val stretched = (gray[rowOffset + x] - minVal) * invSpan
                    if (stretched < INK_THRESHOLD) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            if (maxX >= minX && maxY >= minY) {
                val w = maxX - minX + 1
                val h = maxY - minY + 1
                val ratio = max(w, h).toFloat() / min(w, h).coerceAtLeast(1).toFloat()
                if (ratio <= MAX_ASPECT_RATIO) {
                    cropX0 = minX
                    cropY0 = minY
                    cropW = w
                    cropH = h
                }
            }
        }

        // Extract cropped grayscale buffer
        val cropped = if (cropX0 == 0 && cropY0 == 0 && cropW == width && cropH == height) {
            gray
        } else {
            FloatArray(cropW * cropH).also { out ->
                for (y in 0 until cropH) {
                    System.arraycopy(gray, (cropY0 + y) * width + cropX0, out, y * cropW, cropW)
                }
            }
        }

        // 3. Aspect-ratio-preserving fit inside targetSize x targetSize
        val scale = min(targetSize.toFloat() / cropW.toFloat(), targetSize.toFloat() / cropH.toFloat())
        val resizedW = (cropW * scale).roundToInt().coerceIn(1, targetSize)
        val resizedH = (cropH * scale).roundToInt().coerceIn(1, targetSize)
        val resized = resampleGrayscale(
            src = cropped,
            srcW = cropW,
            srcH = cropH,
            dstW = resizedW,
            dstH = resizedH,
        )

        // 4. Center-pad onto targetSize x targetSize with pad_fill = 0 (black)
        val padded = FloatArray(targetSize * targetSize) { PAD_FILL }
        val padLeft = (targetSize - resizedW) / 2
        val padTop = (targetSize - resizedH) / 2
        for (y in 0 until resizedH) {
            System.arraycopy(
                resized,
                y * resizedW,
                padded,
                (padTop + y) * targetSize + padLeft,
                resizedW,
            )
        }

        // 5. Normalize with UniMERNet / TeXlet stats: (x / 255 - mean) / std
        val inv255 = 1f / 255f
        val invStd = 1f / IMAGE_STD
        val normalized = FloatArray(targetSize * targetSize)
        for (i in padded.indices) {
            normalized[i] = (padded[i] * inv255 - IMAGE_MEAN) * invStd
        }
        return normalized
    }

    /**
     * Sharp grayscale resampling: uses area averaging when downsampling by more than 2x (preserving
     * thin ink strokes cleanly without aliasing) and Catmull-Rom bicubic otherwise.
     */
    internal fun resampleGrayscale(
        src: FloatArray,
        srcW: Int,
        srcH: Int,
        dstW: Int,
        dstH: Int,
    ): FloatArray {
        if (srcW == dstW && srcH == dstH) return src.copyOf()

        val scaleX = srcW.toFloat() / dstW.toFloat()
        val scaleY = srcH.toFloat() / dstH.toFloat()
        val dst = FloatArray(dstW * dstH)

        if (scaleX > 2.0f || scaleY > 2.0f) {
            // Box / area averaging for heavy downsampling
            for (dy in 0 until dstH) {
                val sy0 = dy * scaleY
                val sy1 = (dy + 1) * scaleY
                val iy0 = floor(sy0).toInt().coerceIn(0, srcH - 1)
                val iy1 = min(srcH - 1, floor(sy1).toInt())
                val dstRow = dy * dstW
                for (dx in 0 until dstW) {
                    val sx0 = dx * scaleX
                    val sx1 = (dx + 1) * scaleX
                    val ix0 = floor(sx0).toInt().coerceIn(0, srcW - 1)
                    val ix1 = min(srcW - 1, floor(sx1).toInt())

                    var sum = 0f
                    var weightSum = 0f
                    for (sy in iy0..iy1) {
                        val wy = (min(sy1, (sy + 1).toFloat()) - max(sy0, sy.toFloat())).coerceAtLeast(0f)
                        if (wy <= 0f) continue
                        val srcRow = sy * srcW
                        for (sx in ix0..ix1) {
                            val wx = (min(sx1, (sx + 1).toFloat()) - max(sx0, sx.toFloat())).coerceAtLeast(0f)
                            val w = wx * wy
                            if (w > 0f) {
                                sum += src[srcRow + sx] * w
                                weightSum += w
                            }
                        }
                    }
                    dst[dstRow + dx] = if (weightSum > 0f) (sum / weightSum).coerceIn(0f, 255f) else 255f
                }
            }
            return dst
        }

        // Separable Catmull-Rom bicubic resampling (PIL BICUBIC equivalent, a = -0.5)
        val tmp = FloatArray(dstW * srcH)
        for (dx in 0 until dstW) {
            val sx = (dx + 0.5f) * scaleX - 0.5f
            val ix = floor(sx).toInt()
            val fx = sx - ix
            val wx0 = cubicWeight(fx + 1f)
            val wx1 = cubicWeight(fx)
            val wx2 = cubicWeight(1f - fx)
            val wx3 = cubicWeight(2f - fx)
            val x0 = (ix - 1).coerceIn(0, srcW - 1)
            val x1 = ix.coerceIn(0, srcW - 1)
            val x2 = (ix + 1).coerceIn(0, srcW - 1)
            val x3 = (ix + 2).coerceIn(0, srcW - 1)

            for (sy in 0 until srcH) {
                val srcRow = sy * srcW
                val v = src[srcRow + x0] * wx0 +
                    src[srcRow + x1] * wx1 +
                    src[srcRow + x2] * wx2 +
                    src[srcRow + x3] * wx3
                tmp[sy * dstW + dx] = v.coerceIn(0f, 255f)
            }
        }

        for (dy in 0 until dstH) {
            val sy = (dy + 0.5f) * scaleY - 0.5f
            val iy = floor(sy).toInt()
            val fy = sy - iy
            val wy0 = cubicWeight(fy + 1f)
            val wy1 = cubicWeight(fy)
            val wy2 = cubicWeight(1f - fy)
            val wy3 = cubicWeight(2f - fy)
            val y0 = (iy - 1).coerceIn(0, srcH - 1) * dstW
            val y1 = iy.coerceIn(0, srcH - 1) * dstW
            val y2 = (iy + 1).coerceIn(0, srcH - 1) * dstW
            val y3 = (iy + 2).coerceIn(0, srcH - 1) * dstW
            val dstRow = dy * dstW

            for (dx in 0 until dstW) {
                val v = tmp[y0 + dx] * wy0 +
                    tmp[y1 + dx] * wy1 +
                    tmp[y2 + dx] * wy2 +
                    tmp[y3 + dx] * wy3
                dst[dstRow + dx] = v.coerceIn(0f, 255f)
            }
        }
        return dst
    }

    private fun cubicWeight(tRaw: Float): Float {
        val t = abs(tRaw)
        return when {
            t < 1f -> (1.5f * t - 2.5f) * t * t + 1f
            t < 2f -> ((-0.5f * t + 2.5f) * t - 4f) * t + 2f
            else -> 0f
        }
    }
}
