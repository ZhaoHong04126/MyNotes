package com.example.mynotes.engine.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import ru.noties.jlatexmath.JLatexMathDrawable
import java.util.Locale

/**
 * Renders recognized LaTeX strings directly into Android Drawables / Bitmaps via
 * `ru.noties:jlatexmath-android` without WebView overhead.
 */
object LatexDrawableRenderer {

    private val HTML_TEXTCOLOR_REGEX = Regex(
        """\\textcolor\s*\[\s*HTML\s*]\s*\{\s*#?([0-9A-Fa-f]{6})\s*\}""",
    )
    private val RGB_TEXTCOLOR_REGEX = Regex(
        """\\textcolor\s*\[\s*RGB\s*]\s*\{\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})\s*\}""",
    )
    private val BARE_HEX_TEXTCOLOR_REGEX = Regex(
        """\\textcolor\s*\{\s*#([0-9A-Fa-f]{6})\s*\}""",
    )

    /**
     * Normalizes inline LaTeX color macros so `\textcolor{#RRGGBB}{...}`,
     * `\textcolor[HTML]{RRGGBB}{...}`, and `\textcolor[RGB]{r,g,b}{...}` all parse cleanly in
     * `ru.noties:jlatexmath-android` (whose `ColorAtom.getColor` natively decodes `#RRGGBB`).
     */
    internal fun normalizeColorMacros(latex: String): String {
        if (!latex.contains("\\textcolor")) return latex
        var result = HTML_TEXTCOLOR_REGEX.replace(latex) { match ->
            "\\textcolor{#${match.groupValues[1].uppercase(Locale.US)}}"
        }
        result = RGB_TEXTCOLOR_REGEX.replace(result) { match ->
            val r = match.groupValues[1].toIntOrNull()?.coerceIn(0, 255) ?: 0
            val g = match.groupValues[2].toIntOrNull()?.coerceIn(0, 255) ?: 0
            val b = match.groupValues[3].toIntOrNull()?.coerceIn(0, 255) ?: 0
            String.format(Locale.US, "\\textcolor{#%02X%02X%02X}", r, g, b)
        }
        result = BARE_HEX_TEXTCOLOR_REGEX.replace(result) { match ->
            "\\textcolor{#${match.groupValues[1].uppercase(Locale.US)}}"
        }
        return result
    }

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
        val normalizedLatex = normalizeColorMacros(latex)
        return runCatching {
            JLatexMathDrawable.builder(normalizedLatex)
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
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        return bitmap
    }
}
