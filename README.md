# MyNotes

一款 **100% 離線優先** 的 Android 平板手寫筆記與數學公式辨識（Handwritten Math-to-LaTeX）應用程式，靈感來自 GoodNotes、Samsung Notes 與 MyScript Notes，使用 **Kotlin** 與 **Jetpack Compose（Material 3）** 打造。

核心目標聚焦於：超低延遲 S Pen 書寫體驗、嚴格防手掌誤觸、連續捲動多頁排版、向量筆跡管理、本機快速存取，以及完全離線的手寫數學轉 LaTeX 渲染。



## 核心特色

- **超低延遲 S Pen 手寫與嚴格防手掌誤觸（Jetpack Ink API）**
  - 採用 Google 官方 `androidx.ink` 引擎（`InProgressStrokesView` 即時筆跡 + `CanvasStrokeRenderer` 完成筆跡），不自建 OpenGL 引擎。
  - 嚴格過濾 `MotionEvent`：僅允許 `TOOL_TYPE_STYLUS`（與 `TOOL_TYPE_ERASER`）繪製／擦除／套索，`TOOL_TYPE_FINGER` 專責 2D 平移與以雙指中心點為錨點的縮放。
  - 按住 S Pen 側鍵（`BUTTON_STYLUS_PRIMARY`）即時切換為筆畫橡皮擦，放開自動復原原筆刷。
  - **S Pen 懸浮功能提示**：S Pen 筆尖移至標題列或書寫工具列任一按鈕上方時，即時於下方顯示中文功能名稱（亦支援手指長按顯示）。
  - **沉浸式滿版書寫體驗（Immersive Sticky Mode）**：透過 `WindowInsetsControllerCompat` 自動隱藏底部 Android 系統導覽列與 Samsung One UI 工作列（由底緣上滑可短暫喚出），讓畫布與側邊欄完整延伸至螢幕最底端。
- **平板雙欄書架、第一頁即時預覽與巢狀資料夾／最愛／書籤／垃圾桶管理（`HomeScreen`）**
  - 採用 GoodNotes／Samsung Notes 風格可收合 `220.dp` 左側導覽側邊欄（`HomeNavigationSidebar`），整合「所有筆記」、「已加星號」、「書籤頁面」（跨筆記本一鍵跳轉至對應頁碼）、**支援巢狀子資料夾樹狀展開／收合**的自訂科目「資料夾分類」（含色標、遞迴計數、右欄麵包屑導覽與 `SubfolderGridCard`）及底部「最近刪除」軟刪除垃圾桶（支援還原、永久刪除與清空垃圾桶）。
  - **第一頁即時內容預覽（`NotebookThumbnailManager`）**：每張筆記本卡片直接呈現第 1 頁的乾淨紙張範本／PDF、手寫筆跡、LaTeX 公式與印刷體文字區塊預覽（`400 × 566 px` 磁碟 PNG 原子快取＋20 MB 記憶體快取，編輯返回即時更新，舊筆記本自動背景補產）。
  - 右側書架頂部整合搜尋框（`搜尋筆記本...`）、排序切換（`最近修改`／`名稱`）、`+ 子資料夾`（資料夾檢視內）與 `+ 新增筆記本` 主色按鈕，保持底部工作區無遮擋；筆記本卡片支援星號最愛切換、資料夾標籤與三點選單（移動至資料夾、重新命名、移至垃圾桶）。
