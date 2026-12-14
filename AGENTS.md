# MyNotes — Offline Android Stylus Note-Taking & Math LaTeX App

## 1. Mission & Architecture
MyNotes is a 100% offline-first Android tablet note-taking application (inspired by GoodNotes and MyScript Notes) built with **Kotlin** and **Jetpack Compose (Material 3)**, focused on ultra-low latency S Pen drawing, strict palm rejection, vector stroke management, fast local persistence, and offline handwritten math-to-LaTeX recognition.

### Architecture Layers (MVVM + Clean Architecture)
```
com.example.mynotes/
├── data/
│   └── local/          # Room database, entities, DAOs, ink-storage binary file store, repositories
├── domain/
│   ├── model/          # Domain models (Notebook, Page, PageTemplate, MathBlock, ToolConfig)
│   └── usecase/        # Use cases coordinating repositories & engines
├── engine/
│   ├── ink/            # Jetpack Ink brush factory, stroke intersection eraser, lasso geometry, undo/redo
│   ├── ocr/            # Stroke-to-Bitmap preprocessor, OnnxMathRecognizer (+ mock fallback), JLatexMath renderer
│   └── pdf/            # Android PdfRenderer (backgrounds) & PdfDocument (flattened export)
└── ui/
    ├── theme/          # Material 3 Compose theme (color, typography)
    ├── components/     # Shared Compose UI widgets (InkCanvasView, Toolbars, MathBlockOverlay)
    ├── home/           # Notebooks & folders list screen
    ├── pages/          # Notebook page grid screen
    └── editor/         # Low-latency note editor screen & ViewModel
```

## 2. Strict Tech Stack & Engineering Constraints
- **Language & UI**: Kotlin, Jetpack Compose (Material 3), `minSdk = 26` (Android 8.0), `targetSdk = 35`.
- **Build System**: AGP 9.x with built-in Kotlin support (**do NOT apply `org.jetbrains.kotlin.android`**). Use **KSP** (never `kapt`) for Room annotation processing and `org.jetbrains.kotlin.plugin.compose` for Compose.
- **Stylus & Ink Engine**: Google's official **Jetpack Ink API** (`androidx.ink:ink-authoring`, `ink-brush`, `ink-strokes`, `ink-geometry`, `ink-rendering`, `ink-storage`, plus `-compose` companions). **Never build a custom OpenGL ink engine.**
- **Palm Rejection & S Pen**:
  - Only `MotionEvent.TOOL_TYPE_STYLUS` (and `TOOL_TYPE_ERASER`) may trigger drawing/erasing.
  - `MotionEvent.TOOL_TYPE_FINGER` passes through strictly to the 2D pan/zoom container (`TransformableState`).
  - Holding `MotionEvent.BUTTON_STYLUS_PRIMARY` temporarily switches the active tool to the stroke eraser.
- **Local Persistence**:
  - `Room` (SQLite) for notebooks, folders, page metadata, and math blocks.
  - `androidx.ink:ink-storage` binary protobuf files stored per page under `context.filesDir/strokes/`.
- **Offline Math OCR & Rendering**:
  - `com.microsoft.onnxruntime:onnxruntime-android` loading offline Pix2Text MFR 1.5 ONNX models (`encoder_model.onnx`, `decoder_model.onnx`, `tokenizer.json`, `generation_config.json`) from `assets/math_ocr/` (with a clean `MockMathRecognizer` fallback when the `.onnx` files are absent).
  - `ru.noties:jlatexmath-android` rendering LaTeX directly to Android `Canvas`/`Bitmap` via `JLatexMathDrawable` (no WebView).
- **PDF Engine**: Native Android `PdfRenderer` and `PdfDocument`.
- **Verification Gate**: Every phase must end with a verified Gradle sync and compilation (`.\gradlew.bat :app:assembleDebug`).

---

## 3. Phased Execution Checklist

