# MyNotes

一款 **100% 離線優先** 的 Android 平板手寫筆記與數學公式辨識（Handwritten Math-to-LaTeX）應用程式，靈感來自 GoodNotes、Samsung Notes 與 MyScript Notes，使用 **Kotlin** 與 **Jetpack Compose（Material 3）** 打造。

核心目標聚焦於：超低延遲 S Pen 書寫體驗、嚴格防手掌誤觸、連續捲動多頁排版、向量筆跡管理、本機快速存取，以及完全離線的手寫數學轉 LaTeX 渲染。

---

## 核心特色

- **超低延遲 S Pen 手寫與嚴格防手掌誤觸（Jetpack Ink API）**
  - 採用 Google 官方 `androidx.ink` 引擎（`InProgressStrokesView` 即時筆跡 + `CanvasStrokeRenderer` 完成筆跡），不自建 OpenGL 引擎。
  - 嚴格過濾 `MotionEvent`：僅允許 `TOOL_TYPE_STYLUS`（與 `TOOL_TYPE_ERASER`）繪製／擦除／套索，`TOOL_TYPE_FINGER` 專責 2D 平移與以雙指中心點為錨點的縮放。
  - 按住 S Pen 側鍵（`BUTTON_STYLUS_PRIMARY`）即時切換為筆畫橡皮擦，放開自動復原原筆刷。
  - **S Pen 懸浮功能提示**：S Pen 筆尖移至標題列或書寫工具列任一按鈕上方時，即時於下方顯示中文功能名稱（亦支援手指長按顯示）。
- **平板雙欄書架、第一頁即時預覽與巢狀資料夾／最愛／書籤／垃圾桶管理（`HomeScreen`）**
  - 採用 GoodNotes／Samsung Notes 風格可收合 `220.dp` 左側導覽側邊欄（`HomeNavigationSidebar`），整合「所有筆記」、「已加星號」、「書籤頁面」（跨筆記本一鍵跳轉至對應頁碼）、**支援巢狀子資料夾樹狀展開／收合**的自訂科目「資料夾分類」（含色標、遞迴計數、右欄麵包屑導覽與 `SubfolderGridCard`）及底部「最近刪除」軟刪除垃圾桶（支援還原、永久刪除與清空垃圾桶）。
  - **第一頁即時內容預覽（`NotebookThumbnailManager`）**：每張筆記本卡片直接呈現第 1 頁的乾淨紙張範本／PDF、手寫筆跡、LaTeX 公式與印刷體文字區塊預覽（`400 × 566 px` 磁碟 PNG 原子快取＋20 MB 記憶體快取，編輯返回即時更新，舊筆記本自動背景補產）。
  - 右側書架頂部整合搜尋框（`搜尋筆記本...`）、排序切換（`最近修改`／`名稱`）、`+ 子資料夾`（資料夾檢視內）與 `+ 新增筆記本` 主色按鈕，保持底部工作區無遮擋；筆記本卡片支援星號最愛切換、資料夾標籤與三點選單（移動至資料夾、重新命名、移至垃圾桶）。
- **連續多頁畫布、12 款紙張範本與左側雙欄縮圖側邊欄**
  - 採垂直連續捲動 A4 文件排版（`1000 × 1414` 頁面世界座標、柔和立體紙張陰影與頁間距），內建 **12 款向量紙張範本**（`空白頁面`、`橫線`／窄／寬、`網格`、`方格`窄／寬、`點陣`／窄／寬、`紅邊橫線`、`康乃爾`），並提供 3 欄視覺化 A4 範本選單（`PageTemplatePickerDialog`／`PageTemplatePreviewStrip`）。
  - 以 Fit-to-Width 作為 `100%` 基準，縮小時自動水平置中不飄移、放大時自由平移並支援一鍵重設 `100%`。
  - **左側可收合縮圖與範本側邊欄（`PageThumbnailSidebar`）**：底部提供 **`頁面` | `範本`** 分段膠囊切換；頁面模式具備非同步 `Dispatchers.Default` + 16 MB `LruCache` 縮圖快取、當前頁藍框高亮、書籤標記與篩選、指定頁碼跳轉、「選擇」多頁批次刪除與上下重排及快速插入新頁；範本模式可直接 3 欄即時預覽並套用至當前頁面。
  - **向量邊界實際裁切（`PageStrokeClipper`）**：使用 Liang-Barsky 演算法將超出白紙邊界的筆跡直接裁切刪除（進出邊界自動拆分為獨立子筆畫），不殘留隱藏線段。
