# MyNotes v0.34 測試清單（QA Checklist）

- **適用版本**：`v0.34.0` ～ `v0.34.152`（對應 Commit：`25442ce` ～ `4282544`）
- **版本基準**：`app/build.gradle.kts` → `versionName = "0.34.152"`、`targetSdk = 37`
- **參考紀錄**：`Versions.md` 與 `git diff 25442ce..HEAD`
- **整理日期**：2026-12-23

### 測試環境紀錄（填寫用）
- 裝置型號 / OS 版本：
- APK ABI：`arm64-v8a` / `x86_64`
- S Pen 型號 / 是否開啟 TalkBack：
- 測試結果摘要：⬜ 全部通過　⬜ 部分待修

---

## 一、自動化前置檢查

在開始實機測試前，建議先執行單元測試排除純邏輯與幾何解析回歸：

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

- [ ] `:app:testDebugUnitTest` 全部通過
- [ ] `:app:assembleDebug` 編譯打包成功

---

## 二、高優先：新增功能與實質行為變更

### 1. 自訂元素設計器（`v0.34.0` 新增、`v0.34.152` 調整）
> 相關檔案：`ui/home/ElementDesignerScreen.kt`、`ui/home/HomeElementsLibraryContent.kt`、`ui/MyNotesApp.kt`

- [ ] **入口與導覽**：從書架左側「元素庫」可看到「設計素材畫板」與「匯入圖片」入口，點擊進入與返回流暢。
- [ ] **S Pen 手繪與防誤觸**：
  - [ ] 鋼筆與螢光筆皆可正常繪製，3 格粗細、色票與自訂顏色選色器切換即時生效。
  - [ ] 手指觸控畫布**不會**畫出筆跡（嚴格防手掌誤觸）。
- [ ] **S Pen 側鍵暫時橡皮擦**：按住側鍵時標題列副標題切換為「`S Pen 側鍵橡皮擦`」並可正常擦除筆畫；放開後恢復繪製。
- [ ] **快速點畫與無障礙（`v0.34.152` 新增 `performClick()`）**：
  - [ ] 連續快速落筆／點畫無異常音效、延遲或閃退。
  - [ ] （選測）開啟 TalkBack 時無障礙焦點與操作正常。
- [ ] **畫板工具按鈕**：
  - [ ] 「參考格線」開關可正常顯示／隱藏輔助格線。
  - [ ] 復原（Undo）、重做（Redo）、清除畫板狀態與圖示啟用條件正確。
- [ ] **返回攔截**：
  - [ ] 畫板有筆跡時，點擊左上角返回或系統返回手勢會跳出「`捨棄尚未儲存的設計？`」確認視窗。
  - [ ] 點選「繼續繪製」保留筆跡；點選「離開」返回元素庫。
  - [ ] 空白畫板返回時直接離開，不跳確認對話框。
- [ ] **儲存素材至元素庫**：
  - [ ] 「儲存素材」對話框可輸入名稱，並正確顯示目標分類清單（含巢狀子分類展開縮排）。
  - [ ] 儲存後素材以**緊密裁切的透明背景 PNG** 出現在對應分類，**不包含**參考格線與棋盤格背景。
  - [ ] 回到筆記編輯器可從 `ElementsPopover` 插入該自訂素材，並正常縮放與移動。

---

### 2. 書架搜尋欄遷移（`v0.34.152` 重構重點）
> 相關檔案：`ui/home/HomeScreen.kt`（由 `BasicTextField(value, onValueChange)` 改為 `BasicTextField(state = rememberTextFieldState)` + 雙向 `LaunchedEffect` / `snapshotFlow` 同步）

- [ ] **中文輸入法（IME）**：使用注音／拼音輸入中文時，組字中、選字上屏與刪字順暢，不吞字、不漏字、游標不亂跳、無閃爍。
- [ ] **英文與混合關鍵字搜尋**：即時篩選結果正確，無明顯卡頓。
- [ ] **雙向狀態同步與清除**：
  - [ ] 搜尋無結果時顯示空狀態畫面（`HomeShelfEmptyState` 參數順序已調整）。
  - [ ] 點擊空狀態的「清除搜尋」按鈕，搜尋框文字與清單同步清空恢復。
  - [ ] 切換側邊欄不同分類後再返回，搜尋框文字與篩選結果一致，無殘留狀態。
