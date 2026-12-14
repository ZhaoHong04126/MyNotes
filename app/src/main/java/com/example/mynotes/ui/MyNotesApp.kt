package com.example.mynotes.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.example.mynotes.ui.editor.EditorScreen

/**
 * Root Compose entry point for MyNotes.
 * Phase 2 boots directly into the low-latency S Pen [EditorScreen] MVP;
 * Phase 3 adds Notebook Home and Page Grid navigation around it.
 */
@Composable
fun MyNotesApp() {
    EditorScreen(modifier = Modifier.fillMaxSize())
}
