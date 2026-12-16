package com.example.mynotes.engine.ink

import com.example.mynotes.domain.model.ToolType

/**
 * Configuration for the active stylus tool in the Jetpack Ink engine.
 * Full Brush construction, stroke erasure, and lasso geometry are implemented in Phases 2 and 4.
 */
data class BrushToolConfig(
    val toolType: ToolType = ToolType.PEN,
    val penStyle: PenStyle = PenStyle.FOUNTAIN,
    val colorArgb: Int = 0xFF1C1F26.toInt(),
    val sizePx: Float = 5f,
    val highlighterAlpha: Float = 0.35f,
)
