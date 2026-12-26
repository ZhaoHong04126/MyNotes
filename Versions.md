# 版本歷史（Version History）

本文件記錄 **MyNotes** 自專案初始化以來的完整版本演進（對應 `app/build.gradle.kts` 之 `versionName` 與 Git 提交紀錄）。

---

## Unreleased（`v0.37.1` 後續開發）— 2026-12-27
**MVP 1：大學數學系「AI 證明批改／解釋／驗算（Tutor）」核心功能、獨立 Gemini FastAPI 代理與後端設定對話框**

> 注：`app/build.gradle.kts` 之 `versionName` 維持 **`0.37.1`**（尚未升版），未修改 `applicationId` 或 Room Schema v4。

### 新增
- **網路權限與依賴（`AndroidManifest.xml`、`libs.versions.toml`、`build.gradle.kts`、`app/build.gradle.kts`）**：
  - 新增 `INTERNET` 權限、`okhttp` `5.5.1`、`kotlinx-serialization-json` `1.13.0` 與 `kotlin-serialization` plugin（Kotlin `2.5.0`）。
  - 新增 Debug 專用 `app/src/debug/AndroidManifest.xml` 與 `network_security_config.xml`，僅對 `10.0.2.2`、`127.0.0.1`、`localhost` 開放明文 HTTP，Release 維持禁止明文。
- **行分群與 Set-of-Mark 高解析標記圖**：
  - `MixedContentSegmenter.kt` 將 `groupIntoVisualLines` 抽出為 `internal` helper（既有行為不變）。
  - 新增 `engine/ai/AiTutorLineGrouper.kt`：防分式／大型 `∑`、`∫`／上下限／矩陣誤拆行，保留原始 `pageStrokeIndices` 並支援平行呼叫本地 OCR 填寫 `localTranscript`（單行失敗留空、丟棄 `MockMathRecognizer` 假公式）。
  - `StrokeBitmapRenderer.kt` 保留 `renderToOcrBitmap()` 不動，新增 `renderMarkedLinesForAiBitmap()`（保留原色與螢光筆、白底左側紅字 `L1`, `L2`... 標籤與淡分隔線）及 `encodeBitmapToPngBase64()`。
- **資料模型、離線示範與 HTTP 客戶端（`engine/ai/`、`data/local/`）**：
  - 新增 `AiTutorModels.kt`（`@Serializable`、`snake_case` wire schema、`TutorMode`、`ProofIssueType`）、`AiTutorClient.kt`、`OfflineMockAiTutorClient.kt`（含逐點收斂反例 $f_n(x) = n \cdot \mathbf{1}_{(0,1/n)}(x)$ 且符合 `JLaTeXMath 0.2.0` 限制）、`HttpAiTutorClient.kt`（含 `GET /health` 連線檢查 `AiTutorHealthResult`）與 `AiTutorPreferences.kt`。
  - `MyNotesApplication.kt` 支援 `updateAiTutorBackendUrl()` 熱切換 `aiTutorClient`（留空安全降級至 `OfflineMockAiTutorClient`）。
- **編輯器 UI、`Show on page`、`Keep` 與設定對話框（`ui/editor/`）**：
  - 套索操作列加入「`批改`」、「`解釋`」、「`驗算`」（可橫向捲動）及首次使用隱私說明對話框。
  - 新增 `TutorFeedbackCard.kt`（`SafeLatexView` 透過 `BoxWithConstraints` 自動等比縮放寬公式並於解析失敗時降級等寬純文字）、`TutorFeedbackFormatter.kt`（`Keep` 轉為 `$ ... $` 混排 `RichTextMathBlock.toTextBlock()` 存入 `{pageId}.text.json`，完整支援 Undo/Redo 與 ZIP 備份）。
  - 新增 `AiTutorSettingsDialog.kt`（`rememberTextFieldState`，支援快速填入模擬器／離線示範、即時測試 `/health` 與免重啟套用）。
  - `FinishedStrokesView.kt` 與 `InkCanvasContainer.kt` 新增 1.5 秒平滑淡出的紅色半透明高亮框（鎖定頁面座標與縮放）。
- **獨立 FastAPI 代理後端（`backend/`）**：
  - 新增 `requirements.txt`、`.env.example`、`schemas.py`、`prompts.py`（繁體中文、`L1`/`L2` 嚴格錨定、`symbol_misread` 提示、`JLaTeXMath 0.2.0` 禁用語法清單）、`main.py`（預設支援 **Google Gemini API** `GEMINI_API_KEY` OpenAI 相容端點，亦相容 `LLM_API_KEY` / `OPENROUTER_API_KEY`，`json_schema` 遇 400 自動退回 `json_object` 並清洗越界 `line_id`）及 `README.md`。
  - `.gitignore` 新增 `.env` 與 `backend/.env` 防止誤提交金鑰。
- **單元測試**：新增 `AiTutorLineGrouperTest`、`AiTutorModelsSerializationTest`（含 `AiTutorHealthResult`）、`TutorFeedbackFormattingTest`、`EditorViewModelTutorIntegrationTest`，共 **144 / 144** 通過。

### 變更
- **`engine/ink/PageThumbnailRenderer.kt`**：將 `PageThumbnailCache` 內部由 `android.util.LruCache` 改為執行緒安全且相容本機 JVM 測試的 access-ordered `LinkedHashMap`。
- **`engine/ai/AiTutorLineGrouper.kt`**：改用 Kotlin 2.5 `val [penIndexed, highlighterIndexed] = validIndexed.partition { ... }`。

---

## v0.37.1 — 2026-12-26 (`ba980d4`)
**主題色彩別名清理、控制流程簡化與註解拼寫修正**

- **`ui/theme/Color.kt`**：移除已不再使用的舊版色彩別名（`PaperCream`、`PaperSurface`、`PaperSurfaceVariant`、`SlateCharcoal`、`SlateSurfaceDark`、`SlateSurfaceVariantDark`）。
- **`ui/home/HomeScreen.kt`**：將開啟 `ManageFoldersScreen` 時的 early `return` 改寫為結構化 `if / else` 分支；修正 KDoc 與註解拼寫（`open top` → `open-top`、`guide lines` → `guidelines`）。
- **`ui/home/ManageFoldersScreen.kt`**：修正 KDoc 與註解拼寫（`guide lines` → `guidelines`）。
- **版本更新**：`app/build.gradle.kts` 之 `versionName` 更新至 **`0.37.1`**；`README.md` 版本徽章同步更新。

---

## v0.37.0 — 2026-12-26 (`586e867`)
**Samsung Notes（One UI 平板）風格書架改版、獨立「管理資料夾」頁面、格狀／清單雙檢視與中性淺深色主題**

### 新增
- **獨立「管理資料夾」全螢幕頁面（`ui/home/ManageFoldersScreen.kt`）**：
  - 採用置中圓角白色卡片與柔和 One UI 背景，完整呈現根目錄 `資料夾` 列與帶圓弧導線（curved guidelines）的巢狀樹狀子資料夾。
  - 每列支援點擊選單（`建立子資料夾`／`重新命名`／`刪除`／`變更資料夾色彩`），底部提供 `+ 建立資料夾` 快捷列，右上角 `選擇` 可切換多選批次刪除模式。
- **「所有資料夾」檢視與格狀／清單雙檢視模式（`HomeViewModel.kt` & `HomeScreen.kt`）**：
  - `HomeNavDestination` 新增 `AllFolders`，同步追蹤 `rootFolderCount`、`uncategorizedCount` 與 `allFoldersItemCount`。
  - 新增 `NotebookViewMode`（`GRID` 格狀檢視／`LIST` 清單檢視）與 `toggleViewMode()`，書架支援 `NotebookGridCard` 與 `NotebookListRow` 即時切換。
  - `FolderTreeNode` 新增 `isLastSibling` 與 `ancestorLines` 供左側欄與管理頁面繪製連續樹狀導線；`createFolder` 支援 `navigateToFolder` 參數，並新增 `deleteFolders(folderIds)` 由最深層子資料夾依序刪除。

### 變更
- **書架 UI 全面重構（`ui/home/HomeScreen.kt`）**：
  - 左側導覽欄升級為浮動四圓角 `248.dp` 中性卡片（`HomeNavigationSidebar`），收合時改以 `HomeCollapsedNavRail` 精簡圖示欄呈現，搭配開放式頂部標題／膠囊搜尋／排序／檢視切換列（`HomeTopSearchSortBar`）、`FolderTileCard`／`SubfolderGridCard` 與右下角新增筆記本 FAB。
- **One UI 中性淺／深色主題階層（`ui/theme/Color.kt` & `Theme.kt`）**：
  - 導入 `OneUiLight*` 與 `OneUiDark*` 中性表面色階（避免預設 Material 淡紫底色），完整對應 `surfaceContainerLowest..Highest`、`outline`、`outlineVariant` 與 `secondaryContainer` 選中膠囊色。
- **建置維護（`8c52b29`）**：於 `settings.gradle.kts` 加上 `@file:Suppress("UnstableApiUsage")`。
- **版本更新**：`app/build.gradle.kts` 之 `versionName` 更新至 **`0.37.0`**。

---

## v0.36.2 — 2026-12-24 (`6507e66`)
**還原備份後自動更新筆記本與頁面時間戳記**

- **`data/local/LocalBackupManager.kt`**：
  - 建構子改用 `context.applicationContext` 取得 `filesDir`、`cacheDir` 與 `databaseFile`，避免保留 Activity Context 參考。
  - 新增 `touchRestoredTimestamps` 回呼與 `updateRestoredTimestamps()`：還原完成後以單一 SQLite 交易將 `notebooks.updated_at` 與 `pages.updated_at` 更新為匯入當下時間並執行 `checkpointWal()`，讓書架立即顯示本次還原時間。
- **`data/local/LocalBackupManagerTest.kt`**：補齊還原成功時更新時間戳記及驗證失敗不觸發更新的斷言，並抽出 `FIXED_NOW_MILLIS` 常數。
- **版本更新**：`app/build.gradle.kts` 之 `versionName` 更新至 **`0.36.2`**。

---

## v0.36.1 — 2026-12-24 (`679228a`)
**備份匯出／還原對話框與啟動器簡化**

- **`ui/home/HomeScreen.kt`**：精簡 `exportBackupLauncher` 與 `restoreBackupLauncher` 的空值檢查與呼叫流程，移除 `BackupRestoreDialog` 內非處理中狀態下多餘的 `enabled = !isBusy` 屬性。
- **版本更新**：`app/build.gradle.kts` 之 `versionName` 更新至 **`0.36.1`**。

---

## v0.36.0 — 2026-12-24 (`c6f3434`)
**資料庫安全加固、一鍵本機 ZIP 備份與還原、`AGENTS.md` 同步更新**

### 任務一：`AppDatabase` 安全加固
- 核對 `AppDatabase.kt` 之 `MIGRATION_2_3` 與 `app/schemas/com.example.mynotes.data.local.AppDatabase/3.json` 完全一致（包含 `folders` 建表與 ``PRIMARY KEY(`id`)``、`notebooks` 新增 `is_favorite` / `folder_id` 外鍵 `ON DELETE SET NULL` / `is_trashed` 及 `index_notebooks_folder_id` 索引）。
- 移除 `.fallbackToDestructiveMigration(dropAllTables = true)`，防止 Schema 異常時靜默清空使用者筆記資料表。
- 新增 `closeInstance()` 安全關閉與釋放單例連線，並新增 `checkpointWal()` 執行 `PRAGMA wal_checkpoint(FULL)` 以確保 WAL 變更完整刷入主資料庫檔。

