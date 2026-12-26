# MyNotes — Offline Android Stylus Note-Taking & Math LaTeX App

## 1. Mission & Architecture
MyNotes is a 100% offline-first Android tablet note-taking application (inspired by GoodNotes, Samsung Notes, and MyScript Notes) built with **Kotlin** and **Jetpack Compose (Material 3)**, focused on ultra-low latency S Pen drawing, strict palm rejection, vector stroke management, fast local persistence, and offline handwritten math/text recognition.

### Architecture Layers (MVVM + Clean Architecture)
```
com.example.mynotes/
├── data/
│   ├── local/          # Room AppDatabase (v4, no destructive fallback), DAOs, Entities, InkFileStorage,
│   │                   # Math/Text/ElementBlock sidecar stores, ElementLibraryStorage, NotebookThumbnailManager,
│   │                   # LocalBackupManager (WAL checkpoint + Zip Slip safe ZIP backup/restore), SharedPreferences stores
│   └── repository/     # NotebookRepositoryImpl coordinating Room and local file stores
├── domain/
│   └── model/          # Domain models (Notebook, NotePage, Folder, PageTemplate, MathBlock, TextBlock,
│                       # RichTextMathBlock, ElementAsset, ElementCollection, ElementBlock, ToolConfig)
├── engine/
│   ├── ai/             # Opt-in AI Proof Tutor (AiTutorLineGrouper, AiTutorModels, AiTutorClient,
│   │                   # HttpAiTutorClient, OfflineMockAiTutorClient) — no API keys stored in APK
│   ├── elements/       # BuiltinElementPresets (vector stickers/notes) & ElementStrokeBinder
│   ├── ink/            # Jetpack Ink brush families (PenStyle), stroke eraser, lasso geometry, clipboard,
│   │                   # straight-line highlighter, laser pointer, page template & thumbnail renderers, undo/redo
│   ├── ocr/            # TeXlet QAT INT8 (primary) + Pix2Text (fallback) + MockMathRecognizer,
│   │                   # ML Kit Digital Ink (zh-Hant/en dual models), MixedContentSegmenter, JLatexMath renderer
│   ├── pdf/            # Android PdfRenderer (backgrounds) & PdfDocument (flattened export) contracts
│   └── shape/          # Hold-to-snap geometric ShapeRecognizer & ShapeStrokeBuilder
└── ui/
    ├── theme/          # Material 3 One UI neutral light/dark color hierarchy & typography
    ├── components/     # Shared Compose widgets (PageTemplatePicker)
    ├── home/           # Notebook shelf HomeScreen & HomeViewModel (One UI sidebar/rail, grid/list views, nested folders, bookmarks, trash, backup/restore),
    │                   # ManageFoldersScreen, HomeElementsLibraryContent & ElementDesignerScreen
    └── editor/         # Low-latency EditorScreen & EditorViewModel, InkCanvasContainer, FinishedStrokesView,
                        # popovers, Math/Text/Element overlays, Mixed/Math/Text conversion cards,
                        # TutorFeedbackCard/Formatter & AiTutorSettingsDialog, LaserPointerOverlay
backend/                # Standalone FastAPI proxy (Gemini default + OpenAI-compatible, server-side API keys only)
```

## 2. Strict Tech Stack & Engineering Constraints
- **Language & UI**: Kotlin `2.5.0`, Jetpack Compose BOM `2026.12.00` (Material 3), `minSdk = 26` (Android 8.0), `compileSdk = 37` (minor API level 1), `targetSdk = 37`.
- **Build System**: Gradle `9.9.4`, AGP `9.5.3` with built-in Kotlin support (**do NOT apply `org.jetbrains.kotlin.android`**). Use **KSP** (`2.3.15`, never `kapt`) for Room annotation processing and `org.jetbrains.kotlin.plugin.compose` for Compose.
- **Stylus & Ink Engine**: Google's official **Jetpack Ink API `1.0.0`** (`androidx.ink:ink-authoring`, `ink-brush`, `ink-strokes`, `ink-geometry`, `ink-rendering`, `ink-storage`, plus `-compose` companions). **Never build a custom OpenGL ink engine.**
- **Palm Rejection & S Pen**:
  - Only `MotionEvent.TOOL_TYPE_STYLUS` (and `TOOL_TYPE_ERASER`) may trigger drawing/erasing/lasso/laser.
  - `MotionEvent.TOOL_TYPE_FINGER` passes through strictly to the 2D pan/zoom container (`TransformableState`).
  - Holding `MotionEvent.BUTTON_STYLUS_PRIMARY` temporarily switches the active tool to the stroke eraser.
