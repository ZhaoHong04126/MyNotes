package com.example.mynotes.engine.pdf

import android.graphics.Bitmap
import java.io.File

/**
 * Contracts for native Android PdfRenderer background rendering and PdfDocument export.
 * Implemented in Phase 5.
 */
interface PdfBackgroundRenderer {
    suspend fun renderPage(pdfFile: File, pageIndex: Int, targetWidthPx: Int): Bitmap?
    suspend fun getPageCount(pdfFile: File): Int
}