### Phase 1: Project Setup & Dependencies
- [x] Configure `gradle/libs.versions.toml`, root `build.gradle.kts`, and `app/build.gradle.kts` (Jetpack Compose Material 3, `androidx.ink`, `Room` + KSP, `ONNX Runtime`, `JLatexMath`, Lifecycle/Navigation, `minSdk = 26`, `targetSdk = 35`).
- [x] Configure `AndroidManifest.xml`, Compose `MainActivity`, and Material 3 theme shell.
- [x] Create clean package structure (`ui/`, `domain/`, `engine/ink/`, `engine/ocr/`, `engine/pdf/`, `data/local/`) with foundational contracts and placeholder entry points.
- [x] Verify Gradle sync and `:app:assembleDebug` succeeds cleanly.

### Phase 2: Core Ink Canvas & S Pen Handling (MVP)
- [x] Implement `InkCanvasView` integrating `InProgressStrokesView` (low-latency wet ink) and Compose `Canvas` with `CanvasStrokeRenderer` (finished dry ink).
- [x] Enforce strict `MotionEvent.TOOL_TYPE_STYLUS` filtering for drawing and pass `TOOL_TYPE_FINGER` through to 2D pan/zoom (`TransformableState`).
- [x] Handle `MotionEvent.BUTTON_STYLUS_PRIMARY` hold-to-erase shortcut.
- [x] Implement Brush & Eraser tools: Pen (pressure/tilt), Highlighter (translucent), Stroke Eraser (`androidx.ink.geometry` intersection queries).
- [x] Implement per-page Undo / Redo command stack and floating Compose brush toolbar (tool switcher, colors, stroke widths, undo/redo).
- [x] Verify compilation and unit tests for undo/redo & eraser logic.

### Phase 3: Local Persistence (Room + Ink Storage)
- [x] Implement Room entities (`NotebookEntity`, `PageEntity`), DAOs, and `AppDatabase`.
- [x] Implement `InkFileStorage` using `androidx.ink:ink-storage` to serialize/deserialize `Stroke` lists to binary files per page in `context.filesDir` with atomic `.tmp` + rename writes.
- [x] Auto-save strokes on stroke completion (debounced ~500ms), page switch, back navigation, and lifecycle `ON_PAUSE`.
- [x] Build Notebook Home screen (`HomeScreen`), multi-page editor controls, blank/ruled/grid page templates, and Compose Navigation to Editor.
- [x] Verify compilation, Room schema export, and unit tests.

### Phase 4: Lasso Selection & Offline Math OCR Integration
- [x] Implement Lasso selection mode (`LassoSelectionManager`) using `androidx.ink.geometry` bounding box + point-in-polygon queries, dashed selection loop, drag-to-move, and floating action bar.
- [x] Implement `StrokeBitmapRenderer` to render selected strokes in high-contrast black-on-white onto a `24px`-padded, height-normalized (`128px`–`256px`) off-screen `Bitmap`.
- [x] Implement `OnnxMathRecognizer` (`Pix2TextOnnxMathRecognizer`) loading Pix2Text MFR 1.5 encoder/decoder ONNX models and `tokenizer.json` from `assets/math_ocr/` with greedy autoregressive decoding + `MockMathRecognizer` fallback.
- [x] Render recognized LaTeX via `JLatexMathDrawable` (`MathBlockOverlay`) as movable/editable/copyable math blocks on the canvas (undoable back to handwriting) and persist them via atomic `{pageId}.math.json`.
- [x] Verify compilation and unit tests for lasso geometry, OCR preprocessing, tokenizer decoding, and MathBlock JSON persistence.

### Phase 5: PDF Import & Export
- [ ] Implement PDF import using `PdfRenderer` (store local copy in app storage, render pages as high-DPI note page backgrounds).
- [ ] Implement flattened PDF export using `PdfDocument` (rendering page template/PDF background + vector strokes via `CanvasStrokeRenderer` + `JLatexMathDrawable` math blocks).
- [ ] Wire import/export actions into the Notebook & Editor UI via Android Storage Access Framework (`ActivityResultContracts`).
- [ ] Verify compilation and end-to-end build.
