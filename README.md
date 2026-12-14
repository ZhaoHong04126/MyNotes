# MyNotes

一款 **100% 離線優先** 的 Android 平板手寫筆記與數學公式辨識（Handwritten Math-to-LaTeX）應用程式，靈感來自 GoodNotes 與 MyScript Notes，使用 **Kotlin** 與 **Jetpack Compose（Material 3）** 打造。

核心目標聚焦於：超低延遲 S Pen 書寫體驗、嚴格防手掌誤觸、向量筆跡管理、本機快速存取，以及完全離線的手寫數學轉 LaTeX 渲染。

---

## 核心特色與規劃功能

- **超低延遲手寫與嚴格防手掌誤觸（Jetpack Ink API）**
  - 採用 Google 官方 `androidx.ink` 引擎（`InProgressStrokesView` 即時筆跡 + `CanvasStrokeRenderer` 完成筆跡），不自建 OpenGL 引擎。
  - 嚴格過濾 `MotionEvent`：僅允許 `TOOL_TYPE_STYLUS`（與 `TOOL_TYPE_ERASER`）繪製／擦除，`TOOL_TYPE_FINGER` 專責 2D 縮放與平移。
  - 按住 S Pen 側鍵（`BUTTON_STYLUS_PRIMARY`）可即時暫時切換為橡皮擦。
- **筆刷與編輯工具**
  - 壓感／傾斜鋼筆、半透明螢光筆、基於 `androidx.ink.geometry` 相交查詢的筆畫橡皮擦，以及每頁獨立的 Undo / Redo 堆疊。
- **套索選取與離線數學辨識（Math-to-LaTeX）**
  - 內建離線 **Pix2Text MFR 1.5**（DeiT Encoder + TrOCR Decoder）ONNX 模型，透過 `onnxruntime-android` 在本機執行自回歸推論與 ByteLevel BPE 解碼（若未放入模型檔則自動降級至 `MockMathRecognizer`）。
  - 使用 `ru.noties:jlatexmath-android`（`JLatexMathDrawable`）直接將 LaTeX 繪製至 Android `Canvas` / `Bitmap`，無 WebView 開銷。
- **本機儲存與 PDF 支援**
  - 使用 **Room（SQLite + KSP）** 管理資料夾、筆記本、頁面中繼資料與數學區塊。
  - 使用 `androidx.ink:ink-storage` 將每頁筆跡序列化為二進位檔儲存於 `context.filesDir`。
  - 使用 Android 原生 `PdfRenderer` 載入 PDF 作為頁面底圖，並以 `PdfDocument` 匯出平面化 PDF。

---

## 技術棧

| 類別 | 技術 / 套件 |
| --- | --- |
| 語言與 UI | Kotlin、Jetpack Compose（Material 3）、`minSdk = 26`、`targetSdk = 35` |
| 建置系統 | AGP `9.5.3`（內建 Kotlin）、Gradle `9.6.0`、KSP `2.3.15` |
| 手寫與墨水引擎 | `androidx.ink:*:1.0.0`（`ink-authoring`、`ink-brush`、`ink-strokes`、`ink-geometry`、`ink-rendering`、`ink-storage` 等） |
| 本機資料庫 | Room `2.8.5`（KSP + Room Gradle Plugin） |
| 離線數學 OCR | `com.microsoft.onnxruntime:onnxruntime-android:1.32.0` + Pix2Text MFR 1.5 |
| LaTeX 渲染 | `ru.noties:jlatexmath-android:0.2.0` |
| PDF 引擎 | Android 原生 `PdfRenderer` / `PdfDocument` |

---

## 專案架構（MVVM + Clean Architecture）