- **連續多頁畫布、12 款紙張範本與左側雙欄縮圖側邊欄**
  - 採垂直連續捲動 A4 文件排版（`1000 × 1414` 頁面世界座標、柔和立體紙張陰影與頁間距），內建 **12 款向量紙張範本**（`空白頁面`、`橫線`／窄／寬、`網格`、`方格`窄／寬、`點陣`／窄／寬、`紅邊橫線`、`康乃爾`），並提供 3 欄視覺化 A4 範本選單（`PageTemplatePickerDialog`／`PageTemplatePreviewStrip`）。
  - 以 Fit-to-Width 作為 `100%` 基準，縮小時自動水平置中不飄移、放大時支援以雙指中心點為焦點自由縮放平移。
  - **左側可收合縮圖與範本側邊欄（`PageThumbnailSidebar`）**：底部提供 **`頁面` | `範本`** 分段膠囊切換；頁面模式具備非同步 `Dispatchers.Default` + 16 MB `LruCache` 縮圖快取、當前頁藍框高亮、書籤標記與篩選、指定頁碼跳轉、「選擇」多頁批次刪除與上下重排及快速插入新頁；範本模式可直接 3 欄即時預覽並套用至當前頁面。
  - **向量邊界實際裁切（`PageStrokeClipper`）**：使用 Liang-Barsky 演算法將超出白紙邊界的筆跡直接裁切刪除（進出邊界自動拆分為獨立子筆畫），不殘留隱藏線段。
- **筆刷、獨立螢光筆、多模式橡皮擦、套索選取、離線數學辨識（Math-to-LaTeX）與離線手寫轉文字**
  - **五款筆刷風格與獨立螢光筆解耦（獨立色票＋筆寬＋透明度＋智慧直線）**：
    - **五款客製化筆刷（`PenStyle` & `PenSettingsPopover`）**：支援 **鋼筆**、**書法筆**、**原子筆**、**鉛筆**（柔和石墨透明度與傾角陰影）、**毛筆**（寬幅壓感），各具獨立預設粗細、智慧直線開關與 `InkFileStorage` 二進位筆刷 ID 持久化。
    - **可編輯自訂色票（`InkColorPaletteSelector`）**：鋼筆預設 3 色（黑／藍／紅）、螢光筆獨立預設 5 顆柔霧色（柔黃／粉紅／薄荷綠／天空藍／薰衣草紫），搭配 **`+`** 按鈕與 `13 × 11`「色彩樣本」浮動選色器（附十六進位／RGB 直接編輯）；任一色塊再次點擊即可原地編輯，自訂色塊長按或於編輯視窗移除，全部以 `SharedPreferences` 持久化。
    - **可自訂 3 格筆寬選擇器（`StrokeThicknessSelector`）**：鋼筆（預設 `2.5 / 5.0 / 9.0`，範圍 `0.2 mm～4.0 mm`）與螢光筆（預設 `14 / 22 / 32`，範圍 `8～50`）各自獨立持久化；工具列圓點直徑即時等比縮放，再次點擊或長按開啟即時曲線預覽、滑桿、左右 `[ - ]`／`[ + ]` 微調與重設預設值。
    - **螢光筆獨立設定與智慧直線（`HighlighterSettingsPopover` & `StraightLineHighlighter`）**：再次點擊或長按螢光筆鈕開啟設定卡，含網格範本即時預覽、粗度（`8～50`）、棋盤格透明度（`15%～75%`）與「直線」開關（拖曳即時拉直並於 `±5°` 內吸附水平／垂直）。
  - **多模式橡皮擦（`InkEraserEngine` & `EraserSettingsPopover`）**：再次點擊或長按橡皮擦鈕可切換 **整筆擦除**（`androidx.ink.geometry` 相交查詢）或 **局部擦除**（精準切分並保留壓感與筆刷重建向量筆跡）、3 段大小（`12 / 24 / 44` 世界單位，搭配縮放同步的灰色半透明圓形游標）、**僅擦除螢光筆**開關及 **清除整頁**，並搭配每頁獨立 Undo / Redo 堆疊。
  - **套索選取、向量剪貼簿與即時樣式修改（`LassoSelectionManager`、`StrokeClipboard` & `LassoStylePopover`）**：
    - 浮動操作列採精簡純符號設計（S Pen 懸停顯示功能名稱），提供 **剪下**、**複製**、**貼上**（跨頁／跨筆記本共用，亦支援頂部工具列一鍵貼上與空白處輕點就地貼上）、**變更模式（即時預覽修改選取筆畫顏色與粗細，保留原筆刷與透明度並單步 Undo）**、**`Σ` 公式**、**`T` 文字** 與 **刪除**。
    - 支援點擊選取框外任意處（S Pen 或手指）立即取消選取；於虛線框內以 S Pen 或單指拖曳即可零延遲同步平移筆跡、選取框與浮動操作列，放開時寫入單一 Undo 紀錄並觸發自動存檔。
  - **離線數學公式辨識與非破壞性公式預覽卡（`MathConversionPreviewCard`）**：內建 **Pix2Text MFR 1.5**（DeiT Encoder + TrOCR Decoder）ONNX 模型，將選取筆跡轉為高對比黑字白底 Bitmap 後於本機執行自回歸解碼與 ByteLevel BPE 轉譯（無模型檔時自動降級至 `MockMathRecognizer`）。辨識完成先於選取框旁彈出懸浮預覽卡（顯示 `JLatexMathDrawable` 即時渲染、信心度、展開編輯 LaTeX 語法），確認後可選擇 **替換**、**保留兩者** 或 **取消**；並結合 `StrokeColorAnalyzer` 與 `LatexDrawableRenderer.normalizeColorMacros` 保留原手寫色彩，無框融合渲染至筆記紙面（支援拖曳移位與 Undo 還原）。
  - **離線中英自動手寫轉文字與多色保留預覽卡（`DigitalInkTextRecognizer` & `TextConversionPreviewCard`）**：整合 Google ML Kit Digital Ink Recognition `19.0.0`（支援 16 KB ELF 對齊），採自由畫布向量辨識（`(x, y, t)` 單調時間戳正規化並自動過濾螢光筆）與 **`中英自動`（`AUTO`）雙模型辨識**（並行結合 `zh-Hani-TW` 與 `en-US`）。辨識結果先以懸浮預覽卡並列對照（支援即時編輯文字、切換語系／候選詞及選擇 **替換**／**保留兩者**／**取消**），並透過 `StrokeColorAnalyzer` 與 `ColoredTextSpan` 在畫布與縮圖中完整保留多色手寫的原始字色（同樣支援拖曳移位與 Undo 還原回手寫筆跡）。