- **筆刷、套索選取、離線數學辨識（Math-to-LaTeX）與離線手寫轉文字**
  - 壓感鋼筆（Fine `2.5`／Medium `5.0`／Thick `9.0` 世界單位校準）、半透明螢光筆、基於 `androidx.ink.geometry` 相交查詢的筆畫橡皮擦，以及每頁獨立的 Undo / Redo 堆疊。
  - 套索圈選筆跡支援拖曳平移、刪除，並並列提供 **`Σ 公式 (Math)`** 與 **`T 文字 (Text)`** 兩種離線轉換功能。
  - **離線數學公式辨識**：內建 **Pix2Text MFR 1.5**（DeiT Encoder + TrOCR Decoder）ONNX 模型，將選取筆跡轉為高對比黑字白底 Bitmap 後於本機執行自回歸解碼與 ByteLevel BPE 轉譯（無模型檔時自動降級至 `MockMathRecognizer`），並以 `ru.noties:jlatexmath-android`（`JLatexMathDrawable`）無框融合渲染至筆記紙面（支援拖曳、點擊編輯／複製 LaTeX 及 Undo 還原）。
  - **離線手寫轉文字（`DigitalInkTextRecognizer`）**：整合 Google ML Kit Digital Ink Recognition `19.0.0`（支援 16 KB ELF 對齊），直接辨識向量筆跡 `(x, y, t)` 座標（支援繁體中文＋英文混合 `ZH_HANI_TW` 與英文 `EN_US`），轉換為可拖曳、可編輯內容、可調字級與可複製的 `TextBlock` 印刷文字區塊（同樣支援 Undo 還原回手寫筆跡）。
- **本機原子持久化與 PDF 規劃**
  - 使用 **Room（SQLite + KSP，v4 含 `MIGRATION_1_2`、`MIGRATION_3_4`）** 管理巢狀資料夾、筆記本（最愛、歸屬資料夾、軟刪除狀態）、12 款頁面範本、排序與書籤狀態。
  - 每頁筆跡以 `androidx.ink:ink-storage` 編碼保存於 `context.filesDir/strokes/{pageId}.ink`，公式區塊與印刷文字區塊分別保存於 `{pageId}.math.json` 與 `{pageId}.text.json`，第一頁縮圖快取於 `context.filesDir/thumbnails/notebook_{notebookId}.png`，皆採 `.tmp` + `fd.sync()` + 原子重新命名寫入，並支援 500ms 防抖、切頁、返回與 `ON_PAUSE` 自動存檔。
  - Phase 5 將整合 Android 原生 `PdfRenderer`（匯入 PDF 作為頁面底圖）與 `PdfDocument`（平面化 PDF 匯出）。

---

## 技術棧

| 類別 | 技術 / 套件 |
| --- | --- |
| 語言與 UI | Kotlin `2.5.0`、Jetpack Compose（BOM `2026.12.00`、Material 3）、Material `1.14.0`、Coroutines `1.11.0`、`minSdk = 26`、`targetSdk = 35` |
| 建置系統 | AGP `9.5.3`（內建 Kotlin）、Gradle `9.9.4`、KSP `2.3.15` |
| 手寫與墨水引擎 | `androidx.ink:*:1.0.0`（`ink-authoring`、`ink-brush`、`ink-strokes`、`ink-geometry`、`ink-rendering`、`ink-storage` 等）、`androidx.graphics:graphics-path:1.1.0` |
| 本機資料庫 | Room `2.8.5`（KSP + Room Gradle Plugin，Schema 匯出至 `app/schemas/`） |
| 離線數學 OCR | `com.microsoft.onnxruntime:onnxruntime-android:1.32.0` + Pix2Text MFR 1.5 |
| 離線手寫轉文字 | `com.google.mlkit:digital-ink-recognition:19.0.0`（16 KB ELF 對齊，`ZH_HANI_TW` / `EN_US`） |
| LaTeX 渲染 | `ru.noties:jlatexmath-android:0.2.0` |
| PDF 引擎 | Android 原生 `PdfRenderer` / `PdfDocument` |
| 16 KB 頁面相容 | `jniLibs.useLegacyPackaging = false`，全部 64 位元 `.so` 均通過 16 KB ZIP 與 ELF `PT_LOAD` 對齊 |