- **Local Persistence & Backup Safety**:
  - `Room` `2.8.5` (SQLite, schema **v4**, exported under `app/schemas/`) for folders, notebooks, and page metadata. **Never use `fallbackToDestructiveMigration`** — every schema change requires a verified `Migration` matching the exported schema JSON.
  - `AppDatabase.closeInstance()` and `checkpointWal()` (`PRAGMA wal_checkpoint(FULL)`) coordinate safe backup & restore via `LocalBackupManager`.
  - `androidx.ink:ink-storage` binary files stored per page under `context.filesDir/strokes/` alongside atomic `.math.json`, `.text.json`, and `.elements.json` sidecars (all written via `.tmp` + `fsync` + atomic move).
  - Custom element images and category metadata live under `context.filesDir/elements/`; `context.filesDir/thumbnails/` caches regenerable previews and is excluded from local ZIP backups (`MyNotes_Backup_yyyyMMdd_HHmm.zip`).
- **Offline Math OCR, Handwritten Text & Rendering**:
  - **Primary Math OCR**: `com.microsoft.onnxruntime:onnxruntime-android` (`1.32.0`) running **TeXlet QAT INT8 (21.6 MB)** (`encoder.onnx` + `decoder.onnx` + `tokenizer_meta.json`) from `assets/math_ocr_texlet/` via `TexletOnnxMathRecognizer` (with `TexletImagePreprocessor` & `TexletAtomTokenizer`).
  - **Fallback Math OCR**: `Pix2TextOnnxMathRecognizer` loading Pix2Text MFR 1.5 models from `assets/math_ocr/` when present, with `MockMathRecognizer` as the final offline safety fallback.
  - **Handwritten Text & Mixed Content**: **ML Kit Digital Ink Recognition `19.0.0`** (`DigitalInkTextRecognizer`) supporting Chinese (`zh-Hant`) and English dual models, orchestrated alongside math detection by `MixedContentSegmenter`.
  - **LaTeX Rendering**: `ru.noties:jlatexmath-android` (`0.2.0`) rendering LaTeX directly to Android `Canvas`/`Bitmap` via `JLatexMathDrawable` (no WebView).
- **Opt-in AI Proof Tutor (MVP 1)**:
  - **Networking & Serialization**: `com.squareup.okhttp3:okhttp` (`5.5.1`), `org.jetbrains.kotlinx:kotlinx-serialization-json` (`1.13.0`), and `org.jetbrains.kotlin.plugin.serialization` (`2.5.0`) with `INTERNET` permission. Debug builds only (`app/src/debug/res/xml/network_security_config.xml`) allow cleartext HTTP strictly to `10.0.2.2`, `127.0.0.1`, and `localhost`.
  - **Security & Offline-First**: **Never hardcode any LLM API key in the APK, Gradle, or `BuildConfig`.** All model calls route through the standalone `backend/` FastAPI proxy (`GEMINI_API_KEY` default, OpenAI-compatible). Leaving the URL blank falls back safely to `OfflineMockAiTutorClient`; `Keep` pins feedback as a `RichTextMathBlock.toTextBlock()` into `{pageId}.text.json` (no Room v5 migration).
- **PDF Engine**: Native Android `PdfRenderer` and `PdfDocument`.
- **Verification Gate**: Every change must end with `.\gradlew.bat :app:testDebugUnitTest` and `.\gradlew.bat :app:assembleDebug` passing cleanly.

---

## 3. Coding Conventions (v0.34.x+)
- **Kotlin 2.5**: Prefer bracket positional destructuring (`val [a, b] = ...`, `for ([k, v] in ...)`), `ifEmpty`, and multi-dollar string interpolation (`$$"..."`) where appropriate.
- **AndroidX KTX**: Use KTX extensions (`createBitmap(w, h)`, `bitmap.scale(w, h)`, etc.) instead of verbose static factories.
- **Jetpack Compose State-based APIs**: Use `TextFieldState` (`rememberTextFieldState` with `BasicTextField(state = ...)`) and `SliderState` (`rememberSliderState` with `Slider(state = ...)`) instead of deprecated value/callback overloads.
- **Composable Parameters**: Place `modifier: Modifier = Modifier` as the **first optional parameter** on all Composable functions.
- **Restricted API Prohibition**: **Never call `StrokeInputBatch.toImmutable()`** (restricted API) — pass `StrokeInputBatch` directly into `Stroke(brush = brush, inputs = batch)`.
- **Zero IDE Warnings**: Keep all production and unit test files free of IDE inspection warnings and follow `.idea/inspectionProfiles/Project_Default.xml`.
- **Application ID**: Never modify `applicationId = "com.example.mynotes"`.

---

## 4. Phased Execution Checklist

### Phase 1: Project Setup & Dependencies
- [x] Configure `gradle/libs.versions.toml`, root `build.gradle.kts`, and `app/build.gradle.kts` (Compose Material 3, `androidx.ink`, `Room` + KSP, `ONNX Runtime`, `JLatexMath`, `ML Kit Digital Ink`, `minSdk = 26`, `targetSdk = 37`).
- [x] Configure `AndroidManifest.xml`, Compose `MainActivity`, and Material 3 theme shell.
- [x] Create clean package structure (`ui/`, `domain/`, `engine/`, `data/local/`, `data/repository/`).
- [x] Verify Gradle sync and `:app:assembleDebug` succeeds cleanly.

