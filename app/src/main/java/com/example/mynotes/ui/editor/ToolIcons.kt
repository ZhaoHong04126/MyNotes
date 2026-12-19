package com.example.mynotes.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.mynotes.engine.ink.PenStyle

private const val ICON_VIEWPORT = 24f
private const val BASE_STROKE_UNITS = 1.8f

/**
 * Custom stationery vector icons for the editor writing toolbar.
 *
 * All icons share a `24×24` virtual viewport, a consistent `1.8.dp` stroke weight at `24.dp`,
 * and rounded caps/joins so Pen, Highlighter, Eraser, and Lasso sit harmoniously side-by-side.
 */

/**
 * Dynamic Pen toolbar icon reflecting the active [PenStyle]:
 * - [PenStyle.FOUNTAIN]: Diagonal fountain pen nib with center slit and breather hole.
 * - [PenStyle.CALLIGRAPHY]: Broad chisel-tip calligraphic nib angled at 45°.
 * - [PenStyle.BALLPOINT]: Sleek ballpoint pen barrel with fine tip cone and clip.
 * - [PenStyle.PENCIL]: Sharpened wooden pencil silhouette with tip lead line and ferrule.
 * - [PenStyle.BRUSH]: Tapered calligraphy brush hair tip with ferrule and slim handle.
 */
@Composable
fun PenToolIcon(
    style: PenStyle,
    tint: Color,
    contentDescription: String? = null,
    modifier: Modifier = Modifier.size(24.dp),
) {
    ToolIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
    ) { u, stroke ->
        when (style) {
            PenStyle.FOUNTAIN -> drawFountainPenIcon(u, tint, stroke)
            PenStyle.CALLIGRAPHY -> drawCalligraphyPenIcon(u, tint, stroke)
            PenStyle.BALLPOINT -> drawBallpointPenIcon(u, tint, stroke)
            PenStyle.PENCIL -> drawPencilIcon(u, tint, stroke)
            PenStyle.BRUSH -> drawBrushPenIcon(u, tint, stroke)
        }
    }
}

/**
 * Bold slanted chisel-tip highlighter marker icon with a clear flat tip edge,
 * visually distinct from the Pen icons.
 */
@Composable
fun HighlighterToolIcon(
    tint: Color,
    contentDescription: String? = null,
    modifier: Modifier = Modifier.size(24.dp),
) {
    ToolIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
    ) { u, stroke ->
        drawHighlighterIcon(u, tint, stroke)
    }
}

/**
 * Classic angled rectangular two-tone rubber eraser resting on a crisp bottom wipe line.
 */
@Composable
fun EraserToolIcon(
    tint: Color,
    contentDescription: String? = null,
    modifier: Modifier = Modifier.size(24.dp),
) {
    ToolIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
    ) { u, stroke ->
        drawEraserIcon(u, tint, stroke)
    }
}

/**
 * Dashed rounded lasso selection loop with a small knot and dotted tail.
 */
@Composable
fun LassoToolIcon(
    tint: Color,
    contentDescription: String? = null,
    modifier: Modifier = Modifier.size(24.dp),
) {
    ToolIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
    ) { u, stroke ->
        drawLassoIcon(u, tint, stroke)
    }
}

/**
 * Clean geometric Shape recognition icon combining a crisp circle (upper-left) and
 * triangle (lower-right) at consistent `1.8.dp` stroke weight and rounded joins.
 */
@Composable
fun ShapeToolIcon(
    tint: Color,
    contentDescription: String? = null,
    modifier: Modifier = Modifier.size(24.dp),
) {
    ToolIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
    ) { u, stroke ->
        drawShapeIcon(u, tint, stroke)
    }
}

/**
 * Clean stationery serif/sans Text ("T") tool icon matching the 24x24 toolbar stroke style.
 */
@Composable
fun TextToolIcon(
    tint: Color,
    contentDescription: String? = null,
    modifier: Modifier = Modifier.size(24.dp),
) {
    ToolIconCanvas(
        contentDescription = contentDescription,
        modifier = modifier,
    ) { u, stroke ->
        drawTextIcon(u, tint, stroke)
    }
}

@Composable
private fun ToolIconCanvas(
    contentDescription: String?,
    modifier: Modifier,
    onDraw: DrawScope.(u: Float, stroke: Stroke) -> Unit,
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        Modifier
    }

    Canvas(modifier = modifier.then(semanticsModifier)) {
        val u = size.minDimension / ICON_VIEWPORT
        if (u <= 0f) return@Canvas
        val stroke = Stroke(
            width = BASE_STROKE_UNITS * u,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        onDraw(u, stroke)
    }
}