- [ ] **卡片點擊與長按互動**：移除冗餘 `@OptIn` 後，確認側邊欄資料夾項目、子資料夾卡片、筆記本卡片的點擊、長按與三點選單皆正常。

---

### 3. `MutableStrokeInputBatch.toImmutable()` 移除回歸（`v0.34.111` / `v0.34.129`）
> 已改為直接傳入 `Stroke(brush, inputs)`，需實機確認以下 **5 大路徑** 在渲染、Undo/Redo 與存檔重開後皆無異常或閃退。

- [ ] **局部橡皮擦**（`engine/ink/InkEraserEngine.kt`）
  - [ ] 切斷單一筆畫後，剩餘筆段的外觀、壓感、傾角與時間戳正常。
  - [ ] 切斷後的筆段可繼續擦除、Undo/Redo、儲存並重開 App 後仍完好。
- [ ] **套索選取操作**（`engine/ink/LassoSelectionManager.kt`）
  - [ ] 同時框選筆跡、公式區塊與文字區塊，虛線框與浮動操作列位置正確。
  - [ ] 測試同步拖曳移動、四角等比縮放、換色／改粗細、剪下與跨頁貼上。
  - [ ] 執行 Undo/Redo 與存檔重開後無掉筆或變形。
- [ ] **紙面邊界裁切**（`engine/ink/PageStrokeClipper.kt`）
  - [ ] 將筆畫寫出 A4 頁面邊緣外，確認裁切保留之筆段正常渲染，重開 App 後不異常延伸或遺失。
- [ ] **智慧直線螢光筆**（`engine/ink/StraightLineHighlighter.kt`）
  - [ ] 繪製斜線與接近水平／垂直（`±5°` 自動吸附）的直線螢光標記。
  - [ ] 提筆定型後透明度、粗細與位置正確，重開 App 後一致。
- [ ] **幾何圖形辨識與吸附**（`engine/shape/ShapeRecognizer.kt`、`engine/shape/ShapeStrokeBuilder.kt`）
  - [ ] 直線（含 `±5°` 水平／垂直吸附，以及鋼筆 Draw & Hold 停頓後繼續拖曳微調終點）
  - [ ] 三角形
  - [ ] 矩形／正方形（近等邊時自動規整為正方形）
  - [ ] 圓形／橢圓（含細長橢圓與接近正圓）
  - [ ] 五角星（一筆畫五芒星與 10 頂點外框星形）
  - [ ] 不規則曲線不會被誤判吸附成幾何圖形
  - [ ] 辨識後的圖形可正常被橡皮擦擦除、套索選取與存檔重開。

---

## 三、中優先：KTX 轉換、持久化與渲染回歸

### 4. 工具設定跨重啟持久化（`v0.34.1` 改用 `SharedPreferences.edit { ... }`）
> 相關檔案：`EraserPreferences.kt`、`HighlighterPreferences.kt`、`InkColorPalettePreferences.kt`、`LaserPointerPreferences.kt`、`PenPreferences.kt`、`StrokeThicknessPreferences.kt`

修改下列各設定後，**完全關閉 App 再重新開啟**，確認設定完整保留：

- [ ] 鋼筆設定（筆刷樣式、粗細、智慧直線開關）
- [ ] 螢光筆設定（粗細、透明度、直線開關）
- [ ] 橡皮擦設定（整筆／局部模式、大小預設、僅擦除螢光筆開關）
- [ ] 色票設定（新增自訂色、編輯顏色、選中格位）
- [ ] 3 格筆寬選擇器（鋼筆與螢光筆各自獨立數值與選中格位）
- [ ] 雷射游標設定（光束樣式、彩虹／單色模式）

### 5. 元素庫儲存、圖片匯入與內建預設
> 相關檔案：`data/local/ElementLibraryStorage.kt`、`engine/elements/BuiltinElementPresets.kt`、`engine/elements/ElementStrokeBinder.kt`