- **本機原子持久化與 PDF 規劃**
  - 使用 **Room（SQLite + KSP，v4 含 `MIGRATION_1_2`、`MIGRATION_3_4`）** 管理巢狀資料夾、筆記本（最愛、歸屬資料夾、軟刪除狀態）、12 款頁面範本、排序與書籤狀態。
  - 每頁筆跡以 `androidx.ink:ink-storage` 編碼保存於 `context.filesDir/strokes/{pageId}.ink`，公式區塊與印刷文字區塊分別保存於 `{pageId}.math.json` 與 `{pageId}.text.json`，第一頁縮圖快取於 `context.filesDir/thumbnails/notebook_{notebookId}.png`，皆採 `.tmp` + `fd.sync()` + 原子重新命名寫入，並支援 500ms 防抖、切頁、返回與 `ON_PAUSE` 自動存檔。
  - Phase 5 將整合 Android 原生 `PdfRenderer`（匯入 PDF 作為頁面底圖）與 `PdfDocument`（平面化 PDF 匯出）。



## 技術棧

| 類別 | 技術 / 套件 |
| --- | --- |
| 語言與 UI | Kotlin `2.5.0`、Jetpack Compose（BOM `2026.12.00`、Material 3）、Material `1.14.0`、Coroutines `1.11.0`、`minSdk = 26`、`targetSdk = 35` |
| 建置系統 | AGP `9.5.3`（內建 Kotlin）、Gradle `9.9.4`、KSP `2.3.15` |
| 手寫與墨水引擎 | `androidx.ink:*:1.0.0`（`ink-authoring`、`ink-brush`、`ink-strokes`、`ink-geometry`、`ink-rendering`、`ink-storage` 等）、`androidx.graphics:graphics-path:1.1.0` |
| 本機資料庫 | Room `2.8.5`（KSP + Room Gradle Plugin，Schema 匯出至 `app/schemas/`） |
| 離線數學 OCR | `com.microsoft.onnxruntime:onnxruntime-android:1.32.0` + Pix2Text MFR 1.5 |
| 離線手寫轉文字 | `com.google.mlkit:digital-ink-recognition:19.0.0`（16 KB ELF 對齊，`AUTO` 中英自動／`ZH_HANI_TW`／`EN_US`） |
| LaTeX 渲染 | `ru.noties:jlatexmath-android:0.2.0` |
| PDF 引擎 | Android 原生 `PdfRenderer` / `PdfDocument` |
| 16 KB 頁面相容 | `jniLibs.useLegacyPackaging = false`，全部 64 位元 `.so` 均通過 16 KB ZIP 與 ELF `PT_LOAD` 對齊 |