// ---------------------------------------------------------------------------
// 1. Pen Style Icons
// ---------------------------------------------------------------------------

private fun DrawScope.drawFountainPenIcon(
    u: Float,
    tint: Color,
    stroke: Stroke,
) {
    // Diagonal split fountain pen nib (symmetric around x + y = 24)
    val nibPath = Path().apply {
        moveTo(3.2f * u, 20.8f * u)
        lineTo(6.2f * u, 11.4f * u)
        lineTo(11.4f * u, 7.6f * u)
        lineTo(16.4f * u, 12.6f * u)
        lineTo(12.6f * u, 17.8f * u)
        close()
    }
    drawPath(path = nibPath, color = tint, style = stroke)

    // Collar / grip band at the rear of the nib
    val collarPath = Path().apply {
        moveTo(11.4f * u, 7.6f * u)
        lineTo(14.8f * u, 4.2f * u)
        lineTo(19.8f * u, 9.2f * u)
        lineTo(16.4f * u, 12.6f * u)
        close()
    }
    drawPath(path = collarPath, color = tint.copy(alpha = 0.16f))
    drawPath(path = collarPath, color = tint, style = stroke)

    // Center ink slit from nib tip to breather hole
    drawLine(
        color = tint,
        start = Offset(3.8f * u, 20.2f * u),
        end = Offset(9.6f * u, 14.4f * u),
        strokeWidth = 1.45f * u,
        cap = StrokeCap.Round,
    )

    // Breather hole
    drawCircle(
        color = tint,
        radius = 1.45f * u,
        center = Offset(10.4f * u, 13.6f * u),
    )
}

private fun DrawScope.drawCalligraphyPenIcon(
    u: Float,
    tint: Color,
    stroke: Stroke,
) {
    // Broad chisel-tip calligraphy nib angled at 45° with a wide horizontal flat writing edge
    val nibBlade = Path().apply {
        moveTo(3.0f * u, 19.2f * u)
        lineTo(8.8f * u, 19.2f * u)
        lineTo(14.6f * u, 13.4f * u)
        lineTo(11.0f * u, 9.8f * u)
        close()
    }
    drawPath(path = nibBlade, color = tint, style = stroke)

    // Subtle shaded chisel bevel along the flat writing edge
    val tipBevel = Path().apply {
        moveTo(3.0f * u, 19.2f * u)
        lineTo(8.8f * u, 19.2f * u)
        lineTo(10.3f * u, 17.7f * u)
        lineTo(4.3f * u, 17.7f * u)
        close()
    }
    drawPath(path = tipBevel, color = tint.copy(alpha = 0.22f))

    // Bold flat chisel tip edge highlight
    drawLine(
        color = tint,
        start = Offset(3.0f * u, 19.2f * u),
        end = Offset(8.8f * u, 19.2f * u),
        strokeWidth = 2.3f * u,
        cap = StrokeCap.Round,
    )

    // Center calligraphic ink feed channel along the broad nib
    drawLine(
        color = tint,
        start = Offset(7.2f * u, 16.4f * u),
        end = Offset(10.8f * u, 12.8f * u),
        strokeWidth = 1.35f * u,
        cap = StrokeCap.Round,
    )

    // Slim pen holder shaft extending from the nib collar
    val holderPath = Path().apply {
        moveTo(11.6f * u, 10.4f * u)
        lineTo(17.4f * u, 4.6f * u)
        cubicTo(18.6f * u, 3.4f * u, 21.0f * u, 5.8f * u, 19.8f * u, 7.0f * u)
        lineTo(14.0f * u, 12.8f * u)
    }
    drawPath(path = holderPath, color = tint, style = stroke)
}

private fun DrawScope.drawBallpointPenIcon(
    u: Float,
    tint: Color,
    stroke: Stroke,
) {
    // Sleek slim cylindrical barrel angled at 45° with tapered metal tip cone
    val penPath = Path().apply {
        moveTo(3.4f * u, 20.6f * u)
        lineTo(6.8f * u, 14.4f * u)
        lineTo(16.0f * u, 5.2f * u)
        quadraticTo(17.4f * u, 3.8f * u, 18.8f * u, 5.2f * u)
        quadraticTo(20.2f * u, 6.6f * u, 18.8f * u, 8.0f * u)
        lineTo(9.6f * u, 17.2f * u)
        close()
    }
    drawPath(path = penPath, color = tint, style = stroke)

    // Seam separating the metal tip cone from the barrel
    drawLine(
        color = tint,
        start = Offset(6.8f * u, 14.4f * u),
        end = Offset(9.6f * u, 17.2f * u),
        strokeWidth = 1.5f * u,
        cap = StrokeCap.Round,
    )

    // Crisp ballpoint tip dot
    drawCircle(
        color = tint,
        radius = 1.05f * u,
        center = Offset(3.4f * u, 20.6f * u),
    )

    // Sleek pocket clip along upper-left barrel
    val clipPath = Path().apply {
        moveTo(15.2f * u, 6.0f * u)
        lineTo(13.8f * u, 4.6f * u)
        lineTo(9.8f * u, 8.6f * u)
    }
    drawPath(
        path = clipPath,
        color = tint,
        style = Stroke(
            width = 1.5f * u,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        ),
    )
}