### Phase 2: Core Ink Canvas & S Pen Handling (MVP)
- [x] Implement low-latency wet ink (`InProgressStrokesView`) and finished dry ink (`CanvasStrokeRenderer`) with strict `TOOL_TYPE_STYLUS` filtering and `TOOL_TYPE_FINGER` pan/zoom pass-through.
- [x] Handle `BUTTON_STYLUS_PRIMARY` hold-to-erase shortcut, multi-style pens (`PenStyle`), translucent straight-line highlighter, stroke eraser, laser pointer, and hold-to-snap shapes (`engine/shape/`).
- [x] Implement per-page Undo / Redo command stack and floating Compose toolbars/popovers.
- [x] Verify compilation and unit tests for undo/redo, eraser, laser pointer, and shape recognition.

### Phase 3: Local Persistence, Backup & Notebook Shelf
- [x] Implement Room entities (`FolderEntity`, `NotebookEntity`, `PageEntity`), DAOs, `AppDatabase` (schema v4, strict migrations, no destructive fallback).
- [x] Implement atomic `InkFileStorage`, sidecar JSON stores, `ElementLibraryStorage`, and `NotebookThumbnailManager`.
- [x] Build tablet `HomeScreen` with One UI sidebar/collapsed rail, grid/list views, nested folders, `ManageFoldersScreen`, bookmarks, trash, element library, and `ElementDesignerScreen`.
- [x] Implement `LocalBackupManager` one-click SAF ZIP backup/restore (`PRAGMA wal_checkpoint(FULL)`, Zip Slip defense, atomic replacement, thumbnail cache exclusion/clear, restored timestamp update, UI entry + confirmation dialog) with `LocalBackupManagerTest`.

### Phase 4: Lasso Selection & Offline Math / Text OCR Integration
- [x] Implement Lasso selection mode (`LassoSelectionManager`), resize/move handles, clipboard, and style popover.
- [x] Implement `TexletOnnxMathRecognizer` (TeXlet QAT INT8 primary), `Pix2TextOnnxMathRecognizer` fallback, `MockMathRecognizer` safety fallback, and `JLatexMathDrawable` rendering.
- [x] Integrate ML Kit Digital Ink `19.0.0` (zh-Hant / en dual models) and `MixedContentSegmenter` for inline math/text conversion.
- [x] Verify compilation and unit tests for lasso geometry, OCR preprocessing, tokenizer decoding, mixed segmentation, and sidecar persistence.

### MVP 1: Opt-in AI Proof Tutor (Undergraduate Math)
- [x] Add `INTERNET` permission, `OkHttp 5.5.1`, `kotlinx-serialization-json 1.13.0`, and debug-only loopback `network_security_config.xml`.
- [x] Extract `MixedContentSegmenter.groupIntoVisualLines`, implement math-aware `AiTutorLineGrouper` (`L1`, `L2`, ...) and `StrokeBitmapRenderer.renderMarkedLinesForAiBitmap()`.
- [x] Implement `AiTutorModels`, `AiTutorClient`, `OfflineMockAiTutorClient`, `HttpAiTutorClient` (with `/health` check), and `AiTutorPreferences` + hot-swapping in `MyNotesApplication`.
- [x] Wire Lasso `批改` / `解釋` / `驗算` actions, first-run privacy dialog, `TutorFeedbackCard` (auto-fit `SafeLatexView` + `Show on page` 1.5s red highlight + `Keep` offline pinning), and `AiTutorSettingsDialog`.
- [x] Create standalone `backend/` FastAPI proxy (`GEMINI_API_KEY` default + OpenAI-compatible fallback, `JLaTeXMath 0.2.0`-safe system prompt, `.env` gitignored).
- [x] Add unit tests (`AiTutorLineGrouperTest`, `AiTutorModelsSerializationTest`, `TutorFeedbackFormattingTest`, `EditorViewModelTutorIntegrationTest`) and verify `:app:testDebugUnitTest` + `:app:assembleDebug` (144/144 passing).

### Phase 5: PDF Import & Export
- [ ] Implement PDF import using `PdfRenderer` (store local copy in `filesDir/pdfs/`, render pages as high-DPI note page backgrounds).
- [ ] Implement flattened PDF export using `PdfDocument` (rendering page template/PDF background + vector strokes via `CanvasStrokeRenderer` + `JLatexMathDrawable` math blocks).
- [ ] Wire import/export actions into the Notebook & Editor UI via Android Storage Access Framework (`ActivityResultContracts`).
- [ ] Verify compilation and end-to-end build.
