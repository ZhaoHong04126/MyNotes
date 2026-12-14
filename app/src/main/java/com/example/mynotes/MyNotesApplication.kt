package com.example.mynotes

import android.app.Application

/**
 * Application entry point for MyNotes.
 * Hosts app-wide offline services (Room database, Ink file store, ONNX math recognizer)
 * introduced incrementally across project phases.
 */
class MyNotesApplication : Application()