### 任務二：一鍵本機 ZIP 備份與還原（`data/local/LocalBackupManager.kt`）
- 新增 `LocalBackupManager`，所有 I/O 嚴格於 `Dispatchers.IO` 執行並透過 Android SAF（`CreateDocument` / `OpenDocument`、`application/zip`）存取，免額外儲存權限。
- 備份檔命名 `MyNotes_Backup_yyyyMMdd_HHmm.zip`，內含 `backup_manifest.json`（`schemaVersion = 4`、`appVersion`、`createdAtMillis`）、先執行 WAL checkpoint 的 `database/mynotes.db`、`files/strokes/`、`files/elements/` 與 `files/pdfs/`（若存在），刻意排除可重建之 `thumbnails/` 及 `.tmp` 暫存檔。
- 還原流程解壓至 `context.cacheDir/restore_staging/`，嚴格檢查每個 `ZipEntry` 防禦 Zip Slip 路徑穿越攻擊，驗證 `backup_manifest.json`（含 `schemaVersion` 上限檢查）與 `database/mynotes.db` 皆有效後，關閉 `AppDatabase`、清除 `-wal` / `-shm` / `-journal` 殘留檔，原子覆蓋資料庫與內容資料夾並清空 `thumbnails/` 快取。
- **`HomeScreen.kt` / `MyNotesApp.kt`**：於左側導覽欄底部版本號上方新增「備份與還原」入口，點擊開啟 Material 3 對話框（含「匯出本機備份 (.zip)」、「從備份還原」與二次確認警告「將覆蓋目前所有筆記」），處理中顯示 `CircularProgressIndicator` 防重複點擊；還原成功提示「還原完成，即將重新載入」並安全重啟程序避免舊狀態殘留。
- 新增單元測試 `LocalBackupManagerTest.kt`：驗證清單 JSON 編解碼、檔名格式、WAL checkpoint 呼叫與 `thumbnails/` 排除、還原覆蓋與快取清除、缺少 `mynotes.db`、較高 `schemaVersion` 與惡意 `../` 路徑穿越拒收且保留原檔。

### 任務三：同步更新 `AGENTS.md` 與版本紀錄
- 更新 `AGENTS.md` 技術棧（`targetSdk = 37`、Kotlin `2.5.0`、Gradle `9.9.4`、Compose BOM `2026.12.00`、Room `2.8.5` v4）、離線 OCR 架構（TeXlet QAT INT8 21.6 MB 為主、Pix2Text 為備援、`MockMathRecognizer` 為保底、ML Kit Digital Ink `19.0.0` 中英雙模型與 `MixedContentSegmenter`）、完整目錄樹（補齊 `engine/shape/`、`engine/elements/`、元素庫與 `LocalBackupManager`）及 v0.34.x+ 程式碼規範（`TextFieldState`、`SliderState`、禁用 `toImmutable()`、`modifier` 為首位選填參數）。
- **版本更新**：`app/build.gradle.kts` 之 `versionName` 更新至 **`0.36.0`**（未修改 `applicationId`）；`README.md` 版本徽章同步更新。

---

## v0.35.1 — 2026-12-23 (`40c46d7`)
**單元測試（`app/src/test/`）IDE 警告清理、多重錢號字串插值與命名一致性**

- **`InkEngineUnitTest.kt`**：改用中括號解構 `for ([_, colorArgb] in InkColorPalette.PRESET_STUDY_COLORS)` 與 `val [h, s, v] = InkColorPalette.argbToHsv(colorArgb)`；修正註解文法 `independent from` → `independent of`；變數 `snappedHoriz` → `snappedHorizontal`（保留刻意測試無效十六進位的 `"ZZZZZZ"`）。
- **`LaserPointerTest.kt`**：將含底線的區域變數 `after4_5s` 重新命名為 `after4500ms`。
- **`MixedContentAndInlineMathTest.kt`**：L42、L65 改用 Kotlin 多重錢號插值語法 `$$"..."` 並移除無作用的 `.replace("\\$", "$")`；L154、L196、L250 將最後一筆未再讀取新值的 `idx++` 改為 `idx`；L220 註解 `mid bar` → `middle bar`。
- **`ShapeRecognizerTest.kt`**：`outlineVerts` → `outlineVertices`；移除 `sampleEllipse` 始終為 `64` 的參數 `steps`，改為區域常數 `val steps = 64`。
- **`TextUnitSplitterTest.kt`**：L32、L35、L43 改用 `$$"..."` 多重錢號插值語法，消除 `\$` 跳脫提示（9 項）。
- **版本更新**：`app/build.gradle.kts` 之 `versionName` 更新至 **`0.35.1`**；`README.md` 版本徽章同步更新。

---

## v0.35.0 — 2026-12-23 (`4b7000f`)
**`engine/ocr/` 層與 `AndroidManifest.xml` 全量 IDE 警告清理、Kotlin 2.5 解構與 KTX 化**

- **`AndroidManifest.xml`**：移除未使用的 `xmlns:tools="http://schemas.android.com/tools"` 命名空間宣告。
- **`ByteLevelBpeTokenizer.kt`**：位置解構改用中括號 `for ([tokenAny, idAny] in vocabObj)`；將 `val c = input[pos++]` 移入 `when` 條件中。
- **`DigitalInkTextRecognizer.kt`**：改用 `nonHighlighterStrokes.ifEmpty { strokes }`；位置解構改用 `val [resolvedLanguage, downloadedNow]`；`ModelReadiness` 補上具名布林參數；`close()` 中 `runCatching { recognizer.close() }` 改為 `try/catch (_: Throwable)`，消除未使用回傳值警告。
- **`LatexDrawableRenderer.kt`**：移除正則表達式多餘跳脫 `\]` → `]`；改用 KTX `createBitmap(width, height)`。
- **`MathImagePreprocessor.kt`**：位置解構改用 `val [cropX0, cropY0, cropW, cropH]`；兩處移除冗餘變數 `val gOffset = planeSize`，改為直接使用 `planeSize`。
- **`MathLatexPostProcessor.kt`**：`scriptSpaceRegex` 改為 `\s*([_^])\s*`；兩處迴圈改用中括號位置解構 `for ([pattern, replacement] in ...)`。
- **`MixedContentSegmenter.kt`**：`mapNotNull { [idx, stroke] -> }`；註解 `multi-part` → `multipart`；移除 `GlyphAtom` 未使用的 `centerY`；移除 `buildOverlapAtoms` 始終為 `0f` 的參數 `overlapTolerance`；`detectEqualsSign` 改用 `for ([strokes] in atoms)` 與 `val [s0, s1] = strokes`。
- **`Pix2TextOnnxMathRecognizer.kt`**：移除未使用的迴圈變數 `step`，改為 `while (decodedStepCount < effectiveMaxNewTokens)`；註解 `multi-dimensional` → `multidimensional`；調整 L25–L26 KDoc 格式以冒號取代外層括號，消除文法檢查誤報。
- **`StrokeBitmapRenderer.kt`**：移除未使用常數 `TARGET_OUTPUT_HEIGHT_PX`；改用 `penStrokes.ifEmpty { selectedStrokes }`；兩處改用 KTX `createBitmap(...)`。
- **`TexletImagePreprocessor.kt`**：移除多餘初始化 lambda `{ PAD_FILL }` 與未使用的 `const val PAD_FILL = 0f`；L53 註解 `[0f..255f]` → `[0f, 255f]`。
- **`TexletOnnxMathRecognizer.kt`**：改用 `validCandidates.ifEmpty { fallbackCandidates }`；移除冗餘 `val pastLen = step`；兩處迴圈改用解構宣告 `for ([tokenId, logProb] in topTokens)` 與 `for ([bIdx, parent, tokenId, newLogProbSum, newStepCount] in expansions)`。
- **版本更新**：`app/build.gradle.kts` 之 `versionName` 更新至 **`0.35.0`**。

---

## v0.34.283 — 2026-12-23 (`7eade55`、`2d9bbf7`、`1f338fd`)
**`ui/editor/` 層全量 IDE 警告清理、Compose 狀態式 API 遷移與 Kotlin 2.5 現代化（+131 項，累計 283 項）**

> 小版本號 `283` 對應 `v0.34.152` 之後 3 次重構提交累計修正的 IDE 問題總數：`7eade55`（72 項）+ `2d9bbf7`（37 項）+ `1f338fd`（22 項）= **131 項**（`152 + 131 = 283`）。

### `7eade55` — 核心編輯器、工具列與畫布清理（72 項）
- **`BlockFloatingActionBar.kt`（4 項）**：將 `BlockFloatingActionBar` 與 `BlockColorPickerButton` 的 `modifier: Modifier = Modifier` 移為第一個選填參數；改用 `Icons.AutoMirrored.Rounded.CallSplit`；簡化為 `paletteColors.ifEmpty { ... }`。
- **`EditorScreen.kt`（3 項）**：標題列 `BasicTextField` 遷移至狀態式 `TextFieldState`（`rememberTextFieldState` + `InputTransformation` + `TextFieldLineLimits.SingleLine` + `onKeyboardAction` + `decorator`）；於 `manager.setPrimaryClip` 加上 `@Suppress("UsePropertyAccessSyntax")`；於 `snackbarHostState` 加上 `@Suppress("SpellCheckingInspection")`。
- **`EditorUiState.kt`（5 項）**：移除未使用的 `zoomScale`、`panOffset`（及 `Offset` 匯入）；簡化 `hasGroupedTextSelection` 與 `currentPageHasContent` 的冗餘 `if`；修正 KDoc `multi-page` → `multipage`。
- **`EditorViewModel.kt`（33 項）**：5 處位置解構改用 `[...]`；3 處 `for` 迴圈改用解構宣告；移除 7 個未使用函式（`resetZoom`、`toggleFullscreen`、`toggleLaserPointer`、`clearSelectedBlock`、`duplicateSelectedBlock`、`showStatusMessage`、`resolvePrintableInkColor`）；`loadThumbnail` 回傳型別改為非空 `Bitmap`；`delay` 改用 `Duration`（`.milliseconds`）；移除多餘 `super.onCleared()`；簡化 9 處冗餘 `if`（`toggleSidebar`、`selectTool`、`setReadingMode`、`applyPageSnapshot`）；修正 6 處拼寫／註解提示。
- **`ElementBlockOverlay.kt`（2 項）**：`presets.forEach` 改用 `[factor, label]` 解構；KDoc `right over` → `over`。
- **`EraserSettingsPopover.kt`（1 項）**：移除冗餘 `@OptIn(ExperimentalFoundationApi::class)` 及匯入。
- **`FinishedStrokesView.kt`（1 項）**：KDoc `multi-page` → `multipage`。
- **`HighlighterSettingsPopover.kt`（4 項）**：`Slider` 遷移至 `rememberSliderState` + `LaunchedEffect`；移除冗餘 `@OptIn(ExperimentalFoundationApi::class)`；內聯 `startX` 與 `trackLeft`。
- **`InkCanvasContainer.kt`（5 項）**：調整 `modifier` 為第一個選填參數；移除未讀取賦值 `currentDragDeltaLocal = Offset.Zero`；2 處 `for` 改用 `[...]` 解構；`InkCanvasHostView` 覆寫並於 `ACTION_UP` 呼叫 `performClick()`。
- **`InkColorPaletteSelector.kt`（4 項）**：移除未使用的 `slotIndex` 參數（同步更新 `EditorScreen.kt` 呼叫處）；移除冗餘 `@OptIn(ExperimentalFoundationApi::class)`；`val [selRow, selCol]` 解構；`CompactColorField` 遷移至狀態式 `BasicTextField` 搭配 `InputTransformation` 與雙向同步。
- **`InlineMathTextView.kt`（1 項）**：移除冗餘 `@OptIn(ExperimentalLayoutApi::class)` 及匯入。
- **`InlineTextEditorHelper.kt`（1 項）**：KDoc `cancelled` → `canceled`。
- **`LaserPointerOverlay.kt`（5 項）**：補上 `LaserPointerColorMode` 匯入以解析 4 處 KDoc 連結警告；註解 `mid glow` → `mid-glow`。
- **`LaserPointerPopover.kt`（3 項）**：`SINGLE_COLOR_PRESETS.forEach` 改用 `[colorArgb, nameZh]` 解構；移除冗餘 `@OptIn(ExperimentalFoundationApi::class)`；內聯 `startX`。
- 其他一併納入該提交之檔案：新增 `.idea/inspectionProfiles/Project_Default.xml` 與 `TEST_CHECKLIST_v0.34.md`。