---

## 專案架構（MVVM + Clean Architecture）

```text
app/src/main/java/com/example/mynotes/
├── data/
│   ├── local/          # AppDatabase (Room v4)、Entities (Folder / Notebook / Page)、DAOs、InkFileStorage (.ink)、MathBlockFileStorage (.math.json)、TextBlockFileStorage (.text.json)、NotebookThumbnailManager、PenPreferences、StrokeThicknessPreferences、InkColorPalettePreferences、EraserPreferences、HighlighterPreferences
│   └── repository/     # NotebookRepositoryImpl（協調 Room 交易與檔案原子存取）
├── domain/
│   └── model/          # 領域模型（Folder、Notebook、NotePage、BookmarkedPageSummary、PageTemplate、MathBlock、TextBlock / ColoredTextSpan、ToolType）
├── engine/
│   ├── ink/            # InkToolManager、PenStyle、StrokeEraser、InkEraserEngine、StraightLineHighlighter、LassoSelectionManager、StrokeColorAnalyzer、StrokeClipboard、PageStrokeClipper、UndoRedoManager、CanvasViewportTransform、DocumentLayout、PageTemplateRenderer、PageThumbnailCache
│   ├── ocr/            # StrokeBitmapRenderer、MathImagePreprocessor、Pix2TextOnnxMathRecognizer、ByteLevelBpeTokenizer、MathLatexPostProcessor、LatexDrawableRenderer、MockMathRecognizer、DigitalInkTextRecognizer
│   └── pdf/            # PdfEngineContract（Phase 5 原生 PDF 匯入與匯出）
└── ui/
    ├── theme/          # Material 3 色彩與字體主題
    ├── components/     # 共用視覺化元件（PageTemplatePickerDialog、PageTemplatePreviewStrip、PageTemplatePreviewCard）
    ├── home/           # 平板雙欄書架主畫面（HomeScreen、HomeNavigationSidebar、HomeViewModel）
    ├── editor/         # 多頁編輯器（EditorScreen、EditorViewModel、InkCanvasContainer、FinishedStrokesView、PageThumbnailSidebar、PenSettingsPopover、StrokeThicknessSelector、InkColorPaletteSelector、EraserSettingsPopover、HighlighterSettingsPopover、LassoStylePopover、MathConversionPreviewCard、TextConversionPreviewCard、MathBlockOverlay、TextBlockOverlay）
    └── MyNotesApp.kt   # Compose Navigation（Home <-> Editor）
```

---

## 離線 Math OCR 模型設定

本專案已整合 **Pix2Text MFR 1.5**（`breezedeus/pix2text-mfr-1.5`）ONNX 推論管線，模型與設定檔放置於 `app/src/main/assets/math_ocr/`：

- `encoder_model.onnx`（輸入 `pixel_values`: `float32 [1, 3, 384, 384]`；輸出 `last_hidden_state`: `float32 [1, 578, 384]`）
- `decoder_model.onnx`（輸入 `input_ids`: `int64 [1, seq_len]` + `encoder_hidden_states`；輸出 `logits`: `float32 [1, seq_len, 1868]`）
- `tokenizer.json`、`generation_config.json`、`preprocessor_config.json`、`config.json`

> 首次在裝置上初始化時，App 會將 `.onnx` 權重串流複製至 `context.noBackupFilesDir/math_ocr/` 並直接由檔案路徑建立 `OrtSession`，避免 JVM Heap 峰值配置過高；若 `assets/math_ocr/` 未包含模型檔，會自動切換至 `MockMathRecognizer`。



## 開發進度

完整分階段任務請參閱 [AGENTS.md](AGENTS.md)，詳細版本演進紀錄請參閱 [Versions.md](Versions.md)。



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