```text
app/src/main/java/com/example/mynotes/
├── data/
│   └── local/          # Room 資料庫、Entities、DAOs、ink-storage 二進位筆跡存取、Repositories
├── domain/
│   ├── model/          # 領域模型（Notebook、NotePage、PageTemplate、MathBlock、ToolType）
│   └── usecase/        # 協調資料層與引擎層的 Use Cases
├── engine/
│   ├── ink/            # Jetpack Ink 畫筆工廠、筆畫橡皮擦、套索幾何判定、Undo/Redo
│   ├── ocr/            # 影像前處理、Pix2TextOnnxMathRecognizer、ByteLevelBpeTokenizer、JLatexMath 渲染器
│   └── pdf/            # PdfRenderer 背景渲染與 PdfDocument 匯出
└── ui/
    ├── theme/          # Material 3 色彩與字體主題
    ├── components/     # 共用元件（InkCanvasView、工具列、MathBlockOverlay）
    ├── home/           # 筆記本與資料夾列表畫面
    ├── pages/          # 筆記本頁面縮圖網格畫面
    └── editor/         # 低延遲手寫編輯器畫面與 ViewModel
```

---

## 離線 Math OCR 模型設定

本專案已整合 **Pix2Text MFR 1.5**（`breezedeus/pix2text-mfr-1.5`）ONNX 推論管線，模型與設定檔放置於 `app/src/main/assets/math_ocr/`：

- `encoder_model.onnx`（輸入 `pixel_values`: `float32 [1, 3, 384, 384]`；輸出 `last_hidden_state`: `float32 [1, 578, 384]`）
- `decoder_model.onnx`（輸入 `input_ids`: `int64 [1, seq_len]` + `encoder_hidden_states`；輸出 `logits`: `float32 [1, seq_len, 1868]`）
- `tokenizer.json`、`generation_config.json`、`preprocessor_config.json`、`config.json`

> 首次在裝置上初始化時，App 會將 `.onnx` 權重串流複製至 `context.noBackupFilesDir/math_ocr/` 並直接由檔案路徑建立 `OrtSession`，避免 JVM Heap 峰值配置過高；若 `assets/math_ocr/` 未包含模型檔，會自動切換至 `MockMathRecognizer`。

---

## 開發進度

完整分階段任務請參閱 [AGENTS.md](AGENTS.md)。

- [x] **Phase 1：專案初始化與依賴設定**（Gradle / AGP 9 + KSP、Compose Material 3、Jetpack Ink、Room、ONNX Runtime、JLatexMath、Clean Architecture 骨架）
- [x] **離線 Math OCR 引擎核心**（Pix2Text MFR 1.5 ONNX 模型整合、`MathImagePreprocessor`、`ByteLevelBpeTokenizer`、`MathLatexPostProcessor`、`LatexDrawableRenderer` 與單元測試）
- [x] **Phase 2：核心手寫畫布與 S Pen 處理（MVP）**（`InkCanvasContainer` 三層低延遲架構、`FinishedStrokesView`、`InProgressStrokesView`、嚴格防手掌誤觸、側鍵橡皮擦、`StrokeEraser`、`UndoRedoManager` 與懸浮工具列）
- [x] **Phase 3：本機持久化（Room + `ink-storage`）與筆記本／頁面管理**（`AppDatabase`、`InkFileStorage` 原子二進位存取、`NotebookRepositoryImpl`、`HomeScreen` 書架、Compose Navigation、多頁切換、Blank／Ruled／Grid 背景範本與防抖／`ON_PAUSE` 自動存檔）
- [x] **Phase 4：套索選取、筆跡轉 Bitmap 與畫布 MathBlock 互動整合**（`LassoSelectionManager` 虛線圈選／拖曳移動、`StrokeBitmapRenderer` 黑字白底正規化點陣化、`Pix2TextOnnxMathRecognizer` 離線辨識、`MathBlockOverlay` 原生 `JLatexMathDrawable` 顯示／編輯／複製與 `{pageId}.math.json` 原子持久化）
- [ ] **Phase 5：PDF 匯入底圖與平面化 PDF 匯出**

---

## 建置與測試

### 環境需求
- Android Studio（內建 JDK 17+ / JBR）
- Android SDK（`minSdk = 26`、`targetSdk = 35`、`compileSdk = 37.1`）

### 常用指令（Windows PowerShell）

```powershell
# 建置 Debug APK
.\gradlew.bat :app:assembleDebug

# 執行本機單元測試
.\gradlew.bat :app:testDebugUnitTest
```