### `2d9bbf7` — 浮動面板、覆蓋層與文字區塊輔助清理（37 項）
- **`LassoStylePopover.kt`（1 項）**：`Slider` 遷移至 `key(range) { rememberSliderState(...) }` + `LaunchedEffect`。
- **`MathBlockOverlay.kt`（1 項）**：將 `MathBlockOverlayLayer` 的 `modifier` 移為第一個選填參數。
- **`MathConversionPreviewCard.kt`（3 項）**：修正註解 `multi-color` → `multicolor` 與 `\textcolor` 措辭，並於 LaTeX 語法提示 `Text` 加上 `@Suppress("SpellCheckingInspection")`。
- **`MixedConversionPreviewCard.kt`（6 項）**：移除冗餘 `@OptIn(ExperimentalLayoutApi::class)`；移除字串內多餘的 `\$` 跳脫（一次消除 4 項警告）；拆分過長 KDoc 句子。
- **`PenSettingsPopover.kt`（4 項）**：`Slider` 遷移至 `rememberSliderState`；`Modifier.offset` 改用 lambda 重載（`IntOffset`）；移除冗餘 `@OptIn(ExperimentalFoundationApi::class)`；內聯 `startX`。
- **`SelectionCornerHandlesOverlay.kt`（2 項）**：將 `modifier` 移為第一個選填參數；`for ([corner, screenPos] in corners)` 改用中括號解構。
- **`StrokeThicknessSelector.kt`（4 項）**：`Slider` 遷移至 `key(range) { rememberSliderState(...) }`；移除冗餘 `@OptIn(ExperimentalFoundationApi::class)`；內聯 `startX`；註解 `guide lines` → `guidelines`。
- **`TextBlockGroupManager.kt`（7 項）**：改用 `ifEmpty`；`candGid` → `candidateGroupId`；2 處迴圈改寫為 `forEach` / `groupingBy().eachCount()`；2 處改用 `firstNotNullOfOrNull`；簡化 `hasGroupedSelection` 冗餘 `if`。
- **`TextBlockOverlay.kt`（5 項）**：將 `modifier` 移為第一個選填參數；`delay(60L)` 改為 `60.milliseconds`；`BasicTextField` 遷移至 `TextFieldState`；`for ([start, end, colorArgb] in colorSpans)` 解構；KDoc `multi-color` → `multicolor`。
- **`TextBlockSizeEstimator.kt`（4 項）**：KDoc 改用完整限定名稱 `[com.example.mynotes.domain.model.TextBlock]`；2 處位置解構改用 `[...]`；移除已包含於 `0x2E80..0x9FFF` 的冗餘條件 `0x3000..0x303F`。

### `1f338fd` — 文字轉換預覽、拆分器與工具圖示清理（22 項）
- **`TextConversionPreviewCard.kt`（2 項）**：移除冗餘 `@OptIn(ExperimentalLayoutApi::class)` 及匯入；拆分過長 KDoc 句子。
- **`TextUnitSplitter.kt`（5 項）**：`canSplit` 改寫為 `asSequence().filter(...).take(2).count() >= 2`；`splitIntoBlocks` 與 `resolveDominantColor` 改用解構宣告；2 處位置解構改用 `[advanceW, contentH]`、`[mw, mh]`。
- **`ToolIcons.kt`（15 項）**：統一 6 個圖示 Composable（`PenToolIcon`、`HighlighterToolIcon`、`EraserToolIcon`、`LassoToolIcon`、`ShapeToolIcon`、`TextToolIcon`）的 `modifier: Modifier = Modifier` 為第一個選填參數（12 項），並移除未使用的 `size`、`dp` 匯入；移除 `drawLassoIcon` 未使用的 `stroke` 參數；修正註解 `freeform` → `freehand` 與 `lasso knot` 語法提示。

### 版本檔案更新
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.34.283`**（`152 + 72 + 37 + 22 = 283`）。
- 更新 `README.md` 版本徽章至 **`0.34.283`**。

---

## v0.34.152 — 2026-12-23 (`adf6454`)
**`ui/` 層警告清理、搜尋欄 `BasicTextField` 遷移至 `TextFieldState` 與 `.gitignore` 整理（+23 項，累計 152 項）**

### 修正與變更
- **`HomeScreen.kt`（12 項）**：
  - 將已棄用的 `BasicTextField(value, onValueChange, ...)` 遷移至 `BasicTextField(state = searchFieldState, lineLimits = TextFieldLineLimits.SingleLine, ...)`，搭配 `rememberTextFieldState`、`rememberUpdatedState` 與雙向 `LaunchedEffect` / `snapshotFlow` 同步。
  - 在 `HomeScreen` 與 `HomeShelfEmptyState` 將 `modifier: Modifier = Modifier` 移為第一個可選參數。
  - 移除 3 處冗餘 `@OptIn(ExperimentalFoundationApi::class)` 及未使用匯入、簡化 `produceState<Bitmap?>` 為 `produceState`、將 `Quadruple` 改為中括號位置解構 `val [icon, title, subtitle, showCreateCta]`，並修正 KDoc 拼寫（`Notebookshelf` → `notebook shelf`）。
- **`HomeViewModel.kt`（4 項）**：
  - 改用 Kotlin 2.5 中括號解構 `[filter, thumbRevisions, elementsPair]` 與 `val [customElements, elementCollections] = elementsPair`；移除未使用的 `toggleSortOrder()`；修正 KDoc 拼寫（`notebookshelf` → `notebook shelf`）。
- **`ElementDesignerScreen.kt`（2 項）**：
  - `destinations.forEach` 改用中括號解構 `[id, label, depth]`；於 `DesignerInkHostView` 覆寫並在 `ACTION_UP` 呼叫 `performClick()` 以符合無障礙規範。
- **`HomeElementsLibraryContent.kt`（2 項）**：
  - 將 `onDesignElementClick` 移至 `modifier` 之後；`destinations.forEach` 改用中括號解構 `[id, label, depth]`。
- **`MyNotesApp.kt`（2 項）**：
  - 修正 KDoc 註解拼寫（`Notebookshelf` → `notebook shelf`、`multi-page` → `multipage`）。
- **`PageTemplatePicker.kt`（1 項）**：
  - 將 `PageTemplatePreviewStrip` 的 `modifier: Modifier = Modifier` 移至 `cardWidth` 之前。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.34.152`**（`129 + 23 = 152`）。
- 後續維護（`eeb0ff4`）：更新 `.gitignore`，加入 `.archify` 以排除不需要追蹤的檔案。

---

## v0.34.129 — 2026-12-23 (`ee2786a`)
**`engine/shape/` 層警告清理與最後一處 RestrictedApi 錯誤修復（+18 項，累計 129 項）**

### 修正與變更
- **`ShapeStrokeBuilder.kt`（1 項）**：
  - 移除 `batch.toImmutable()` 受限 API 呼叫，改為直接傳入 `Stroke(brush = brush, inputs = batch)`。
- **`ShapeRecognizer.kt`（17 項）**：
  - 將 4 處位置解構改為中括號語法（`[snappedEnd, axisSnapped]`、`[outerIndices, innerMean, outerMean]`、`[meanDist, maxDist]`、`[quadMeanDist, quadMaxDist]`）。
  - 將 `closedContour` null 判斷摺疊為 `?: return recognizeStraightLine(...)`。
  - 將 3 處數值範圍判斷改寫為 `!in 0.28f..3.5f`、`!in 275f..475f`、`!in 0.78f..1.20f`。
  - 重新命名以消除拼寫提示：`LINE_PERP_DISTANCE_RATIO` → `LINE_PERPENDICULAR_DISTANCE_RATIO`、`maxPerpDist` → `maxPerpendicularDist`、`coarseVerts` → `coarseVertices`、`bboxArea` → `boundingBoxArea`、`verts` → `vertices`、`normalizedDists` → `normalizedDistances`，並修正 KDoc 第 79、772 行語法／拼寫提示。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.34.129`**（`111 + 17 + 1 = 129`）。

---

## v0.34.111 — 2026-12-23 (`4199248`)
**`engine/` 層程式碼清理、RestrictedApi 錯誤修復與累計問題數小版本號更新（共 111 項）**

> 小版本號 `111` 對應自 `v0.34.0` 以來 3 次重構累計修正的 IDE 問題總數：`77f4de4`（20 項）+ `b9d9c82`（5 項）+ `4199248`（86 項）= **111 項**。

### 修正與變更
- **修復 `androidx.ink` 受限 API 錯誤（5 處 `MutableStrokeInputBatch.toImmutable()`）**：
  - 於 `InkEraserEngine.kt`、`LassoSelectionManager.kt`（2 處）、`PageStrokeClipper.kt` 與 `StraightLineHighlighter.kt` 直接將 `MutableStrokeInputBatch` 傳入 `Stroke(brush, inputs)`，消除跨 `groupId` 的 RestrictedApi 錯誤。
- **移除未使用的屬性、函數、常數與列舉值（18 項宣告）**：
  - `CanvasViewportTransform.kt`：`isIdentity`、`populateWorldToViewMatrix`、`populateViewToWorldMatrix`（及不再使用的 `Matrix` 匯入）。
  - `DocumentLayout.kt`：`pageBottomWorld`。
  - `InkToolManager.kt`：`InkColorPreset.BLACK / BLUE / RED / GREEN`、`StrokeThicknessSlots.toList()`、`DEFAULT_ERASER_RADIUS_PX`、2 個未使用的 `createBrush(..., colorPreset, ...)` 重載與單參數 `isDefaultColorIndex(index)`。
  - `LassoSelectionManager.kt`：`translateSelectedStrokes`。
  - `PenStyle.kt`：`PENCIL_ALPHA`。
  - `StrokeClipboard.kt`：公開屬性 `lastCopiedKind`。
  - `StrokeEraser.kt`：`eraseIntersectingStrokes`（及不再使用的匯入）。
  - `UndoRedoManager.kt`：`redoDepth`。
- **Kotlin 2.5 現代化、KTX 擴展與可讀性清理**：
  - 於 `ElementStrokeBinder.kt`、`InkEraserEngine.kt`、`InkToolManager.kt`、`LaserPointer.kt`、`LassoSelectionManager.kt`、`PageStrokeClipper.kt`、`PageThumbnailRenderer.kt` 與 `StrokeColorAnalyzer.kt` 全面採用中括號解構聲明、lambda 參數解構與 `ifEmpty { ... }`。
  - 於 `PageThumbnailRenderer.kt` 改用 KTX `createBitmap`、`Canvas.withSave` 與 `Canvas.withTranslation`；於 `InkColorPalette` 將 8 個 ARGB 常數改為 `const val` 並將變數宣告移入 `when`。
  - 內聯 `BuiltinElementPresets.kt` 的多餘區域變數與常數參數 `textColor`；將 `lerpOptional` 改名為 `interpolateOptional`、`clipSegmentLiangBarsky` 改名為 `clipSegmentToRect`、`diagLenSq` 改名為 `diagonalLengthSquared`，並修正 KDoc 無法解析連結與英文拼寫提示。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.34.111`**。

---

## v0.34.2 — 2026-12-22 (`b9d9c82`)
**`data/repository/` 與 `domain/model/` 層清理（5 項）**

### 變更
- `NotebookRepositoryImpl.kt`：將變數 `reindexed` 重新命名為 `updatedPages`。
- `Element.kt`：移除未使用的常數 `COLLECTION_MATH`。
- `RichTextMathBlock.kt`：簡化冗餘的 `if` 判斷並將 `delimLen` 重新命名為 `delimiterLength`。
- `TextBlock.kt`：修正 KDoc 註解拼寫（`multi-color` → `multicolor`）。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.34.2`**。

---

## v0.34.1 — 2026-12-22 (`77f4de4`)
**`data/local/` 層 lint 與 Kotlin 2.5 警告清理（20 項）**

### 變更
- `ElementLibraryStorage.kt`：改用中括號位置解構語法、移除多餘的 `maxDim` 參數、改用 KTX `Bitmap.scale`，並將 `mapNotNull { it as? String }` 簡化為 `filterIsInstance<String>()`。
- `EraserPreferences.kt`、`HighlighterPreferences.kt`、`InkColorPalettePreferences.kt`、`LaserPointerPreferences.kt`、`PenPreferences.kt`、`StrokeThicknessPreferences.kt`：統一改用 KTX `SharedPreferences.edit { ... }`。
- `InkFileStorage.kt`：將 `baos` 重新命名為 `outputStream`，寫入迴圈改用中括號解構聲明。
- `NotebookThumbnailManager.kt`：移除多餘的 `Unit` 並妥善保留 `CancellationException`、移除多餘的 `widthPx` 參數，改用 KTX `createBitmap`。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.34.1`**。

---

## v0.34.0 — 2026-12-22 (`25442ce`)
**自訂元素設計器（`ElementDesignerScreen`）與 SDK／依賴版本升級**

### 新增
- **Element Designer 自訂元素設計器（`ui/home/ElementDesignerScreen.kt`）**：
  - 內建 Jetpack Ink 手繪畫布，支援直接繪製並匯出自訂透明元素素材儲存至元素庫。
  - 更新 `MyNotesApp.kt` 導覽路由，並於 `HomeElementsLibraryContent.kt` 與 `HomeScreen.kt` 新增設計器入口與圖片匯入按鈕。

### 變更
- 更新 `app/build.gradle.kts`：`targetSdk` 由 `35` 升級至 **`37`**，`versionName` 更新至 **`0.34.0`**。
- 更新 `gradle/libs.versions.toml`：`coreKtx` 升級至 **`1.20.0`**，`activityCompose` 升級至 **`1.13.1`**。