private fun DrawScope.drawPencilIcon(
    u: Float,
    tint: Color,
    stroke: Stroke,
) {
    // Classic sharpened wooden pencil silhouette
    val bodyPath = Path().apply {
        moveTo(3.4f * u, 20.6f * u)
        lineTo(6.8f * u, 13.6f * u)
        lineTo(15.6f * u, 4.8f * u)
        quadraticTo(16.8f * u, 3.6f * u, 18.0f * u, 4.8f * u)
        lineTo(19.2f * u, 6.0f * u)
        quadraticTo(20.4f * u, 7.2f * u, 19.2f * u, 8.4f * u)
        lineTo(10.4f * u, 17.2f * u)
        close()
    }
    drawPath(path = bodyPath, color = tint, style = stroke)

    // Filled graphite lead tip
    val leadPath = Path().apply {
        moveTo(3.4f * u, 20.6f * u)
        lineTo(4.8f * u, 17.7f * u)
        lineTo(6.3f * u, 19.2f * u)
        close()
    }
    drawPath(path = leadPath, color = tint)

    // Collar separating sharpened wood cone from painted body
    drawLine(
        color = tint,
        start = Offset(6.8f * u, 13.6f * u),
        end = Offset(10.4f * u, 17.2f * u),
        strokeWidth = 1.5f * u,
        cap = StrokeCap.Round,
    )

    // Eraser ferrule band near top end
    drawLine(
        color = tint,
        start = Offset(13.6f * u, 6.8f * u),
        end = Offset(17.2f * u, 10.4f * u),
        strokeWidth = 1.5f * u,
        cap = StrokeCap.Round,
    )

    // Subtle wooden barrel facet ridge
    drawLine(
        color = tint.copy(alpha = 0.55f),
        start = Offset(8.6f * u, 15.4f * u),
        end = Offset(15.4f * u, 8.6f * u),
        strokeWidth = 1.2f * u,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawBrushPenIcon(
    u: Float,
    tint: Color,
    stroke: Stroke,
) {
    // Expressive teardrop calligraphy brush tuft
    val tuftPath = Path().apply {
        moveTo(9.0f * u, 11.4f * u)
        cubicTo(6.2f * u, 12.0f * u, 5.2f * u, 16.4f * u, 3.0f * u, 20.6f * u)
        cubicTo(7.6f * u, 20.2f * u, 11.8f * u, 18.0f * u, 12.6f * u, 15.0f * u)
        close()
    }
    drawPath(path = tuftPath, color = tint.copy(alpha = 0.24f))
    drawPath(path = tuftPath, color = tint, style = stroke)

    // Metallic ferrule collar
    val ferrulePath = Path().apply {
        moveTo(9.0f * u, 11.4f * u)
        lineTo(11.0f * u, 9.4f * u)
        lineTo(14.6f * u, 13.0f * u)
        lineTo(12.6f * u, 15.0f * u)
        close()
    }
    drawPath(path = ferrulePath, color = tint, style = stroke)

    // Gracefully tapered brush handle extending top-right
    val handlePath = Path().apply {
        moveTo(11.0f * u, 9.4f * u)
        lineTo(18.6f * u, 3.6f * u)
        quadraticTo(19.8f * u, 3.0f * u, 20.4f * u, 3.6f * u)
        quadraticTo(21.0f * u, 4.2f * u, 20.4f * u, 5.4f * u)
        lineTo(14.6f * u, 13.0f * u)
    }
    drawPath(path = handlePath, color = tint, style = stroke)
}

// ---------------------------------------------------------------------------
// 2. Highlighter Icon
// ---------------------------------------------------------------------------

private fun DrawScope.drawHighlighterIcon(
    u: Float,
    tint: Color,
    stroke: Stroke,
) {
    // Chunky slanted marker barrel (wider and bolder than any Pen icon)
    val barrelPath = Path().apply {
        moveTo(7.8f * u, 11.4f * u)
        lineTo(14.4f * u, 4.8f * u)
        quadraticTo(15.6f * u, 3.6f * u, 16.8f * u, 4.8f * u)
        lineTo(19.4f * u, 7.4f * u)
        quadraticTo(20.6f * u, 8.6f * u, 19.4f * u, 9.8f * u)
        lineTo(12.8f * u, 16.4f * u)
        close()
    }
    drawPath(path = barrelPath, color = tint.copy(alpha = 0.12f))
    drawPath(path = barrelPath, color = tint, style = stroke)

    // Subtle marker cap/grip ring near the upper end
    drawLine(
        color = tint.copy(alpha = 0.65f),
        start = Offset(12.4f * u, 6.8f * u),
        end = Offset(17.4f * u, 11.8f * u),
        strokeWidth = 1.4f * u,
        cap = StrokeCap.Round,
    )

    // Tapered collar into the bold slanted chisel felt tip
    val chiselTipPath = Path().apply {
        moveTo(7.8f * u, 11.4f * u)
        lineTo(6.5f * u, 13.7f * u)
        lineTo(3.2f * u, 17.8f * u)
        lineTo(7.6f * u, 20.0f * u)
        lineTo(10.5f * u, 17.7f * u)
        lineTo(12.8f * u, 16.4f * u)
    }
    drawPath(path = chiselTipPath, color = tint, style = stroke)

    // Filled chisel felt tip wedge so the flat highlighter tip reads unmistakably
    val feltFillPath = Path().apply {
        moveTo(6.5f * u, 13.7f * u)
        lineTo(3.2f * u, 17.8f * u)
        lineTo(7.6f * u, 20.0f * u)
        lineTo(10.5f * u, 17.7f * u)
        close()
    }
    drawPath(path = feltFillPath, color = tint.copy(alpha = 0.28f))

    // Crisp seam between neck and felt chisel tip
    drawLine(
        color = tint,
        start = Offset(6.5f * u, 13.7f * u),
        end = Offset(10.5f * u, 17.7f * u),
        strokeWidth = 1.45f * u,
        cap = StrokeCap.Round,
    )

    // Bold flat chisel tip edge
    drawLine(
        color = tint,
        start = Offset(3.2f * u, 17.8f * u),
        end = Offset(7.6f * u, 20.0f * u),
        strokeWidth = 2.35f * u,
        cap = StrokeCap.Round,
    )
}

// ---------------------------------------------------------------------------
// 3. Eraser Icon
// ---------------------------------------------------------------------------

private fun DrawScope.drawEraserIcon(
    u: Float,
    tint: Color,
    stroke: Stroke,
) {
    // Classic angled rectangular two-tone rubber eraser resting on a bottom wipe line
    val sleeveFillPath = Path().apply {
        moveTo(7.8f * u, 10.0f * u)
        lineTo(12.2f * u, 5.6f * u)
        quadraticTo(13.2f * u, 4.6f * u, 14.2f * u, 5.6f * u)
        lineTo(18.6f * u, 10.0f * u)
        quadraticTo(19.6f * u, 11.0f * u, 18.6f * u, 12.0f * u)
        lineTo(14.2f * u, 16.4f * u)
        close()
    }
    drawPath(path = sleeveFillPath, color = tint.copy(alpha = 0.22f))

    // Full angled rectangular rubber eraser silhouette with flat bottom contact
    val eraserOutline = Path().apply {
        moveTo(7.4f * u, 19.6f * u)
        lineTo(3.8f * u, 16.0f * u)
        quadraticTo(2.8f * u, 15.0f * u, 3.8f * u, 14.0f * u)
        lineTo(12.2f * u, 5.6f * u)
        quadraticTo(13.2f * u, 4.6f * u, 14.2f * u, 5.6f * u)
        lineTo(18.6f * u, 10.0f * u)
        quadraticTo(19.6f * u, 11.0f * u, 18.6f * u, 12.0f * u)
        lineTo(11.0f * u, 19.6f * u)
        close()
    }
    drawPath(path = eraserOutline, color = tint, style = stroke)

    // Diagonal two-tone sleeve divider line
    drawLine(
        color = tint,
        start = Offset(7.8f * u, 10.0f * u),
        end = Offset(14.2f * u, 16.4f * u),
        strokeWidth = BASE_STROKE_UNITS * u,
        cap = StrokeCap.Round,
    )

    // Bottom horizontal wipe / surface line
    drawLine(
        color = tint,
        start = Offset(7.4f * u, 19.6f * u),
        end = Offset(20.6f * u, 19.6f * u),
        strokeWidth = BASE_STROKE_UNITS * u,
        cap = StrokeCap.Round,
    )
}

// ---------------------------------------------------------------------------
// 4. Lasso / Select Icon
// ---------------------------------------------------------------------------

private fun DrawScope.drawLassoIcon(
    u: Float,
    tint: Color,
    stroke: Stroke,
) {
    // Organic rounded freeform selection loop drawn with evenly spaced rounded dashes
    val loopPath = Path().apply {
        moveTo(12.4f * u, 4.2f * u)
        cubicTo(17.2f * u, 3.8f * u, 20.8f * u, 6.6f * u, 20.6f * u, 10.2f * u)
        cubicTo(20.4f * u, 14.2f * u, 16.6f * u, 17.0f * u, 11.8f * u, 16.8f * u)
        cubicTo(6.8f * u, 16.6f * u, 3.2f * u, 14.4f * u, 3.4f * u, 11.2f * u)
        cubicTo(3.6f * u, 7.2f * u, 7.6f * u, 4.6f * u, 12.4f * u, 4.2f * u)
        close()
    }
    drawPath(
        path = loopPath,
        color = tint,
        style = Stroke(
            width = BASE_STROKE_UNITS * u,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = PathEffect.dashPathEffect(
                intervals = floatArrayOf(2.4f * u, 3.5f * u),
                phase = 0.6f * u,
            ),
        ),
    )

    // Small lasso knot anchoring the bottom-left of the loop
    drawCircle(
        color = tint,
        radius = 1.45f * u,
        center = Offset(9.2f * u, 16.5f * u),
    )

    // Short curved dotted lasso tail trailing down-left
    drawCircle(
        color = tint,
        radius = 1.0f * u,
        center = Offset(7.4f * u, 19.2f * u),
    )
    drawCircle(
        color = tint,
        radius = 0.9f * u,
        center = Offset(4.6f * u, 20.4f * u),
    )
}

// ---------------------------------------------------------------------------
// 5. Geometric Shape Tool Icon (Circle + Triangle)
// ---------------------------------------------------------------------------

private fun DrawScope.drawShapeIcon(
    u: Float,
    tint: Color,
    stroke: Stroke,
) {
    // Crisp circle in upper-left quadrant
    val circleCenter = Offset(8.2f * u, 8.2f * u)
    val circleRadius = 4.6f * u
    drawCircle(
        color = tint.copy(alpha = 0.14f),
        radius = circleRadius,
        center = circleCenter,
    )
    drawCircle(
        color = tint,
        radius = circleRadius,
        center = circleCenter,
        style = stroke,
    )

    // Crisp equilateral-proportioned triangle in lower-right quadrant
    val trianglePath = Path().apply {
        moveTo(15.6f * u, 10.6f * u)
        lineTo(10.2f * u, 19.8f * u)
        lineTo(21.0f * u, 19.8f * u)
        close()
    }
    drawPath(path = trianglePath, color = tint.copy(alpha = 0.14f))
    drawPath(path = trianglePath, color = tint, style = stroke)
}

// ---------------------------------------------------------------------------
// 6. Direct Text Tool Icon (Clean "T" with subtle serif ticks)
// ---------------------------------------------------------------------------

private fun DrawScope.drawTextIcon(
    u: Float,
    tint: Color,
    stroke: Stroke,
) {
    // Top horizontal crossbar
    drawLine(
        color = tint,
        start = Offset(5.0f * u, 5.2f * u),
        end = Offset(19.0f * u, 5.2f * u),
        strokeWidth = 2.0f * u,
        cap = StrokeCap.Round,
    )
    // Short left & right top serifs
    drawLine(
        color = tint,
        start = Offset(5.0f * u, 5.2f * u),
        end = Offset(5.0f * u, 7.6f * u),
        strokeWidth = 1.6f * u,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = tint,
        start = Offset(19.0f * u, 5.2f * u),
        end = Offset(19.0f * u, 7.6f * u),
        strokeWidth = 1.6f * u,
        cap = StrokeCap.Round,
    )
    // Vertical stem
    drawLine(
        color = tint,
        start = Offset(12.0f * u, 5.4f * u),
        end = Offset(12.0f * u, 19.0f * u),
        strokeWidth = 2.0f * u,
        cap = StrokeCap.Round,
    )
    // Subtle baseline foot serif
    drawLine(
        color = tint,
        start = Offset(8.6f * u, 19.2f * u),
        end = Offset(15.4f * u, 19.2f * u),
        strokeWidth = stroke.width,
        cap = StrokeCap.Round,
    )
}
