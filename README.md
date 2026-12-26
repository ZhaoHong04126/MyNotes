# MyNotes

[![Version](https://img.shields.io/badge/Version-0.37.1-2563EB?style=flat-square)](Versions.md)
![Android](https://img.shields.io/badge/Android-API%2026%2B%20%7C%20Target%2037-3DDC84?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
![Jetpack Ink](https://img.shields.io/badge/Jetpack%20Ink-1.0.0-1A73E8?style=flat-square)
![ONNX Runtime](https://img.shields.io/badge/ONNX%20Runtime-TeXlet%20INT8-005CED?style=flat-square&logo=onnx&logoColor=white)
![Offline First](https://img.shields.io/badge/Mode-100%25%20Offline--First-2E7D32?style=flat-square)

一款 **100% 離線優先** 的 Android 平板手寫筆記與數學公式辨識（Handwritten Math-to-LaTeX）應用程式，靈感來自 GoodNotes、Samsung Notes 與 MyScript Notes，使用 **Kotlin** 與 **Jetpack Compose（Material 3）** 打造。

核心目標聚焦於：超低延遲 S Pen 書寫體驗、嚴格防手掌誤觸、連續捲動多頁排版、向量筆跡管理、本機快速存取，以及完全離線的手寫數學轉 LaTeX 渲染。



## 核心特色

- **超低延遲 S Pen 手寫與嚴格防手掌誤觸（Jetpack Ink API）**
  - 採用 Google 官方 `androidx.ink` 引擎（`InProgressStrokesView` 即時筆跡 + `CanvasStrokeRenderer` 完成筆跡），不自建 OpenGL 引擎。
  - 嚴格過濾 `MotionEvent`：僅允許 `TOOL_TYPE_STYLUS`（與 `TOOL_TYPE_ERASER`）繪製／擦除／套索，`TOOL_TYPE_FINGER` 專責 2D 平移與以雙指中心點為錨點的縮放。
  - 按住 S Pen 側鍵（`BUTTON_STYLUS_PRIMARY`）即時切換為筆畫橡皮擦，放開自動復原原筆刷。
  - **S Pen 懸浮功能提示與標題原地編輯**：S Pen 筆尖移至標題列或書寫工具列任一按鈕上方時，即時於下方顯示中文功能名稱（亦支援手指長按顯示）；點擊編輯器頂部筆記本名稱可直接行內重新命名（支援 `Enter`／點外儲存與 `Esc` 取消）並同步寫入資料庫。
  - **沉浸式滿版書寫、全螢幕檢視、閱讀模式與簡報雷射游標（`LaserPointerOverlay` & `LaserPointerPopover`）**：透過 `WindowInsetsControllerCompat` 自動隱藏底部導覽列與工作列；編輯器支援一鍵切換 **全螢幕** 與 **閱讀模式**（隱藏書寫工具列並鎖定畫布／公式／文字編輯防誤觸）。閱讀模式內建 Samsung Notes 風格 **雷射游標**，提供 **實心光束／中空光束／雷射光點** 與 **流動彩虹／6 色單色**（`SharedPreferences` 持久化），軌跡錨定文件世界座標並於提筆後平滑淡出，同時保留雙指縮放與防手掌誤觸。
- **平板雙欄書架（Samsung Notes One UI 風格）、格狀／清單檢視、獨立管理資料夾頁面與第一頁即時預覽（`HomeScreen` & `ManageFoldersScreen`）**
  - 採用 Samsung Notes（One UI Tablet）風格浮動四圓角 `248.dp` 左側中性導覽卡片（`HomeNavigationSidebar`，收合時切換為精簡圖示列 `HomeCollapsedNavRail`），搭配 One UI 淺／深色中性表面色階；整合「所有筆記」、「已加星號」、「書籤頁面」（跨筆記本一鍵跳轉至對應頁碼）、「資料夾」（含 `AllFolders` 與帶圓弧導線的巢狀子資料夾樹狀展開／收合）及底部「備份與還原」、版本資訊與「最近刪除」軟刪除垃圾桶（支援還原、永久刪除與清空垃圾桶）。
  - **獨立「管理資料夾」全螢幕頁面（`ManageFoldersScreen`）**：置中圓角卡片呈現根目錄與巢狀樹狀導線，支援單列建立子資料夾、重新命名、變更資料夾色彩、刪除，以及右上角「選擇」多選批次刪除模式（由最深層子資料夾依序清理）。
  - **第一頁即時內容預覽（`NotebookThumbnailManager`）**：每張筆記本卡片直接呈現第 1 頁的乾淨紙張範本／PDF、元素素材、手寫筆跡、LaTeX 公式與印刷體文字區塊預覽（`400 × 566 px` 磁碟 PNG 原子快取＋20 MB 記憶體快取，編輯返回即時更新，舊筆記本自動背景補產）。
  - **離線元素庫與自訂元素設計器（`HomeElementsLibraryContent` & `ElementDesignerScreen`）**：內建 GoodNotes 風格元素庫，支援系統向量預設（便條等）、巢狀分類管理、相簿圖片離線匯入，以及使用 Jetpack Ink 手繪透明素材的 **Element Designer**；於編輯器透過 `ElementsPopover` 置入頁面後，支援 `ElementStrokeBinder` 自動綁定元素上的手寫筆跡同步移動與縮放。
  - 右側書架頂部採開放式標題列整合膠囊搜尋框、排序切換（`最近修改`／`名稱`）與 **格狀／清單雙檢視切換**（`NotebookViewMode`：`NotebookGridCard`／`NotebookListRow`），搭配右下角新增筆記本 FAB；資料夾卡片（`FolderTileCard`／`SubfolderGridCard`）與筆記本卡片支援星號最愛切換、資料夾標籤與三點選單（移動至資料夾、重新命名、移至垃圾桶）。
- **連續多頁畫布、12 款紙張範本與左側雙欄縮圖側邊欄**
  - 採垂直連續捲動 A4 文件排版（`1000 × 1414` 頁面世界座標、柔和立體紙張陰影與頁間距），內建 **12 款向量紙張範本**（`空白頁面`、`橫線`／窄／寬、`網格`、`方格`窄／寬、`點陣`／窄／寬、`紅邊橫線`、`康乃爾`），並提供 3 欄視覺化 A4 範本選單（`PageTemplatePickerDialog`／`PageTemplatePreviewStrip`）。
  - 以 Fit-to-Width 作為 `100%` 基準，縮小時自動水平置中不飄移、放大時支援以雙指中心點為焦點自由縮放平移。
  - **左側可收合縮圖與範本側邊欄（`PageThumbnailSidebar`）**：底部提供 **`頁面` | `範本`** 分段膠囊切換；頁面模式具備非同步 `Dispatchers.Default` + 16 MB `LruCache` 縮圖快取、當前頁藍框高亮、書籤標記與篩選、指定頁碼跳轉、「選擇」多頁批次刪除與上下重排及快速插入新頁；範本模式可直接 3 欄即時預覽並套用至當前頁面。
  - **向量邊界實際裁切（`PageStrokeClipper`）**：使用 Liang-Barsky 演算法將超出白紙邊界的筆跡直接裁切刪除（進出邊界自動拆分為獨立子筆畫），不殘留隱藏線段。
- **筆刷、獨立螢光筆、多模式橡皮擦、幾何圖形辨識、文字工具（行內輸入／拆塊／自動群組）、套索選取、離線數學辨識（TeXlet Math-to-LaTeX）、中英手寫轉文字與混合辨識（`T+Σ`）**
  - **統一文具向量圖示、五款筆刷風格與獨立螢光筆解耦（獨立色票＋筆寬＋透明度＋智慧直線）**：
    - **自訂文具向量圖示（`ToolIcons`）**：全套工具列圖示統一以 `24 × 24` 視口與一致線寬設計，畫筆圖示隨目前筆刷動態呈現 **鋼筆／書法筆／原子筆／鉛筆／毛筆** 五款筆尖造型。
    - **五款客製化筆刷（`PenStyle` & `PenSettingsPopover`）**：支援 **鋼筆**、**書法筆**、**原子筆**、**鉛筆**（柔和石墨透明度與傾角陰影）、**毛筆**（寬幅壓感），各具獨立預設粗細、智慧直線開關與 `InkFileStorage` 二進位筆刷 ID 持久化。
    - **可編輯自訂色票（`InkColorPaletteSelector`）**：鋼筆預設 3 色（黑／藍／紅）、螢光筆獨立預設 5 顆柔霧色（柔黃／粉紅／薄荷綠／天空藍／薰衣草紫），搭配 **`+`** 按鈕與 `13 × 11`「色彩樣本」浮動選色器（附十六進位／RGB 直接編輯）；任一色塊再次點擊即可原地編輯，自訂色塊長按或於編輯視窗移除，全部以 `SharedPreferences` 持久化。
    - **可自訂 3 格筆寬選擇器（`StrokeThicknessSelector`）**：鋼筆（預設 `2.5 / 5.0 / 9.0`，範圍 `0.2 mm～4.0 mm`）與螢光筆（預設 `14 / 22 / 32`，範圍 `8～50`）各自獨立持久化；工具列圓點直徑即時等比縮放，再次點擊或長按開啟即時曲線預覽、滑桿、左右 `[ - ]`／`[ + ]` 微調與重設預設值。
    - **螢光筆獨立設定與智慧直線（`HighlighterSettingsPopover` & `StraightLineHighlighter`）**：再次點擊或長按螢光筆鈕開啟設定卡，含網格範本即時預覽、粗度（`8～50`）、棋盤格透明度（`15%～75%`）與「直線」開關（拖曳即時拉直並於 `±5°` 內吸附水平／垂直）。
  - **離線幾何圖形辨識與繪製停頓吸附（`ShapeRecognizer` & `ShapeStrokeBuilder`）**：
    - 100% 純 Kotlin 離線單筆幾何辨識，支援 **直線（`±5°` 水平／垂直吸附）**、**三角形**、**矩形／正方形**、**圓形／橢圓** 與 **五角星（一筆五芒星或十頂點外框）**。
    - 提供專屬 **`幾何圖形辨識`** 工具（提筆自動規整並觸發輕觸震動回饋）與 **Draw & Hold（450 ms 停頓吸附）**（鋼筆與圖形工具皆適用，直線吸附後可繼續拖曳微調終點），並輸出為標準 Jetpack Ink `Stroke`（完整相容筆刷樣式、橡皮擦、套索、Undo/Redo 與持久化）。
  - **多模式橡皮擦（`InkEraserEngine` & `EraserSettingsPopover`）**：再次點擊或長按橡皮擦鈕可切換 **整筆擦除**（`androidx.ink.geometry` 相交查詢）或 **局部擦除**（精準切分並保留壓感與筆刷重建向量筆跡）、3 段大小（`12 / 24 / 44` 世界單位，搭配縮放同步的灰色半透明圓形游標）、**僅擦除螢光筆**開關及 **清除整頁**，並搭配每頁獨立 Undo / Redo 堆疊。
  - **畫布文字工具、字詞拆塊與鄰近自動群組（`InlineTextEditorHelper`、`TextUnitSplitter` & `TextBlockGroupManager`）**：
    - 書寫工具列內建 **`文字工具`**（`ToolType.TEXT` / `TextToolIcon`），點擊頁面任意位置即可原地行內輸入文字或 `$ ... $` 行內公式，附浮動字級／色票操作列（`InlineTextEditorActionBar`）；公式與文字區塊的 `BlockFloatingActionBar` 亦支援一鍵調色與 **`拆分字詞`**。
    - 採 MyScript Notes 風格獨立字詞拆塊（`TextUnitSplitter`）：中文單字、英文單詞／數字與 `$ ... $` 公式自動拆為可單獨圈選拖曳的 `TextBlock`，並透過 `TextBlockGroupManager` 在拖曳貼近或同列對齊時自動連結成群組（輕點整組選取同步搬移／縮放／調色，亦支援 **`取消群組`**；套索仍可隨時抽出單字）。
  - **套索選取、四角等比縮放、跨元素剪貼簿與即時樣式修改（`LassoSelectionManager`、`SelectionCornerHandlesOverlay`、`StrokeClipboard`、`BlockFloatingActionBar` & `LassoStylePopover`）**：
    - 套索支援同時框選 **手寫筆跡、公式區塊與文字區塊**，點擊或框選單一公式／文字區塊時亦會顯示專屬 `BlockFloatingActionBar`（剪下／複製／貼上／編輯／刪除）。
    - 浮動操作列採精簡純符號設計（S Pen 懸停顯示功能名稱），提供 **剪下**、**複製**、**貼上**（透過 `StrokeClipboardStore` 與 `BlockClipboardStore` 支援筆跡／公式／文字跨頁與跨筆記本貼上，亦支援頂部工具列一鍵貼上與空白處輕點就地貼上）、**變更模式（即時預覽修改選取筆畫顏色與粗細，保留原筆刷與透明度並單步 Undo）**、**`Σ` 公式**、**`T` 文字**、**`T+Σ` 混合** 與 **刪除**。
    - **四角等比縮放控制點（`SelectionCornerHandlesOverlay` & `SelectionResizeTransform`）**：選取框四角提供圓形拖曳控制點，支援以 S Pen 或手指繞對角錨點即時等比縮放（`0.25x`～`4.0x` 且限縮於 A4 紙面內）並寫入單步 Undo；點擊選取框外任意處即時取消選取，框內拖曳則零延遲同步平移所有選取元素。
  - **離線數學公式辨識與非破壞性公式預覽卡（`TexletOnnxMathRecognizer` & `MathConversionPreviewCard`）**：內建 **TeXlet**（`PP-FormulaNet_plus-S` QAT INT8 ONNX，約 `21.6 MB`，732 個完整 LaTeX 原子詞表，UniMER-1M + HME100K 手寫微調）作為主要引擎，採用批次 KV-Cache **Beam Search（`beamWidth = 4`）** 回傳最佳結果與最多 3 個候選公式（缺檔時依序降級至 `Pix2TextOnnxMathRecognizer` → `MockMathRecognizer`）。辨識完成先於選取框旁彈出懸浮預覽卡（顯示 `JLatexMathDrawable` 即時渲染、信心度、**候選公式切換列 `MathCandidatesPickerRow`** 與展開編輯 LaTeX 語法），確認後可選擇 **替換**、**保留兩者** 或 **取消**；並結合 `StrokeColorAnalyzer` 與 `LatexDrawableRenderer.normalizeColorMacros` 保留原手寫色彩，無框融合渲染至筆記紙面。
  - **離線中英自動手寫轉文字、混合內容辨識（`T+Σ`）與緊密尺寸同步（`DigitalInkTextRecognizer`、`MixedContentSegmenter`、`InlineMathTextView` & `TextBlockSizeEstimator`）**：
    - 整合 Google ML Kit Digital Ink Recognition `19.0.0`（支援 16 KB ELF 對齊），採自由畫布向量辨識（`(x, y, t)` 單調時間戳正規化並自動過濾螢光筆）與 **`中英自動`（`AUTO`）雙模型辨識**（並行結合 `zh-Hani-TW` 與 `en-US`）。
    - **`T+Σ` 混合文字與行內公式模式（`MixedContentSegmenter` & `MixedConversionPreviewCard`）**：自動將同行手寫由左至右幾何分群為文字與數學區段，並行辨識後組裝為 `$ ... $` 行內公式語法並保留原手寫多色；預覽卡支援逐段一鍵切換「文字／公式」即時重辨識與編輯 `$ ... $` 語法，畫布與縮圖由 `InlineMathTextView` 與 `PageThumbnailRenderer` 基線對齊渲染。
    - **緊密邊界估算與實測同步（`TextBlockSizeEstimator`）**：新建、編輯與渲染純文字或混合公式區塊時自動估算並同步實際 Compose 排版尺寸（不新增多餘 Undo 紀錄），讓選取框、縮放控制點與點擊命中區緊貼內容。
- **選配 AI 證明批改／解釋／驗算（MVP 1，預設維持離線示範）**
  - **使用者手動點擊才連網**：既有筆記與離線 TeXlet / ML Kit 辨識完全不受影響；APK、Gradle 與 `BuildConfig` **不寫入任何 API Key**，所有呼叫一律經由獨立 `backend/` FastAPI 代理（預設支援 Google Gemini API，亦相容 OpenAI／OpenRouter／Ollama）。
  - **Set-of-Mark 行號標記與數學證明痛點分類**：`AiTutorLineGrouper` 複用 `MixedContentSegmenter.groupIntoVisualLines()` 並防止分式、大型 `∑`／`∫`、上下限與矩陣誤拆行；`StrokeBitmapRenderer.renderMarkedLinesForAiBitmap()` 產生保留原色與螢光筆的高解析白底圖，於左側繪製紅字 `L1`, `L2`, ...。明確區分 `CALCULATION`、`LOGIC_GAP`（跳步）、`MISSING_HYPOTHESIS`（漏驗前提）、`QUANTIFIER_ERROR`（量詞順序錯）、`SYMBOL_MISREAD`（手寫誤讀）與 `COUNTEREXAMPLE`（反例）。
  - **批改卡片、`Show on page` 定位與 `Keep` 離線釘選**：`TutorFeedbackCard` 支援 `SafeLatexView` 自動等比縮放與安全降級（解析失敗不崩潰）、**「定位」**（1.5 秒平滑淡出紅色半透明高亮框）與 **「釘選」**（直接轉為 `RichTextMathBlock.toTextBlock()` 存入既有 `{pageId}.text.json`，零資料庫 Migration，自動支援 Undo/Redo 與 ZIP 備份）；首次點擊跳出隱私說明，內建 **`AiTutorSettingsDialog`** 支援測試 `GET /health` 與免重啟熱切換後端網址（留空即切回 `OfflineMockAiTutorClient` 離線示範模式）。
- **本機原子持久化、一鍵 ZIP 備份還原與 PDF 規劃**
  - 使用 **Room（SQLite + KSP，v4 含 `MIGRATION_1_2`、`MIGRATION_2_3`、`MIGRATION_3_4`，不啟用破壞性遷移）** 管理巢狀資料夾、筆記本（最愛、歸屬資料夾、軟刪除狀態）、12 款頁面範本、排序與書籤狀態。
  - **一鍵本機 ZIP 備份與還原（`LocalBackupManager`）**：透過 Android SAF 匯出／還原 `MyNotes_Backup_yyyyMMdd_HHmm.zip`（匯出前執行 `PRAGMA wal_checkpoint(FULL)`，刻意排除可重建的 `thumbnails/` 快取），還原時於暫存區防禦 Zip Slip 與驗證 `backup_manifest.json` 後原子覆蓋、清除縮圖快取並更新還原時間戳記。
  - 每頁筆跡以 `androidx.ink:ink-storage` 編碼保存於 `context.filesDir/strokes/{pageId}.ink`，公式區塊與印刷文字區塊分別保存於 `{pageId}.math.json` 與 `{pageId}.text.json`，元素區塊保存於 `{pageId}.elements.json`，第一頁縮圖快取於 `context.filesDir/thumbnails/notebook_{notebookId}.png`，皆採 `.tmp` + `fd.sync()` + 原子重新命名寫入，並支援 500ms 防抖、切頁、返回與 `ON_PAUSE` 自動存檔。
  - Phase 5 將整合 Android 原生 `PdfRenderer`（匯入 PDF 作為頁面底圖）與 `PdfDocument`（平面化 PDF 匯出）。



## 技術棧

| 類別 | 技術 / 套件 |
| --- | --- |
| 語言與 UI | Kotlin `2.5.0`、Jetpack Compose（BOM `2026.12.00`、Material 3）、Material `1.14.0`、Coroutines `1.11.0`、`minSdk = 26`、`targetSdk = 37` |
| 建置系統 | AGP `9.5.3`（內建 Kotlin）、Gradle `9.9.4`、KSP `2.3.15` |
| 手寫與墨水引擎 | `androidx.ink:*:1.0.0`（`ink-authoring`、`ink-brush`、`ink-strokes`、`ink-geometry`、`ink-rendering`、`ink-storage` 等）、`androidx.graphics:graphics-path:1.1.0` |
| 本機資料庫 | Room `2.8.5`（KSP + Room Gradle Plugin，Schema 匯出至 `app/schemas/`） |
| 離線數學 OCR | `com.microsoft.onnxruntime:onnxruntime-android:1.32.0` + **TeXlet**（`PP-FormulaNet_plus-S` INT8 ONNX，732 LaTeX 原子詞表；Pix2Text MFR 1.5 備援） |
| 離線手寫轉文字 | `com.google.mlkit:digital-ink-recognition:19.0.0`（16 KB ELF 對齊，`AUTO` 中英自動／`ZH_HANI_TW`／`EN_US`） |
| LaTeX 渲染 | `ru.noties:jlatexmath-android:0.2.0` |
| 選配 AI 證明輔導 | `okhttp:5.5.1`、`kotlinx-serialization-json:1.13.0`、獨立 `backend/` FastAPI 代理（Gemini API 預設／OpenAI 相容；App 內零金鑰） |
| PDF 引擎 | Android 原生 `PdfRenderer` / `PdfDocument` |
| 16 KB 頁面相容 | `jniLibs.useLegacyPackaging = false`，全部 64 位元 `.so` 均通過 16 KB ZIP 與 ELF `PT_LOAD` 對齊 |

---

## 專案架構（MVVM + Clean Architecture）

```text
app/src/main/java/com/example/mynotes/
├── data/
│   ├── local/          # AppDatabase (Room v4)、Entities (Folder / Notebook / Page)、DAOs、InkFileStorage (.ink)、MathBlockFileStorage (.math.json)、TextBlockFileStorage (.text.json)、ElementBlockFileStorage (.elements.json)、ElementLibraryStorage、NotebookThumbnailManager、LocalBackupManager（WAL checkpoint + SAF ZIP 備份還原）、PenPreferences、StrokeThicknessPreferences、InkColorPalettePreferences、EraserPreferences、HighlighterPreferences、LaserPointerPreferences、AiTutorPreferences
│   └── repository/     # NotebookRepositoryImpl（協調 Room 交易與檔案原子存取）
├── domain/
│   └── model/          # 領域模型（Folder、Notebook、NotePage、BookmarkedPageSummary、PageTemplate、MathBlock、TextBlock / ColoredTextSpan、RichTextMathBlock / InlineMathContentParser、ElementAsset / ElementCollection / ElementBlock、ToolType）
├── engine/
│   ├── ai/             # 選配 AI 證明輔導（AiTutorLineGrouper、AiTutorModels、AiTutorClient、HttpAiTutorClient、OfflineMockAiTutorClient）
│   ├── elements/       # BuiltinElementPresets（離線向量預設）、ElementStrokeBinder（元素與筆跡索引綁定）
│   ├── ink/            # InkToolManager、PenStyle、StrokeEraser、InkEraserEngine、StraightLineHighlighter、LaserPointer、LassoSelectionManager、SelectionResizeTransform、StrokeColorAnalyzer、StrokeClipboard / BlockClipboardStore、PageStrokeClipper、UndoRedoManager、CanvasViewportTransform、DocumentLayout、PageTemplateRenderer、PageThumbnailRenderer / PageThumbnailCache
│   ├── shape/          # ShapeRecognizer（離線純 Kotlin 幾何圖形辨識）、ShapeStrokeBuilder（向量筆跡建構）
│   ├── ocr/            # StrokeBitmapRenderer、TexletOnnxMathRecognizer、TexletImagePreprocessor、TexletAtomTokenizer、MathImagePreprocessor、Pix2TextOnnxMathRecognizer、ByteLevelBpeTokenizer、MathLatexPostProcessor、LatexDrawableRenderer、MockMathRecognizer、DigitalInkTextRecognizer、MixedContentSegmenter
│   └── pdf/            # PdfEngineContract（Phase 5 原生 PDF 匯入與匯出）
└── ui/
    ├── theme/          # Material 3 One UI 中性淺／深色色彩階層與字體主題
    ├── components/     # 共用視覺化元件（PageTemplatePickerDialog、PageTemplatePreviewStrip、PageTemplatePreviewCard）
    ├── home/           # 平板雙欄書架主畫面（HomeScreen、HomeNavigationSidebar / HomeCollapsedNavRail、HomeViewModel、ManageFoldersScreen、HomeElementsLibraryContent、ElementDesignerScreen）
    ├── editor/         # 多頁編輯器（EditorScreen、EditorViewModel、InkCanvasContainer、FinishedStrokesView、PageThumbnailSidebar、ToolIcons、PenSettingsPopover、StrokeThicknessSelector、InkColorPaletteSelector、EraserSettingsPopover、HighlighterSettingsPopover、LaserPointerOverlay、LaserPointerPopover、LassoStylePopover、BlockFloatingActionBar、ElementsPopover、ElementBlockOverlay、SelectionCornerHandlesOverlay、MathConversionPreviewCard、TextConversionPreviewCard、MixedConversionPreviewCard、TutorFeedbackCard / TutorFeedbackFormatter / AiTutorSettingsDialog、MathBlockOverlay、TextBlockOverlay、InlineMathTextView、InlineTextEditorHelper、TextBlockSizeEstimator、TextUnitSplitter、TextBlockGroupManager）
    └── MyNotesApp.kt   # Compose Navigation（Home <-> Editor）
backend/                # 獨立 FastAPI 代理後端（main.py、prompts.py、schemas.py、.env.example、README.md）
```

---

## 離線 Math OCR 模型設定

本專案預設整合 **TeXlet**（`PP-FormulaNet_plus-S` 蒸餾與 QAT INT8 量化，約 `21.6 MB`，針對 UniMER-1M + HME100K 手寫數學微調）ONNX 推論管線，模型與設定檔放置於 `app/src/main/assets/math_ocr_texlet/`：

- `encoder.onnx`（約 `16.0 MB`，輸入 `pixel_values`: `float32 [B, 1, 384, 384]`；輸出 Cross-Attention KV `cross_k_0..1`、`cross_v_0..1`）
- `decoder.onnx`（約 `5.5 MB`，輸入 `input_ids`: `int64 [B, 1]` + `past_k_0..1` / `past_v_0..1` + `cross_k_0..1` / `cross_v_0..1`；輸出 `logits`: `float32 [B, 732]` + `present_k_0..1` / `present_v_0..1`）
- `tokenizer_meta.json`（732 個完整 LaTeX 原子詞表）、`onnx_meta.json`、`preprocess.json`、`config.json`

> 首次在裝置上初始化時，App 會將 `.onnx` 權重串流複製至 `context.noBackupFilesDir/math_ocr_texlet/` 並直接由檔案路徑建立 `OrtSession`，避免 JVM Heap 峰值配置過高；若 `assets/math_ocr_texlet/` 缺少模型檔，會自動依序降級至 `Pix2TextOnnxMathRecognizer`（`assets/math_ocr/`）與 `MockMathRecognizer`。



## 開發進度

完整分階段任務請參閱 [AGENTS.md](AGENTS.md)，詳細版本演進紀錄請參閱 [Versions.md](Versions.md)。



## 建置與測試

### 環境需求
- Android Studio（內建 JDK 17+ / JBR）
- Android SDK（`minSdk = 26`、`targetSdk = 37`、`compileSdk = 37.1`）

### 常用指令（Windows PowerShell）

```powershell
# 建置 Debug APK
.\gradlew.bat :app:assembleDebug

# 執行本機單元測試
.\gradlew.bat :app:testDebugUnitTest
```

### 選配：啟動 AI 證明輔導代理後端（`backend/`）
詳見 [backend/README.md](backend/README.md)。App 未設定網址時自動維持離線示範模式（`OfflineMockAiTutorClient`）。

```powershell
cd backend
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
Copy-Item .env.example .env  # 填入 GEMINI_API_KEY 與模型名稱（切勿提交 .env）
uvicorn main:app --reload --host 0.0.0.0 --port 8000
```

實體平板透過 USB 測試時，另開終端機執行並於 App 內「AI 助教後端設定」填入 `http://127.0.0.1:8000`（Android 模擬器填入 `http://10.0.2.2:8000`）：

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8000 tcp:8000
```