---

## v0.33.0 — 2026-12-22 (`9b5e346`)
**GoodNotes 風格離線元素庫（Elements Library）、圖片匯入、元素筆跡綁定與 ABI 分割**

### 新增
- **離線元素庫與巢狀分類（`Element.kt`、`ElementLibraryStorage.kt`、`HomeElementsLibraryContent.kt`、`ElementsPopover.kt`）**：
  - 於書架側邊欄新增「元素庫」入口，支援系統內建向量貼紙／數學圖示預設（`BuiltinElementPresets.kt`）、從相簿匯入圖片（Visual Media Picker，離線縮小並原子寫入 `filesDir/elements/`）、以及可巢狀子分類的自訂資料夾管理。
  - 編輯器新增 `ElementsPopover` 與 `ElementBlockOverlay`，並以 `ElementBlockFileStorage`（`{pageId}.elements.json`）原子持久化至頁面；同步整合至 `PageThumbnailRenderer`、`NotebookThumbnailManager` 與 `StrokeBitmapRenderer`。
- **元素與筆跡同步綁定（`ElementStrokeBinder.kt`）**：
  - 支援在便條／元素上書寫的筆跡自動關聯至該元素，移動／縮放／刪除或局部擦除重排時自動重映射綁定索引。
- **ABI 分割封裝（`a6c19cc`）**：
  - 於 `app/build.gradle.kts` 加入 `splits { abi { ... } }`，針對 `arm64-v8a` 與 `x86_64` 分別打包（`isUniversalApk = false`）。
- **單元測試擴充**：
  - 新增 `ElementStorageAndPresetsTest` 與 `ElementStrokeBinderTest`。

### 變更
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.33.0`**。

---

## v0.32.0 — 2026-12-21 (`22305a5`)
**MyScript Notes 風格字詞拆塊（`TextUnitSplitter`）與鄰近自動群組管理（`TextBlockGroupManager`）**

### 新增
- **純 Kotlin 字詞拆分與對齊排版引擎（`TextUnitSplitter.kt` & `InlineTextEditorHelper.kt`）**：
  - 導入 MyScript Notes 風格獨立文字拆塊：於文字工具輸入多字元／多單詞或編輯既有文字為多字詞時，自動依單位拆分為獨立可選取與可移動的 `TextBlock`（`InlineTextCommitResult.Replace`）：
    - **中／日／韓 CJK 字元與全形符號**：每字獨立成塊。
    - **英文單詞與數字**（支援 `don't`、`well-known`、`3.14` 等）：每詞獨立成塊。
    - **行內 `$ ... $` LaTeX 公式**：保持完整單塊並依字距精準排版，無縫對齊視覺基線。
  - 於 `BlockFloatingActionBar` 新增 **`拆分字詞`** 按鈕（`CallSplit`），可隨時將既有整段文字區塊一鍵拆分為獨立字詞單元。
- **鄰近／同行自動群組與解散群組（`TextBlockGroupManager.kt`、`TextBlock.kt`、`TextBlockFileStorage.kt`、`EditorScreen.kt`）**：
  - 於 `TextBlock` 新增可選欄位 `groupId: String?` 並擴充 `TextBlockFileStorage` JSON 編解碼持久化。
  - 拖曳文字區塊靠近、接觸或對齊至其他文字區塊同一視覺行時，`TextBlockGroupManager.regroupAfterMove` 自動賦予共同 `groupId` 形成群組；拖離至空白處則自動脫離並自動清理只剩單一成員的殘留群組。
  - 點選群組內任一字塊即可選取整個群組，支援同步移動、四角等比縮放、批次調色、複製與刪除；使用 **套索工具** 時仍可單獨圈選拉出任一字元或單詞；群組選取狀態下浮動操作列提供 **`取消群組`** 按鈕可一鍵解除連結。
- **單元測試擴充**：
  - 新增 `TextUnitSplitterTest` 與 `TextBlockGroupManagerTest`，並擴充 `InlineTextEditorLogicTest`，完整覆蓋 CJK／英文／行內公式分詞排版、鄰近自動合併、拖離解散、單成員清理與多區塊替換。

### 變更
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.32.0`**。

---

## v0.31.0 — 2026-12-19 (`988cf45`)
**畫布直接文字輸入工具（`ToolType.TEXT`）、行內即時編輯與區塊快速調色**

### 新增
- **文字工具與畫布原地行內輸入（`InlineTextEditorHelper.kt`、`TextBlockOverlay.kt`、`EditorScreen.kt`、`EditorViewModel.kt`、`InkCanvasContainer.kt`、`ToolIcons.kt`）**：
  - 書寫工具列新增 **`文字工具 (點選頁面輸入)`**（`ToolType.TEXT`，搭配自訂向量圖示 `TextToolIcon`），並於工具列動態顯示 **`TextFontSizeToolbarControl`** 字級控制與共用色票。
  - 點擊頁面空白處即可直接開啟透明虛線行內編輯框輸入純文字或 `$ ... $` 行內公式；點擊既有文字區塊或於浮動列點擊編輯可直接原地修改（清空文字後提交自動刪除該區塊）。
  - 新增 `InlineTextEditorActionBar`（字級增減、顏色選擇、取消與確認按鈕）與純 Kotlin `InlineTextEditorLogic`（頁界安全插入點、字級步進夾限、提交結果判定與內框優先命中測試 `hitTestTextBlock`）。
- **公式／文字區塊快速調色（`BlockFloatingActionBar.kt`）**：
  - 於 `BlockFloatingActionBar` 新增 `BlockColorPickerButton`（`文字顏色`／`公式顏色`），點選選取區塊後即可直接套用色票即時變色。
- **單元測試擴充**：
  - 新增 `InlineTextEditorLogicTest`，驗證頁界插入點限制、字級步進、新建／更新／刪除提交邏輯與緊密字塊點擊命中測試。

### 變更
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.31.0`**。

---

## v0.30.0 — 2026-12-19 (`1e2fcce`)
**編輯器頂部筆記本名稱原地編輯與書架側邊欄版本資訊顯示**

### 新增
- **編輯器頂部標題列筆記本名稱原地編輯（`EditorScreen.kt` & `EditorViewModel.kt`）**：
  - 於 `EditorTopTitleBar` 點擊筆記本名稱（附 S Pen 懸停提示 `變更筆記本名稱`）即可就地切換為單行編輯輸入框（自動聚焦並喚出鍵盤），提供 **儲存名稱（✓）** 與 **取消** 快捷鈕，並透過 `EditorViewModel.renameNotebook` 即時同步更新至 Room 資料庫。
  - 支援鍵盤 `Enter`／IME `Done` 及點擊畫布或標題列空白處自動儲存、按 `Escape` 或系統返回鍵取消編輯；在點擊返回、閱讀模式、雷射游標或進入全螢幕前皆會自動提交未完成的名稱變更。
- **書架左側導覽欄版本資訊顯示（`HomeScreen.kt` & `app/build.gradle.kts`）**：
  - 於 `app/build.gradle.kts` 開啟 `buildFeatures { buildConfig = true }`，並於 `HomeNavigationSidebar` 底部「最近刪除」上方顯示當前應用程式版本（`v${BuildConfig.VERSION_NAME}`）。

### 變更
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.30.0`**。

---

## v0.29.0 — 2026-12-19 (`6453e50`)
**離線幾何圖形辨識、繪製停頓吸附（Draw & Hold）與專屬幾何圖形工具**

### 新增
- **純 Kotlin 離線幾何圖形辨識引擎（`engine/shape/ShapeRecognizer.kt`）**：
  - 無須任何外部依賴，直接針對單筆手繪點列進行等距重取樣與閉合輪廓分析，支援辨識 5 大幾何圖元（`RecognizedShape`）：
    - **直線（`StraightLine`）**：開放筆畫自動拉直並支援 `±5°` 水平／垂直吸附。
    - **五角星（`Star`）**：同時支援一筆畫五芒星與 10 頂點星形外框。
    - **三角形（`Triangle`）**：透過循環 RDP 簡化萃取 3 個主頂點。
    - **矩形／正方形（`Rectangle`）**：偵測近直角四邊形，寬高比落於 `0.85..1.15` 自動規整為正方形。
    - **圓形／橢圓（`CircleOrEllipse`）**：擬合平滑封閉曲線，軸比落於 `0.82..1.22` 自動規整為正圓。
- **原生向量圖形筆跡建構器（`engine/shape/ShapeStrokeBuilder.kt`）**：
  - 將辨識出的幾何輪廓以世界單位均勻重取樣並以當前使用中筆刷（顏色、粗細、透明度與筆刷家族）建構為標準 Jetpack Ink `Stroke`，無縫相容 Undo/Redo、整筆／局部橡皮擦、套索選取／改色／縮放、紙界裁切、`InkFileStorage` 持久化與頁面縮圖。
- **專屬「幾何圖形辨識」工具與 Draw & Hold 停頓吸附（`EditorScreen.kt`、`InkCanvasContainer.kt`、`Models.kt`、`ToolIcons.kt`）**：
  - 工具列新增 `ToolType.SHAPE`（**`幾何圖形辨識`**，搭配 `ShapeToolIcon` 圓形＋三角形向量圖示），共用畫筆色票與 3 格筆寬；提筆即自動吸附為規整幾何圖形並給予輕觸震動回饋（無法辨識時保留原手繪筆跡）。
  - 同時於鋼筆（`PEN`）與幾何圖形（`SHAPE`）工具支援 **繪製停頓吸附（Draw & Hold，`450 ms`）**：筆尖畫完原地停頓立即觸發吸附預覽（`SHAPE_HOLD_SNAPPED`），直線吸附後繼續拖曳筆尖可即時微調終點與 `±5°` 水平／垂直對齊。
- **單元測試擴充**：
  - 新增 `ShapeRecognizerTest`（300 行），完整覆蓋直線軸向吸附、三角形、矩形／正方形、圓形／橢圓、一筆五芒星與輪廓星形辨識及 `ShapeStrokeBuilder.resampleOutlineForStroke` 邊界裁切驗證。

### 變更
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.29.0`**。

---

## v0.28.0 — 2026-12-19 (`cd04edd`)
**自訂文具向量工具圖示系統重構（`ToolIcons.kt`）**

### 新增
- **統一文具向量圖示庫（`ui/editor/ToolIcons.kt`）**：
  - 以一致的 `24 × 24` 虛擬視口、`1.8.dp` 筆畫粗細與圓角端點／轉角手工繪製整套書寫工具列圖示：
    - `PenToolIcon`：依當前 `PenStyle` 動態切換 **鋼筆**、**書法筆**、**原子筆**、**鉛筆** 與 **毛筆** 五款造型。
    - `HighlighterToolIcon`（斜切平頭螢光筆）、`EraserToolIcon`（雙色斜放橡皮擦）、`LassoToolIcon`（虛線套索圈）。

### 變更
- 重構 `EditorScreen`、`PenSettingsPopover`、`HighlighterSettingsPopover` 與 `EraserSettingsPopover` 共用 `ToolIcons.kt`，移除重複內嵌圖示繪製邏輯並統一工具列與設定視窗的視覺風格。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.28.0`**。

---

## v0.27.0 — 2026-12-17 (`343bfc1`)
**閱讀模式、全螢幕檢視與簡報雷射游標工具（三款發光樣式＋彩虹／單色模式）**

### 新增
- **閱讀模式（Reading Mode）與全螢幕模式（Fullscreen Mode）（`EditorScreen.kt`、`EditorUiState.kt`、`EditorViewModel.kt`）**：
  - 於編輯器頂部標題列新增 **`開啟／關閉 [閱讀模式]`** 與 **`全螢幕`** 切換按鈕；全螢幕時自動隱藏標題列與系統狀態列／導覽列，並於右上角顯示懸浮控制（**離開全螢幕**，閱讀模式全螢幕下同步整合雷射游標切換），亦支援系統返回鍵一鍵退出全螢幕。
  - 進入閱讀模式自動隱藏書寫工具列、清除現有選取並立即存檔，同時鎖定 `InkCanvasContainer`、`MathBlockOverlay` 與 `TextBlockOverlay` 的繪製與區塊編輯輸入（並停用 S Pen 側鍵暫時橡皮擦），讓閱讀、雙指縮放捲動與簡報零誤觸。
- **簡報雷射游標引擎、動態發光圖層與設定視窗（`LaserPointer.kt`、`LaserPointerOverlay.kt`、`LaserPointerPopover.kt`、`LaserPointerPreferences.kt`）**：
  - 閱讀模式中提供 `LaserPointerToolButton`（`LaserPointerToolbarIcon` 動態反映彩虹／單色配色；點擊啟用並開啟設定視窗、再次點擊關閉、長按開啟設定卡）。
  - 支援 **三款光束樣式**（`實心光束`、`中空光束`（預設）、`雷射光點`）與 **兩種色彩模式**（流動霓虹 `彩虹`（預設）與 6 款 `單色` 預設：雷射紅／霓虹橘／螢光黃／雷射綠／冰藍／霓虹紫），透過 `SharedPreferencesLaserPointerSettingsStore` 跨重啟持久化。
  - `LaserPointerOverlay` 將雷射軌跡錨定於文件世界座標（縮放與捲動時光束緊貼頁面內容），以 `withFrameNanos` 依需執行 60/120fps 淡出動畫（閒置時 0% CPU 耗用；光束提筆後維持 `4.6 s` 並於 `5 s` 內平滑淡出，光點於 `360 ms` 淡出）；支援 S Pen、滑鼠與單指雷射指示，同時保留防手掌誤觸與雙指縮放平移。
- **單元測試擴充**：
  - 新增 `LaserPointerTest`，驗證雷射游標預設設定、提筆延遲淡出曲線與過期裁剪、世界座標取樣間距、彩虹 HSV 配色數學與偏好持久化。

### 變更
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.27.0`**。

