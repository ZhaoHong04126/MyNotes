package com.example.mynotes.engine.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import ru.noties.jlatexmath.JLatexMathDrawable

/**
 * Renders recognized LaTeX strings directly into Android Drawables / Bitmaps via
 * `ru.noties:jlatexmath-android` without WebView overhead.
 */
object LatexDrawableRenderer {
    /**
     * Builds a [JLatexMathDrawable] for the given LaTeX string, returning null if parsing fails.
     */
    fun createDrawable(
        latex: String,
        textSizePx: Float = 48f,
        colorArgb: Int = 0xFF1C1F26.toInt(),
        paddingPx: Int = 8,
        backgroundColorArgb: Int = Color.TRANSPARENT,
    ): JLatexMathDrawable? {
        if (latex.isBlank()) return null
        return runCatching {
            JLatexMathDrawable.builder(latex)
                .textSize(textSizePx)
                .color(colorArgb)
                .padding(paddingPx)
                .background(backgroundColorArgb)
                .align(JLatexMathDrawable.ALIGN_CENTER)
                .build()
        }.getOrNull()
    }

    /**
     * Renders a LaTeX expression onto an ARGB_8888 [Bitmap] suitable for Jetpack Compose
     * `Image`/`Canvas` overlays or flattened PDF export.
     */
    fun renderToBitmap(
        latex: String,
        textSizePx: Float = 48f,
        colorArgb: Int = 0xFF1C1F26.toInt(),
        paddingPx: Int = 8,
        backgroundColorArgb: Int = Color.TRANSPARENT,
    ): Bitmap? {
        val drawable = createDrawable(
            latex = latex,
            textSizePx = textSizePx,
            colorArgb = colorArgb,
            paddingPx = paddingPx,
            backgroundColorArgb = backgroundColorArgb,
        ) ?: return null

        val width = drawable.intrinsicWidth.coerceAtLeast(1)
        val height = drawable.intrinsicHeight.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        return bitmap
    }
}