---

## 專案架構（MVVM + Clean Architecture）

```text
app/src/main/java/com/example/mynotes/
├── data/
│   ├── local/          # AppDatabase (Room v4)、Entities (Folder / Notebook / Page)、DAOs、InkFileStorage (.ink)、MathBlockFileStorage (.math.json)、TextBlockFileStorage (.text.json)、NotebookThumbnailManager
│   └── repository/     # NotebookRepositoryImpl（協調 Room 交易與檔案原子存取）
├── domain/
│   └── model/          # 領域模型（Folder、Notebook、NotePage、BookmarkedPageSummary、PageTemplate、MathBlock、TextBlock、ToolType）
├── engine/
│   ├── ink/            # InkToolManager、StrokeEraser、LassoSelectionManager、PageStrokeClipper、UndoRedoManager、CanvasViewportTransform、DocumentLayout、PageTemplateRenderer、PageThumbnailCache
│   ├── ocr/            # StrokeBitmapRenderer、MathImagePreprocessor、Pix2TextOnnxMathRecognizer、ByteLevelBpeTokenizer、MathLatexPostProcessor、LatexDrawableRenderer、MockMathRecognizer、DigitalInkTextRecognizer
│   └── pdf/            # PdfEngineContract（Phase 5 原生 PDF 匯入與匯出）
└── ui/
    ├── theme/          # Material 3 色彩與字體主題
    ├── components/     # 共用視覺化元件（PageTemplatePickerDialog、PageTemplatePreviewStrip、PageTemplatePreviewCard）
    ├── home/           # 平板雙欄書架主畫面（HomeScreen、HomeNavigationSidebar、HomeViewModel）
    ├── editor/         # 多頁編輯器（EditorScreen、EditorViewModel、InkCanvasContainer、FinishedStrokesView、PageThumbnailSidebar、MathBlockOverlay、TextBlockOverlay）
    └── MyNotesApp.kt   # Compose Navigation（Home <-> Editor）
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

完整分階段任務請參閱 [AGENTS.md](AGENTS.md)，詳細版本演進紀錄請參閱 [Versions.md](Versions.md)。

- [x] **Phase 1：專案初始化與依賴設定**（Gradle / AGP 9 + KSP、Compose Material 3、Jetpack Ink、Room、ONNX Runtime、JLatexMath、Clean Architecture 骨架）
- [x] **Phase 2：核心手寫畫布與 S Pen 處理（MVP）**（`InkCanvasContainer` 三層低延遲架構、`FinishedStrokesView`、`InProgressStrokesView`、嚴格防手掌誤觸、側鍵橡皮擦、`StrokeEraser`、`UndoRedoManager` 與工具列）
- [x] **Phase 3：本機持久化（Room + `ink-storage`）與筆記本／頁面管理**（`AppDatabase`、`InkFileStorage` 原子二進位存取、`NotebookRepositoryImpl`、`HomeScreen` 書架、Compose Navigation、Blank／Ruled／Grid 背景範本與防抖／`ON_PAUSE` 自動存檔）
- [x] **Phase 4：套索選取、離線 ONNX Math OCR 與 JLatexMath 整合**（`LassoSelectionManager`、`StrokeBitmapRenderer`、`Pix2TextOnnxMathRecognizer`、無框 `MathBlockOverlay` 編輯／複製／拖曳與 `{pageId}.math.json` 原子持久化）
- [x] **平板 UX 進階升級**（書架左側可收合樹狀導覽側邊欄＋巢狀子資料夾／麵包屑／最愛／跨本跳轉書籤頁／搜尋排序與頂部新增按鈕／最近刪除垃圾桶、筆記本卡片第 1 頁即時內容預覽與磁碟快取、12 款 Samsung Notes 風格紙張範本＋3 欄視覺化範本選單與側邊欄 `頁面／範本` 切換、套索雙按鈕離線手寫轉公式與 ML Kit 手寫轉文字＋可編輯 `TextBlock`、編輯器左側雙欄縮圖側邊欄＋書籤／批次選擇／跳頁、垂直連續多頁捲動、Fit-to-Width 置中與雙指焦點縮放、Liang-Barsky 向量紙界裁切刪除、世界單位筆寬校準、S Pen 工具列懸浮功能名稱提示與 Android 16 KB ELF 頁面大小完整相容）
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