---

## v0.26.0 — 2026-12-17 (`17eb064`)
**文字與混合公式區塊緊密尺寸估算器與即時實測邊界同步**

### 新增
- **文字／混合公式區塊緊密尺寸估算器（`TextBlockSizeEstimator.kt`）**：
  - 依據字級（`16f..180f`）、Android `TextPaint`（中英文／CJK 寬度）與 `LatexDrawableRenderer` 行內公式實測尺寸（並內建純 Kotlin 備援估算供 JVM 單元測試使用），自動計算純文字或 `$ ... $` 混合文字區塊在 A4 世界座標中緊貼排版的自然寬高（`EstimatedBlockSize`）。
  - 套索轉換文字（`T`）與混合內容（`T+Σ`）在執行 **替換**、**保留兩者** 或編輯更新內容時皆即時重算緊密尺寸，解決新建區塊沿用過大手寫外框造成留白過多的問題。
- **單元測試擴充**：
  - 新增 `TextBlockSizeEstimatorTest`，驗證空白字串、CJK 與拉丁字元寬度估算、長字串自動換行、行內 `$ ... $` 公式與分數／積分高符號高度估算及 `maxWidthWorld` 邊界限制。

### 變更與修正
- **Compose 實測邊界自動同步（`TextBlockOverlay.kt`、`EditorViewModel.kt` & `InlineMathTextView.kt`）**：
  - `TextBlockOverlayLayer` 透過 `.onSizeChanged` 偵測實際渲染像素並換算為頁面世界座標，搭配 `EditorViewModel.syncTextBlockMeasuredSize`（超出 `3f` 世界單位容差時靜默同步，不產生多餘 Undo 紀錄），讓選取外框、四角縮放控制點、點擊命中範圍與頁面縮圖始終緊密貼合實際字形。
  - 統一文字區塊世界座標內距常數（`TEXT_BLOCK_PAD_H_WORLD = 8f`、`TEXT_BLOCK_PAD_V_WORLD = 4f`）並依縮放比例動態換算 dp 內距。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.26.0`**。

---

## v0.25.0 — 2026-12-17 (`dd24ecc`)
**中英＋行內公式混合手寫辨識（`T+Σ`）、四角等比縮放控制點與公式／文字區塊選取操作列**

### 新增
- **混合內容（文字＋行內公式）離線辨識與基線對齊渲染（`MixedContentSegmenter.kt`、`RichTextMathBlock.kt`、`InlineMathTextView.kt`、`MixedConversionPreviewCard.kt`）**：
  - 套索浮動操作列新增 **`T+Σ`（混合文字與公式）** 按鈕：`MixedContentSegmenter` 將選取筆跡依水平間距由左至右分群並啟發式分類為 `TEXT`（中英文）或 `MATH`（積分 `∫`、總和 `∑`、根號 `√`、分數線、上下標及相鄰數學變數），並行分派至 `DigitalInkTextRecognizer` 與 `OnnxMathRecognizer`，自動組裝 `$ ... $` 行內公式語法並保留原手寫多色分段（`ColoredTextSpan`）。
  - 新增 `RichTextMathBlock` 與純 Kotlin `$ ... $` 語法解析器 `InlineMathContentParser`，直接相容既有 `TextBlock`（`{pageId}.text.json`）持久化、Undo/Redo、套索選取與縮圖快取管線。
  - 新增 `InlineMathTextView` 並擴充 `PageThumbnailRenderer`，在即時畫布與左側／首頁縮圖中將印刷文字與 `JLatexMathDrawable` 行內公式基線對齊無縫渲染。
  - 新增非破壞性懸浮預覽卡 `MixedConversionPreviewCard`：支援逐段點擊切換「文字／公式」即時重辨識、展開「編輯語法」直接微調 `$ ... $` 原碼，再選擇 **替換**、**保留兩者** 或 **取消**。
- **四角等比縮放控制點（`SelectionCornerHandlesOverlay.kt` & `SelectionResizeTransform.kt`）**：
  - 選取公式區塊、文字區塊或套索筆跡時，於選取框四角顯示圓形縮放控制點，支援 S Pen 或手指拖曳繞對角錨點即時等比縮放（`0.25x`～`4.0x` 並自動限制於 A4 紙面邊界內），放開後整併為單步 Undo 紀錄。
- **統一區塊選取、浮動操作列與跨元素剪貼簿（`BlockFloatingActionBar.kt`、`StrokeClipboard.kt`、`LassoSelectionManager.kt`）**：
  - 點擊或套索框選公式／文字區塊即可高亮選取並顯示 `BlockFloatingActionBar`（**剪下**、**複製**、**貼上**、**編輯公式語法／編輯文字**、**刪除**），同時支援套索一次框選、同步平移與等比縮放混合的筆跡、公式與文字區塊。
  - 擴充 `StrokeClipboard.kt` 新增 `BlockClipboardStore` 與 `CopiedBlockPayload`（`Math`／`Text`），與筆跡剪貼簿協調最近複製項目，支援跨頁／跨筆記本剪下、複製與智慧貼上公式與文字區塊。
- **單元測試擴充**：
  - 新增 `MixedContentAndInlineMathTest`（`$ ... $` 解析、混合手寫幾何分群與組裝），並擴充 `Phase4LassoAndMathTest` 與 `StrokeClipboardAndStyleTest` 涵蓋區塊套索選取、四角等比縮放與區塊剪貼簿邏輯。

### 變更
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.25.0`**。

---

## v0.24.1 — 2026-12-17 (`b05e54f`)
**TeXlet INT8 手寫優先輕量數學 OCR 引擎、KV-Cache Beam Search 與多候選公式切換**

### 新增
- **TeXlet QAT INT8 離線數學 OCR 引擎（`TexletOnnxMathRecognizer.kt`、`TexletImagePreprocessor.kt`、`TexletAtomTokenizer.kt`）**：
  - 導入專為手寫數學公式微調之 **TeXlet** 模型（`PP-FormulaNet_plus-S` 蒸餾至 732 個完整 LaTeX 原子詞表，經 UniMER-1M + HME100K 微調，INT8 量化總大小約 `21.6 MB`，存放於 `app/src/main/assets/math_ocr_texlet/`），作為主要離線數學辨識引擎（缺檔或初始化失敗時自動依序降級至 `Pix2TextOnnxMathRecognizer` → `MockMathRecognizer`）。
  - 實作 `TexletImagePreprocessor`（Rec.601 灰階、`crop_margin` 去白邊、保持長寬比無變形縮放至 `384 × 384` 黑底置中與 `mean = 0.7931 / std = 0.1738` 正規化）與 `TexletAtomTokenizer`（732 個完整 LaTeX 原子詞彙，避免 BPE 拼接殘缺指令）。
  - 實作批次 KV-Cache **Beam Search**（`beamWidth = 4`，`MathBeamSearchUtils` 採 Google NMT 長度懲罰評分、去重並優先保留可通過 `JLatexMathDrawable` 渲染檢查之候選），同時回傳最佳公式與最多 3 個候選結果。
- **公式預覽卡多候選切換（`MathConversionPreviewCard.kt` & `MathCandidatesPickerRow`）**：
  - 於 `MathConversionPreviewCard` 新增候選公式選擇列，可一鍵切換 Beam Search 產生的其他候選 LaTeX 公式並即時預覽。
- **單元測試擴充**：
  - 於 `MathOcrPipelineTest` 新增 `TexletAtomTokenizer`、`TexletImagePreprocessor`、`MathBeamSearchUtils` 與新後處理規則單元測試。