- [ ] 從相簿匯入大尺寸圖片至元素庫：縮圖清晰無變形、無 OOM 或閃退。
- [ ] 重開 App 後，自訂元素、分類資料夾與「最近使用」列表仍完整保留。
- [ ] 檢查內建預設外觀無偏移或錯位：`Important`／`Example`／`Proof` 膠囊標籤、3D 座標軸箭頭、便條紙。
- [ ] **元素綁定筆跡**：在元素／便條紙上書寫後，移動元素、縮放、局部擦除部分筆跡，確認綁定筆跡正確跟隨且不錯亂。

### 6. 筆跡檔案、頁面索引與縮圖渲染
> 相關檔案：`data/local/InkFileStorage.kt`、`data/local/NotebookThumbnailManager.kt`、`engine/ink/PageThumbnailRenderer.kt`、`data/repository/NotebookRepositoryImpl.kt`

- [ ] 在同一頁混合多種筆刷繪製後存檔，重開 App 確認筆畫順序、顏色與粗細完全一致。
- [ ] 建立同時包含以下內容的頁面，檢查**編輯器左側縮圖**與**書架首頁封面縮圖**：
  - [ ] 手繪筆跡（含螢光筆）
  - [ ] 已旋轉角度的元素貼紙／內建向量圖示
  - [ ] 多色文字區塊
  - [ ] `$ ... $` 行內混合公式區塊
  - [ ] PDF 匯入頁面背景（首頁封面縮圖）
- [ ] 刪除筆記本**中間頁**後，確認剩餘頁面順序、頁碼與縮圖索引正確更新。

### 7. 其他 `v0.34.x` 觸及模組抽檢
- [ ] **行內公式解析**（`domain/model/RichTextMathBlock.kt`）：
  - [ ] 純文字、單錢號 `$x^2$`、雙錢號 `$$\frac{1}{2}$$` 顯示正常。
  - [ ] 孤立單個 `$`（例如價格 `$100`）不會被誤判為公式。
- [ ] **雷射游標**（`engine/ink/LaserPointer.kt`）：
  - [ ] 閱讀模式下彩虹配色、實心／中空／光點 3 種樣式正常。
  - [ ] 筆尖原地停頓時維持點亮，提筆後平滑淡出。
- [ ] **頁面範本選擇器**（`ui/components/PageTemplatePicker.kt`）：
  - [ ] 側邊欄切換至「範本」頁籤，橫向預覽條顯示正常且點擊可即時套用至當前頁面。

---

## 四、環境與依賴升級相容性（`v0.34.0`）

> `app/build.gradle.kts` / `gradle/libs.versions.toml`：`targetSdk` `35` → **`37`**、`coreKtx` **`1.20.0`**、`activityCompose` **`1.13.1`**

- [ ] 沉浸式隱藏底部導覽列與狀態列安全區距正常（書架、編輯器、元素設計器皆無遮擋）。
- [ ] 系統返回手勢攔截正常（設計器捨棄確認、編輯器自動存檔離開、閱讀全螢幕退出）。
- [ ] 元素庫從系統相簿選取圖片（Visual Media Picker）權限與回傳流程正常。
- [ ] 確認打包／安裝的 ABI Split APK（`arm64-v8a` / `x86_64`）可在目標裝置正常安裝與啟動。

---

## 五、可跳過手動測試的項目

以下改動僅為程式碼清理或靜態警告修正，無執行期行為變化，可免測：
- 純 KDoc 註解與英文拼寫修正（例如 `MyNotesApp.kt`、`TextBlock.kt`、`Notebookshelf` → `notebook shelf` 等）。
- 區域變數與常數重新命名（例如 `baos` → `outputStream`、`reindexed` → `updatedPages`、`delimLen` → `delimiterLength` 等）。
- 未使用的死碼與冗餘成員移除（例如 `UndoRedoManager.redoDepth`、`StrokeEraser.eraseIntersectingStrokes`、`HomeViewModel.toggleSortOrder`、`Element.COLLECTION_MATH`、`PenStyle.PENCIL_ALPHA` 等）。