### 變更與修正
- **移除舊版大型 Pix2Text ONNX 權重檔**：自 `app/src/main/assets/math_ocr/` 移除約 `119.5 MB` 的 `encoder_model.onnx` 與 `decoder_model.onnx`，大幅縮減 APK 體積（保留 `Pix2TextOnnxMathRecognizer` 程式碼作為備援）。
- **強化前處理與 LaTeX 後處理（`MathLatexPostProcessor.kt`、`MathImagePreprocessor.kt`、`StrokeBitmapRenderer.kt`）**：
  - 修正手寫常見誤辨（如草寫 `x` 誤辨為 `\varkappa`、`\sin`／`\lim` 等函式幻覺出孤立 `^{-}`），並將 `JLatexMath` 不支援之排版巨集（`\operatorname`、`\leqslant`、`\geqslant`、`\varnothing`、`\lVert`/`\rVert`、`\displaystyle` 等）正規化為相容指令；同步最佳化去白邊與極端長寬比保護。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.24.1`**。

---

## v0.23.0 — 2026-12-17 (`cb22979`)
**非破壞性公式／文字懸浮轉換預覽卡片（替換／保留兩者／取消）與手寫多色原色保留引擎**

### 新增
- **非破壞性懸浮轉換預覽卡片（`MathConversionPreviewCard.kt` & `TextConversionPreviewCard.kt`）**：
  - 套索點擊 **`Σ 公式`** 或 **`T 文字`** 後改採非破壞性預覽流程，透過 `MathPreviewPositioning` 自動於虛線選取框旁智慧定位（依序優先右側 → 下方 → 上方 → 左側並限縮於視窗內），方便與原始手寫並列對照後再決定 **`替換`**、**`保留兩者`**（自動避開原筆跡放置）或 **`取消`**。
  - **公式預覽卡（`MathConversionPreviewCard`）**：即時以 `JLatexMathDrawable` 渲染辨識結果、顯示信心度徽章（或離線範例標籤），並支援展開「編輯語法」即時修改 LaTeX 與多色切換。
  - **文字預覽卡（`TextConversionPreviewCard`）**：即時顯示保留多色分段的辨識文字，內建語系切換（`中英自動`／`繁體中文`／`英文`）、候選詞一鍵切換與「編輯文字」即時微調。
- **手寫原色偵測與多色分段保留引擎（`StrokeColorAnalyzer.kt`）**：
  - 依筆畫弧長與點數加權計算選取區主色（自動排除螢光筆），並以空間同色聚類（`ColorStrokeCluster`、`MathColorSegmentation`）將多色手寫分段辨識與組裝，使轉換後的公式與印刷文字皆能精準還原原始墨水色彩。
  - **多色文字分段持久化與渲染**：於 `TextBlock.kt` 新增 `ColoredTextSpan` 與 `colorSpans` 欄位並擴充 `TextBlockFileStorage` JSON 編解碼；同步更新 `TextBlockOverlay`（`buildColoredAnnotatedString`）與 `PageThumbnailRenderer`（`ForegroundColorSpan`），於畫布及縮圖完整還原多色文字。
  - **LaTeX 色彩巨集正規化（`LatexDrawableRenderer.normalizeColorMacros`）**：統一將 `\textcolor[HTML]{...}`、`\textcolor[RGB]{...}` 與 `\textcolor{#RRGGBB}` 正規化供 `JLatexMathDrawable` 原生解析，並於 `MathBlockFileStorage` 相容讀取 `colorArgb`。
- **單元測試擴充**：
  - 新增 `StrokeColorAnalyzerTest`（主色偵測、多色空間聚類與文字區段色彩組裝）與 `MathPreviewPositioningTest`（預覽卡片多方向邊界定位與保留兩者位置計算）。

### 變更
- **精簡畫布公式／文字區塊互動（`MathBlockOverlay.kt`、`TextBlockOverlay.kt` & `EditorUiState.kt`）**：
  - 移除點擊已轉換區塊時彈出的舊版獨立編輯對話框與 `editingMathBlock`／`editingTextBlock` 狀態，將語法、文字、語系與候選詞調整統一收斂至懸浮預覽卡片，畫布區塊維持無框融合呈現與流暢拖曳移位。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.23.0`**。

---

## v0.22.1 — 2026-12-17 (`6cdc050`)
**套索浮動操作列全面升級（剪下／複製／貼上／變更模式、純符號懸停提示、外部點擊取消與流暢同步拖曳）與中英雙模型自動手寫轉文字修復**

### 新增
- **向量筆畫剪貼簿與跨頁貼上引擎（`StrokeClipboard.kt`）**：
  - 新增跨頁／跨筆記本共用的記憶體剪貼簿 `StrokeClipboardStore` 與頁面邊界安全定位器 `StrokePastePlacement`。
  - **剪下（Cut）與複製（Copy）**：將選取的 `androidx.ink.strokes.Stroke` 存入剪貼簿（剪下同步寫入單一 Undo 紀錄）。
  - **多入口智慧貼上（Paste）**：支援於套索浮動操作列、頂部書寫工具列（剪貼簿有內容時自動出現貼上鈕），以及套索模式下以 S Pen 輕點空白頁面處彈出的 `FloatingPasteAnchorBar` 一鍵就地貼上；同頁複製自動對角錯位、剪下後首次貼上對齊原位、跨頁自動置中於可視區域並自動選取新貼上筆畫以便即時拖曳。
- **選取筆畫「變更模式（粗細與顏色）」即時預覽視窗（`LassoStylePopover.kt` & `LassoSelectionManager.restyleStroke`）**：
  - 於套索操作列新增調色盤按鈕，展開浮動設定卡可即時修改選取筆畫的顏色與粗細（附色票格、即時曲線預覽、細／中／粗快捷鈕、連續滑桿與 `±` 微調，以及「恢復原樣式」重設鈕）。
  - 換色自動保留原筆刷類型、壓感／傾角資料及鉛筆／螢光筆透明度；調整過程即時預覽於畫布，關閉視窗時整併為單一 Undo 步驟。
- **單元測試擴充**：
  - 新增 `StrokeClipboardAndStyleTest`（透明度保留換色、置中邊界限制、同頁複製錯位／剪下原位貼上／跨頁定位）與 `DigitalInkTextRecognizerTest`（時間戳正規化、中英雙模型自動選詞邏輯）。

### 變更與修正
- **套索浮動操作列精簡化與 GoodNotes / Samsung Notes 互動升級（`EditorScreen.kt` & `InkCanvasContainer.kt`）**：
  - 改採純符號圖示設計並於 S Pen 懸停時在上方顯示中文功能名稱（`ToolbarHoverTooltip` 新增 `showAbove` 支援），並移除多餘的 `[ X ]` 取消按鈕，保留剪下、複製、貼上、變更模式、`Σ` 公式、`T` 文字與刪除七項核心功能。
  - **點擊外部即時取消選取**：無論以 S Pen 或手指輕點虛線選取框與操作列以外任意處（含紙張外灰底），皆立即取消選取並隱藏浮動工具列，同時保留兩指縮放與新套索框選流暢度。
  - **框內流暢同步拖曳**：以 S Pen 或單指在虛線選取框內按住拖曳時，選取筆畫、虛線框與浮動操作列（透過 placement-phase `.offset`）以頁面世界座標（`dx / scale`, `dy / scale`）零延遲同步平移，不觸發重組或磁碟讀寫，於 `ACTION_UP` 一次性寫入單一 Undo 紀錄與去抖動自動存檔。
- **修復手寫轉文字誤判問題並升級為中英雙模型自動辨識（`DigitalInkTextRecognizer.kt` & `TextBlockOverlay.kt`）**：
  - 移除緊貼筆畫的方形 `WritingArea` 裁切，改採 ML Kit 自由畫布模式 `recognizer.recognize(ink)`，解決含長降部字母（如 `Henry` 中的 `y`）被誤壓縮漏字的問題。
  - 預設語系改為 **`中英自動`（`TextRecognitionLanguage.AUTO`）**：並行運用 `zh-Hani-TW` 與 `en-US` 離線模型並透過 `TextRecognitionLanguageSelector` 自動擇優（完整保留繁體中文與英文單字準確率），同時自動正規化單調遞增時間戳、去除停頓重複點並排除混選的螢光筆筆畫。
  - 改進轉換後的文字字體大小估算（依據筆畫中位數高度而非整塊外框總高），並於 `TextBlockEditDialog` 新增**其他辨識候選詞**一鍵切換與**預設辨識語系**（`中英自動` / `繁體中文` / `英文`）選擇器。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.22.1`**。

---

## v0.21.0 — 2026-12-16 (`6cd5390`)
**五款筆刷風格（鋼筆／書法筆／原子筆／鉛筆／毛筆）、獨立筆刷設定視窗與筆刷持久化**

### 新增
- **五款客製化 Jetpack Ink 筆刷風格（`PenStyle.kt` & `PenBrushFamilies`）**：
  - 內建 **鋼筆（`FOUNTAIN`）**、**書法筆（`CALLIGRAPHY`）**、**原子筆（`BALLPOINT`）**、**鉛筆（`PENCIL`，`0.72f` 柔和石墨透明度與傾角陰影）**、**毛筆（`BRUSH`，寬幅壓感表現）**，各具獨立預設粗細與筆觸壓感／傾角動態，並完整擴充 `InkFileStorage` 二進位筆刷 ID 編解碼以支援跨重啟忠實還原。
- **Samsung Notes 風格多樣式筆刷設定視窗（`PenSettingsPopover.kt` & `PenPreferences.kt`）**：
  - 首次點擊畫筆切換工具，再次點擊或長按於下方展開浮動設定卡，支援五款筆刷樣式切換、各筆刷獨立粗細調整、**智慧直線模式**開關，以及 `SharedPreferences` 持久化（`PenSettingsStore`）。
- 同步更新 `StrokeThicknessSelector` 顯示當前筆刷中文名稱與對應透明度即時預覽，並於 `InkFileStorageTest`、`InkEngineUnitTest` 補齊五款筆刷序列化與設定持久化單元測試。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.21.0`**。

---

## v0.20.0 — 2026-12-16 (`35a92ff`)
**可編輯自訂色票（色彩樣本矩陣）、多模式橡皮擦與獨立螢光筆設定（含智慧直線模式）**

### 新增
- **精簡預設 3 色＋可編輯自訂色票與 Samsung Notes 風格「色彩樣本」彈出選色器（`InkColorPaletteSelector` & `InkColorPalettePreferences`）**：
  - 鋼筆預設精簡為 3 顆核心色（黑 `#1A1C1E`、藍 `#1565C0`、紅 `#C62828`），螢光筆獨立擁有 5 顆柔霧色（柔黃 `#FFEB3B`、粉紅 `#F48FB1`、薄荷綠 `#A5D6A7`、天空藍 `#90CAF9`、薰衣草紫 `#CE93D8`），並以 `SharedPreferences`（`InkColorPaletteStore`）獨立持久化完整有序色票與選中格位。
  - 工具列色票後新增虛線圓形 **`+`** 按鈕，點擊於下方浮動展開 `13 × 11` 無縫 **`色彩樣本`** 矩陣（白至黑灰階＋12 色系漸層），附原色／新色對比預覽與可即時編輯的 `十六進位`／`紅色`／`綠色`／`藍色` 數值欄。
  - **全部顏色格位皆可原地編輯**：再次點擊已選中圓點或長按即可於下方開啟「編輯顏色」視窗（前 3／5 顆預設格位支援一鍵「重設預設顏色」，自訂新增格位支援「移除此顏色」）。
- **多模式橡皮擦設定視窗與精準局部擦除引擎（`InkEraserEngine`、`EraserPreferences` & `EraserSettingsPopover`）**：
  - 首次點擊橡皮擦切換工具，再次點擊或長按於下方彈出設定卡片，提供：
    - **擦拭方式**：**`整筆擦除`**（`androidx.ink.geometry.Intersection` 相交查詢）與 **`局部擦除`**（`InkEraserEngine` 膠囊距離掃描＋局部自適應細分並重建保留壓感／傾角／時間戳與原筆刷的 `Stroke`）。
    - **橡皮擦大小**：`小`（`12f`）、`中`（`24f`）、`大`（`44f`）世界單位預設，搭配隨縮放比例精確同步的半透明灰色圓形游標（懸浮與拖曳皆即時顯示）。
    - **僅擦除螢光筆（`Switch`）**：開啟後僅清除 `StockBrushes.highlighter()` 筆跡，保留一般鋼筆筆記。
    - **清除整頁**：內建確認對話框並完整支援單步 Undo 還原。
  - 透過 `SharedPreferencesEraserSettingsStore` 持久化橡皮擦模式、尺寸與篩選開關，單次擦拭手勢於 `ACTION_UP` 統一寫入單一 Undo 步驟。
- **獨立螢光筆設定視窗與智慧直線模式（`HighlighterSettingsPopover`、`HighlighterPreferences` & `StraightLineHighlighter`）**：
  - 鋼筆與螢光筆的色票、筆寬、透明度與直線設定完全解耦並持久化，切換工具時上方工具列自動同步顯示該工具的色票與 3 格筆寬。
  - 再次點擊或長按螢光筆圖示即於下方展開浮動設定卡：頂部網格＋範本算式（`f(x) = x² + 1`）即時筆跡預覽、**`粗度`**（`8f～50f` 附 `-`/`+` 微調）、棋盤格背景 **`透明度`**（`15%～75%` 附 `-`/`+` 微調）與 **`直線`** 開關（預設開啟）。
  - **智慧直線螢光筆（`StraightLineHighlighter`）**：開啟 `直線` 時拖曳即時預覽純直線螢光標記，角度位於水平或垂直 `±5°` 內自動吸附對齊（便於劃重點與公式底線），放筆時直接提交為標準 Jetpack Ink `Stroke`。
- 於 `InkEngineUnitTest` 新增色票持久化與 HSV／Hex 互轉、精準局部擦除切分、橡皮擦偏好持久化、獨立螢光筆色票與 ±5° 直線吸附單元測試（全數 27 項測試通過）。

### 變更
- 精簡工具列各按鈕懸浮提示文字（如 `螢光筆`、`橡皮擦`、顏色名稱、筆寬 mm），移除冗長操作說明並避免換行。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.20.0`**。

---

## v0.19.0 — 2026-12-16 (`62fbd3e`)
**沉浸式自動隱藏系統導覽列、編輯器工具列精簡與可自訂 3 格筆寬選擇器**

### 新增
- **沉浸式自動隱藏底部導覽列（Immersive Sticky Mode）**：
  - 於 `MainActivity`（`onCreate`、`onResume`、`onWindowFocusChanged`）及進入 `EditorScreen` 時，透過 `WindowCompat.getInsetsController` 套用 `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` 並隱藏 `WindowInsetsCompat.Type.navigationBars()`，自動隱藏底部 Android 系統導覽列與 Samsung One UI 工作列（由底部上滑可短暫喚出並自動再次隱藏）。
  - 移除 `EditorScreen` 與 `HomeScreen`（包含主 `Scaffold` 之 `contentWindowInsets` 與左側導覽欄）多餘的底部 `navigationBarsPadding()`，使畫布與側邊欄完整延伸至平板螢幕底端。
- **GoodNotes 風格可自訂 3 格筆寬選擇器（`StrokeThicknessSelector` & `StrokeThicknessPreferences`）**：
  - 於 `InkToolManager.kt` 新增 `StrokeThicknessSlots` 模型與校準工具，維持預設 3 格筆寬（啟動預設選中第 1 格最細筆寬）：
    - **鋼筆**：預設 `2.5f`（`0.4 mm`）／`5.0f`（`0.8 mm`）／`9.0f`，可自訂範圍 `1.0f`（`0.2 mm`）～ `25.0f`（`4.0 mm`）。
    - **螢光筆**：獨立預設 `14.0f`／`22.0f`／`32.0f`，可自訂範圍 `6.0f` ～ `48.0f`。
  - 新增 `data/local/StrokeThicknessPreferences.kt`（`StrokeThicknessStore`／`SharedPreferencesStrokeThicknessStore`），將鋼筆與螢光筆各自的 3 組筆寬與選中格位持久化儲存於 `SharedPreferences`，跨重啟自動保留。
  - 新增 `ui/editor/StrokeThicknessSelector.kt`：工具列 3 顆圓點直徑隨實際筆寬即時等比縮放；首次點擊切換格位，再次點擊已選中格位或長按任一格位即於下方彈出 Material 3 調整視窗，內含**即時曲線筆跡預覽**（反映當前墨水顏色與螢光筆半透明度）、**mm 數值標籤**、**重設預設值按鈕**、**連續滑桿**以及左右 **`[ - ]` / `[ + ]`（`0.1 mm` 精準微調）按鈕**，點擊外部即自動關閉並保存。
  - 於 `InkEngineUnitTest` 新增 `strokeThicknessSlotsSupportDefaultsFormattingScalingAndIndependentToolPersistence` 單元測試。

### 變更
- **精簡編輯器頂部標題列與書寫工具列（`EditorScreen`）**：
  - 移除 `EditorTopTitleBar` 右上角重複的 `100%` 縮放重設按鈕與頁面範本按鈕（範本統一由左側 `PageThumbnailSidebar` 的「範本」頁籤即時套用）。
  - 移除 `EditorWritingToolbarRow` 末端的「清除本頁」垃圾桶按鈕及其確認對話框，讓書寫工具列更簡潔俐落。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.19.0`**。

---

## v0.18.0 — 2026-12-16 (`88d2c18`)
**巢狀子資料夾支援（Room v4 無損遷移、樹狀側邊欄與麵包屑路徑）**

### 新增
- **資料庫升級（Room v3 → v4）**：
  - 於 `FolderEntity`／`Folder` 新增 `parent_id`（`parentId: String?`）與索引 `index_folders_parent_id`，自動匯出 Schema `app/schemas/.../4.json`。
  - 新增 `MIGRATION_3_4`，在不遺失任何既有筆記本、頁面與資料夾的前提下無損升級；刪除父資料夾時於交易內自動將其子資料夾移至上一層（`reparentChildren`）。
- **階層資料夾樹狀管理（`HomeViewModel` & `HomeScreen`）**：
  - 左側 `HomeNavigationSidebar` 升級為可展開／收合的樹狀結構（`FolderTreeNode`，支援階層縮排、展開箭頭與遞迴筆記本計數），資料夾三點選單新增 **`新增子資料夾`**。
  - 右側資料夾檢視新增可點擊的**麵包屑路徑**（如 `微積分 > 多變量`）、頂部與空狀態 **`子資料夾`** 快速建立按鈕，以及 `SubfolderGridCard` 子資料夾卡片區。
  - 「建立新筆記本」與「移動至資料夾」對話框改採階層縮排清單呈現所有父／子資料夾。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.18.0`**。

---

## v0.17.0 — 2026-12-16 (`f26dd8d`)
**12 款 Samsung Notes 風格紙張範本與 3 欄視覺化範本選單**

### 新增
- **擴充至 12 款向量紙張範本**：於 `PageTemplate` 新增並提供 `空白頁面`、`橫線`、`橫線 (窄)`、`橫線 (寬)`、`網格`、`方格 (窄)`、`方格 (寬)`、`點陣`、`點陣 (窄)`、`點陣 (寬)`、`紅邊橫線`、`康乃爾`（4 × 3 網格）。
- **統一向量範本渲染引擎（`PageTemplateRenderer`）**：供即時畫布（`InkCanvasContainer`）、視覺化縮圖選單、頁面縮圖（`PageThumbnailRenderer`）與 `HomeScreen` 第一頁預覽共用，確保外觀一致。
- **Samsung Notes 風格視覺化範本選單（`PageTemplatePicker.kt`）**：
  - 於編輯器左側 `PageThumbnailSidebar` 底部新增懸浮分段切換 **`頁面` | `範本`**，切換至 `範本` 即可於 3 欄即時預覽並套用至當前頁面。
  - 編輯器右上角範本鈕改為開啟 3 欄 `PageTemplatePickerDialog`；書架「建立新筆記本」對話框改為視覺化橫向預覽條 `PageTemplatePreviewStrip`（附「檢視全部」按鈕）。

### 變更
- 移除 `HomeScreen` 筆記本卡片預覽區左上角重複的範本名稱文字標籤，保持第一頁內容預覽乾淨無遮擋。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.17.0`**。

---

## v0.16.0 — 2026-12-16 (`1b4d139`)
**書架頁新增筆記本按鈕移至頂部工具列**

### 變更
- 移除 `HomeScreen` 右下角 `ExtendedFloatingActionButton`（並縮減網格底部留白），讓書架右下角完全無遮擋。
- 於 `HomeTopSearchSortBar` 最右側新增與搜尋框、排序鈕高度（`40.dp`）及圓角（`20.dp`）一致的主色 **`+ 新增筆記本`** 按鈕，並微調搜尋框寬度上限與間距，同時保留空狀態中央的 `+ Create First Notebook` 引導按鈕。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.16.0`**。

---

## v0.15.1 — 2026-12-16 (`92d38c5`)
**Android 16 KB 頁面大小 ELF 對齊修復**

### 修正與變更
- **升級 ML Kit Digital Ink 至 `19.0.0`**：將 `com.google.mlkit:digital-ink-recognition` 由 `18.1.0` 升級至 **`19.0.0`**，修正 `libdigitalink.so` 原 4 KB `PT_LOAD` 未對齊導致 Android API 37 觸發 16 KB 相容性警告的問題，並同步遷移 `DigitalInkTextRecognizer` 匯入路徑至 `com.google.mlkit.vision.digitalink.recognition.*`。
- **明確設定 16 KB ZIP 對齊與依賴版本**：
  - 於 `app/build.gradle.kts` 加入 `packaging { jniLibs { useLegacyPackaging = false } }`，確保所有 `.so` 採未壓縮且 16 KB ZIP 對齊方式封裝。
  - 新增並鎖定 `androidx.graphics:graphics-path:1.1.0`；實測驗證 APK 內全數 6 個 `arm64-v8a` `.so`（`libink.so`、`libdigitalink.so`、`libonnxruntime.so`、`libonnxruntime4j_jni.so`、`libandroidx.graphics.path.so`、`libgraphics-core.so`）皆通過 `STORED`、`mod16k = 0` 與 `PT_LOAD = 16384` 檢查。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.15.1`**。

---

## v0.15.0 — 2026-12-16 (`bbe8138`)
**套索選取離線手寫轉文字（ML Kit Digital Ink）與可編輯文字區塊**

### 新增
- **離線手寫向量文字辨識（`DigitalInkTextRecognizer`）**：整合 Google ML Kit Digital Ink Recognition，直接讀取 Jetpack Ink 選取筆跡 `(x, y, t)` 座標轉為正規化且時間戳遞增之 `Ink` 與 `WritingArea`，支援繁體中文＋英文混合（`ZH_HANI_TW`）與英文（`EN_US`）；透過 `RemoteModelManager` 首次自動下載語系模型後即可 100% 離線辨識。
- **套索浮動操作列雙轉換選項**：更新 `EditorScreen` 的 `LassoActionBar`，並列提供 **`Σ 公式 (Math)`** 與 **`T 文字 (Text)`**（含下載／辨識進度指示器）、刪除與取消選取。
- **文字區塊模型、原子持久化與畫布互動圖層**：
  - 新增 `domain/model/TextBlock.kt` 與 `data/local/TextBlockFileStorage.kt`，以原子寫入持久化至 `context.filesDir/strokes/{pageId}.text.json`（並於刪除頁面／筆記本時同步清理）。
  - 新增 `TextBlockOverlayLayer` 與 `TextBlockEditDialog`，在統一頁面世界座標層 1:1 隨頁面縮放平移、支援拖曳移位、點擊編輯文字／滑桿與小中大預設調整字級／複製至剪貼簿／刪除，並納入 `PageContentSnapshot` Undo/Redo 堆疊（按 Undo 可還原回手寫筆跡）。
  - 擴充 `PageThumbnailRenderer`（`StaticLayout`）與 `NotebookThumbnailManager`，使轉換後的文字區塊同步顯示於左側頁面縮圖與 `HomeScreen` 第一頁預覽。
  - 於 `Phase4LassoAndMathTest` 新增中英文、引號與換行字元的 `TextBlockJsonCodec` 單元測試。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.15.0`**。

---

## v0.14.0 — 2026-12-16 (`e03f785`)
**書架筆記本卡片第一頁即時內容預覽與磁碟快取**

### 新增
- **第一頁縮圖產生器與磁碟快取（`NotebookThumbnailManager`）**：
  - 於 `Dispatchers.Default` 以 A4 比例（`400 × 566 px`）依序合成白紙範本／PDF 底圖、`CanvasStrokeRenderer` 向量筆跡與 `JLatexMathDrawable` 公式區塊，並於 `Dispatchers.IO` 採原子寫入快取至 `context.filesDir/thumbnails/notebook_{notebookId}.png`。
  - 內建 20 MB `LruCache` 記憶體快取、單筆記本 `Mutex` 鎖與 `thumbnailRevisions: StateFlow`，並支援舊筆記本首次載入時從第 1 頁 `.ink`／`.math.json` 延遲補產（Lazy Fallback）。
- **書架卡片即時預覽升級**：`HomeScreen` 的 `NotebookGridCard` 以第一頁白紙內容預覽（搭配左側 `6.dp` 封面色條、紙張內陰影與高對比半透明膠囊標籤／操作鈕）取代純色封面；從編輯器修改第 1 頁、切換範本或重排／刪除頁面後返回書架即可即時更新。
- 擴充 `PageDao`／`NotebookRepository` 新增 `getFirstPage(notebookId)`，並升級 `PageThumbnailRenderer` 支援自訂解析度與 PDF 背景合成。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.14.0`**。

---

## v0.13.0 — 2026-12-16 (`9474518`)
**書架頁左側導覽側邊欄、資料夾分類、搜尋排序與垃圾桶軟刪除**

### 新增
- **左側可收合導覽側邊欄（`HomeNavigationSidebar`）**：為橫向平板書架新增 `220.dp` Material 3 左側導覽面板（可由左上角選單鈕展開／收合）：
  - **主要篩選**：`所有筆記`、`已加星號`、`書籤頁面`（含即時數量徽章，點擊書籤卡片可直接跳轉至編輯器對應頁碼）。
  - **資料夾分類**：支援建立（`+ 新增資料夾`）、編輯名稱與色標、刪除自訂科目資料夾（如微積分、機率論、線性代數），於資料夾檢視內新增筆記本會自動歸類至該資料夾。
  - **底部工具**：`最近刪除`（軟刪除垃圾桶），支援單筆還原、永久刪除與「清空垃圾桶」。
- **書架頂部搜尋與排序列**：新增即時搜尋框（`搜尋筆記本...`／`搜尋書籤頁面...`）與排序切換（`最近修改`／`名稱`）。
- **筆記本卡片增強**：封面新增星號最愛切換鈕、資料夾標籤與三點選單（`移動至資料夾`、`重新命名`、`移至垃圾桶`；於垃圾桶內顯示`還原筆記本`、`永久刪除`）。
- **資料庫升級（Room v2 → v3）**：
  - 新增 `FolderEntity`（`folders` 資料表）、`FolderDao` 與自動匯出 Schema `app/schemas/.../3.json`。
  - 於 `NotebookEntity` 新增 `is_favorite`、`folder_id`（外鍵參照 `folders.id`，`ON DELETE SET NULL` 並建立索引）與 `is_trashed` 欄位。
  - 於 `PageDao` 新增 `observeBookmarkedPages()`，查詢所有非垃圾桶筆記本的書籤頁面。

### 變更
- 更新 `MyNotesApp` 導覽回呼支援 `(notebookId, initialPageIndex)` 跨頁直達，並將 `app/build.gradle.kts` 之 `versionName` 升級至 **`0.13.0`**。

---

## v0.12.0 — 2026-12-16 (`7482175`)
**編輯器頂部工具列精簡與頁面樣式中文化**

### 變更
- **移除編輯器右上角新增頁面按鈕**：於 `EditorScreen` 的 `EditorTopTitleBar` 移除重複的 `+`（新增頁面）按鈕與 `onAddPageAfterCurrent` 參數，統一保留左側頁面縮圖側邊欄（`PageThumbnailSidebar`）內的「`+ 新增頁面`」操作。
- **頁面樣式顯示名稱中文化**：更新 `domain/model/Models.kt` 的 `PageTemplate.displayName`：
  - `BLANK`：`Blank` → **`空白`**
  - `RULED`：`Ruled` → **`橫線`**
  - `GRID`：`Grid` → **`方格`**
  - 編輯器頁面樣式下拉選單、工具列懸浮提示與書架頁樣式標籤皆同步改為中文顯示。
- 更新 `app/build.gradle.kts` 之 `versionName` 至 **`0.12.0`**。

---

## 建置工具鏈與依賴升級（v0.11.0 後續）— 2026-12-15 ～ 2026-12-16 (`9233e8a` ～ `3d0497e`)
**Gradle Wrapper、Kotlin / Compose / Material 依賴版本升級與文件同步**

### 變更
- **Gradle Wrapper 升級（`8f8fed7`）**：
  - 更新 `gradle/wrapper/gradle-wrapper.properties`，將 Gradle 由 `9.6.0` 升級至 **`9.9.4`**，並同步修正 `distributionSha256Sum` 校驗碼以確保下載完整性。
- **依賴套件升級（`9233e8a`）**：
  - 更新 `gradle/libs.versions.toml`：
    - `kotlin`：`2.2.10` → **`2.5.0`**
    - `material`：`1.10.0` → **`1.14.0`**
    - `composeBom`：`2026.11.01` → **`2026.12.00`**
    - `coroutines`：`1.10.2` → **`1.11.0`**
- **文件同步（`3d0497e`）**：
  - 更新 `README.md` 技術棧版本資訊與 [Versions.md](Versions.md) 連結。

---

## v0.11.0 — 2026-12-15 (`1cd042a`)
**S Pen 工具列懸浮功能名稱提示**

### 新增
- 於 `EditorScreen` 建立 `ToolbarHoverTooltip`（Material 3 `TooltipBox` + `PlainTooltip`），並明確偵測 `PointerType.Stylus`、`PointerType.Eraser` 與 `PointerType.Mouse` 的懸浮進出事件（同時支援手指長按）。
- 為頂部標題列（返回書架、重設縮放 100%、頁面樣式、新增頁面）與整排書寫工具列（展開／收合頁面縮圖列、鋼筆、螢光筆、筆畫橡皮擦、套索選取／轉 LaTeX、5 色色票、細／中／粗筆寬、復原、重做、清除本頁）全面加上中文功能名稱提示。

---

## v0.10.0 — 2026-12-15 (`49fbd87`)
**向量筆跡紙界實際裁切刪除與筆寬世界單位校準**

### 新增
- 新增 `PageStrokeClipper`（Liang-Barsky 線段矩形裁切演算法），在落筆完成與套索拖曳移動時，將超出白紙範圍（`[0..1000, 0..1414]`）的向量筆跡實際計算邊界交點並永久裁切刪除；若筆畫進出邊界會自動拆分為獨立子筆畫。
- 新增 `pageStrokeClipperTrimsAndSplitsOutOfBoundsSegments` 單元測試。

### 變更與修正
- 重新以 **Page World Units** 校準 `StrokeWidthPreset`：Fine `2.5f`、Medium `5.0f`、Thick `9.0f`、Highlighter `16.0f / 24.0f / 34.0f`，並將筆刷幾何精度 `epsilon` 提升至 `0.05f`，改善高 DPI 平板細筆過粗問題。
- 統一 `InProgressStrokesView`（`motionEventToViewTransform = IDENTITY`、`motionEventToWorldTransform` 精確反矩陣）與 `FinishedStrokesView`（`pageToViewMatrix` 正矩陣 + `clipRect`），並忽略落在白紙外的觸控筆落筆事件，確保即時與完成筆跡零跳動且不溢出紙張。

---

## v0.9.0 — 2026-12-15 (`89f652a`)
**無框 LaTeX 公式呈現**

### 變更
- 調整 `MathBlockOverlay` 樣式：移除轉換完成的 LaTeX 公式靜止狀態外框，使其直接無縫融入筆記紙面；僅在長按拖曳移動時顯示半透明高亮與對位外框。

---

## v0.8.0 — 2026-12-15 (`7bf17b4`)
**響應式捲動工具列、畫布邊界裁切與紙張陰影優化**

### 修正與變更
- 為右半畫布 `BoxWithConstraints`、`InkCanvasContainer`、`ContinuousPagesBackground`、`MathBlockOverlayLayer` 全面加上 `.clipToBounds()`（並啟用原生 `clipChildren` / `clipToPadding`），徹底修正頁面向上捲動時紙張與格線蓋住上方書寫工具列的問題。
- 改由右側工作區 `BoxWithConstraints` 的實際 `constraints.maxWidth`／`constraints.maxHeight` 搭配 `LaunchedEffect` 即時同步視窗尺寸，開關左側縮圖側邊欄時頁面立即於右側工作區重新置中。
- 將 Fit-to-Width 基準比例調整為 `0.88f`、加大頁間距（`36f`），並將工作區背景調整為 `#E8EAED` 搭配雙層紙張立體陰影。

---

## v0.7.0 — 2026-12-15 (`1a3331a`)
**焦點雙指縮放、水平自動置中與 Fit-to-Width 100% 基準**

### 修正與變更
- 定義 Fit-to-Width 為 `100%` 縮放基準（`displayZoomPercent`），支援相對縮放 `50%`～`400%` 並以雙指中心點為焦點錨定縮放。
- 修正 `DocumentLayout.clampViewport`：當縮放後頁面寬度不超過視窗寬度時強制水平置中，避免縮小時頁面飄向右下角；嚴格限制第 1 頁頂端留白為 `24.dp`。
- 補充 Android 專案 XML 設定檔，並新增 `documentLayoutAutoCentersHorizontallyWhenFittingAndClampsTopOffset` 單元測試。

---

## v0.6.0 — 2026-12-15 (`7609e16`)
**左側可收合雙欄縮圖側邊欄與垂直連續捲動多頁畫布**

### 新增
- 新增 `PageThumbnailSidebar`：Samsung Notes / GoodNotes 風格左側可收合 2 欄 A4 縮圖側邊欄，具備頁數計數（如 `32/63`）、當前頁藍框高亮、每頁書籤切換與書籤篩選、指定頁碼跳轉對話框、「選擇」批次刪除／上下重排，以及 `+ 新增頁面`。
- 新增 `PageThumbnailCache`：於 `Dispatchers.Default` 非同步渲染範本／筆跡／LaTeX 縮圖並以 16 MB `LruCache` 快取，僅在單頁修改時局部失效。
- 新增 `DocumentLayout`，將編輯器畫布升級為垂直連續多頁捲動排版（每頁獨立維持 page-local 座標），並以右下角半透明頁碼膠囊取代舊版底部上／下一頁列。
- **資料庫升級（Room v1 → v2）**：`PageEntity` 新增 `is_bookmarked` 欄位，提供 `MIGRATION_1_2` 保留既有筆記資料；新增 `insertPageAfter` 與批次 `deletePages`。

---

## v0.5.0 — 2026-12-15 (`cc5de0b`)
**全圖層 Page World 座標系統同步修復**

### 新增與修正
- 新增 `CanvasViewportTransform` 作為單一世界／螢幕座標轉換來源，同步背景格線、完成筆跡、即時筆跡、套索選取框與 `MathBlock` 覆蓋層。
- 修正 `FinishedStrokesView` 與 `StrokeBitmapRenderer` 呼叫 `CanvasStrokeRenderer.draw(...)` 前缺少 `canvas.withMatrix(...)` 的問題，使平移／縮放時筆跡與格線完全鎖定同步移動，並確保任意位置的筆跡都能正確點陣化給 Math OCR。
- 新增 `viewportTransformRoundTripsWorldAndScreenAndAnchorsPinchZoom` 單元測試。

---

## v0.4.0 — 2026-12-15 (`202fb72`)
**自動存檔協程自我取消 Bug 修復**

### 修正
- 修復 `EditorViewModel.persistActivePageSuspend()` 誤呼叫 `debouncedSaveJob?.cancel()` 導致防抖自動存檔協程自我取消、標題列永遠卡在 `Saving…` 的問題。
- 以 `NonCancellable` 與 `try/catch` 保護存檔流程，確保寫入完成後正確更新為 `Saved`，失敗時能回復未存檔狀態並提示訊息。

---

## v0.3.0 — 2026-12-15 (`75ab388`)
**Phase 4：套索選取與離線 ONNX 數學轉 LaTeX 管線**

### 新增
- 新增 `LassoSelectionManager`：S Pen 青藍色虛線套索圈選、AABB + Ray-Casting 點在多邊形內判定、外框高亮、拖曳平移選取筆跡，以及外框上方浮動操作列（`Convert to Math (fx)`／刪除／取消選取）。
- 新增 `StrokeBitmapRenderer`：將選取筆跡強制轉為高對比純黑字、加上 `24px` 白邊並正規化高度（`128px`～`256px`）輸出至離屏 Bitmap。
- 整合 `Pix2TextOnnxMathRecognizer`、`MathBlockOverlay`（原生 `JLatexMathDrawable` 渲染、拖曳移位、點擊編輯／複製 LaTeX）與 `MathBlockFileStorage`（原子寫入 `{pageId}.math.json`），並將筆跡與數學區塊納入統一 `PageContentSnapshot` Undo/Redo 堆疊（按 Undo 可還原回手寫筆跡）。
- 新增 `Phase4LassoAndMathTest` 單元測試。

---

## v0.2.0 — 2026-12-15 (`dfd8b39`)
**Phase 3：本機持久化（Room + `ink-storage`）與書架多頁筆記管理**

### 新增
- 建立 Room v1 資料庫（`AppDatabase`、`NotebookEntity`、`PageEntity`、`NotebookDao`、`PageDao`）並開啟 Schema 匯出。
- 實作 `InkFileStorage`：以 `androidx.ink:ink-storage` 編解碼 `StrokeInputBatch` 搭配版本化二進位封裝（`"MYNK"`），採 `.tmp` + `fd.sync()` + 原子重新命名寫入 `context.filesDir/strokes/{pageId}.ink`。
- 實作 `NotebookRepositoryImpl`、`HomeScreen`（Material 3 平板書架、建立／重新命名／刪除筆記本）與 Compose `NavHost` 導覽。
- 升級 `EditorScreen` 支援 Blank／Ruled／Grid 向量背景範本、多頁切換、500ms 防抖自動存檔及 `ON_PAUSE` 立即存檔。
- 新增 `InkFileStorageTest` 單元測試。

---

## v0.1.0 — 2026-12-15 (`0ffc831`)
**Phase 2：核心手寫畫布與 S Pen 處理（MVP）**

### 新增
- 實作三層低延遲手寫架構：`InkCanvasContainer`、`FinishedStrokesView`（`CanvasStrokeRenderer`）與 `InProgressStrokesView`（`eagerInit`、`requestUnbufferedDispatch`）。
- 實作嚴格防手掌誤觸（僅 `TOOL_TYPE_STYLUS` / `TOOL_TYPE_ERASER` 觸發繪製，手指專責 2D 縮放與平移）與 S Pen 側鍵（`BUTTON_STYLUS_PRIMARY`）按住即時切換橡皮擦。
- 實作 `InkToolManager`（壓感鋼筆、半透明螢光筆、5 色色票、3 段筆寬）、`StrokeEraser`（`androidx.ink.geometry` 相交查詢）、`UndoRedoManager` 與懸浮工具列。
- 新增 `InkEngineUnitTest` 單元測試。

---

## 專案初始化與前期準備 — 2026-12-15 (`a9be631` ～ `6062310`)
**Phase 1：專案架構、依賴配置、離線 Math OCR 引擎核心與文件**

### 新增
- 完成 AGP `9.5.3`（內建 Kotlin）、Gradle `9.6.0`、KSP `2.3.15`、Jetpack Compose Material 3、`androidx.ink:*:1.0.0`、Room `2.8.5`、`onnxruntime-android:1.32.0` 與 `jlatexmath-android:0.2.0` 配置（`minSdk = 26`、`targetSdk = 35`）。
- 建立 MVVM + Clean Architecture 套件結構與 [AGENTS.md](AGENTS.md)、[README.md](README.md)。
- 下載並整合 **Pix2Text MFR 1.5** 離線 ONNX 模型與詞表至 `app/src/main/assets/math_ocr/`，實作 `Pix2TextOnnxMathRecognizer`、`MathImagePreprocessor`、`ByteLevelBpeTokenizer`、`MathLatexPostProcessor`、`LatexDrawableRenderer`、`MockMathRecognizer` 與 `MathOcrPipelineTest` 單元測試。
