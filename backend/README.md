# MyNotes AI Proof Tutor Proxy (`backend/`)

獨立於 Android Gradle 建置之外的 FastAPI 代理後端，負責保管 LLM API Key（嚴禁將任何金鑰寫進 APK 或 `BuildConfig`），接收 MyNotes 圈選區域的 Set-of-Mark 標記 PNG 與本地離線 OCR 轉錄提示，預設轉發至 **Google Gemini API**（OpenAI 相容端點），並驗證 JSON Schema 後回傳給 App。同時相容 OpenAI、OpenRouter、Ollama / LM Studio 等任何 OpenAI 相容 `/chat/completions` 服務。

## 環境設定與啟動步驟（Google Gemini API）

1. 到 Google AI Studio（https://aistudio.google.com/apikey）申請 `GEMINI_API_KEY`。

2. 建立並啟用虛擬環境（建議 Python 3.11+）：
   ```powershell
   cd backend
   python -m venv .venv
   .\.venv\Scripts\Activate.ps1
   pip install -r requirements.txt
   ```

3. 複製 `.env.example` 為 `.env`，填入你的金鑰與模型名稱（**請勿提交 `.env` 至 Git，也請勿將 `.env` 截圖外流**）：
   ```powershell
   Copy-Item .env.example .env
   ```
   ```env
   GEMINI_API_KEY=your_gemini_api_key_here
   # 免費層級（Free API Tier）建議先用 Flash / Flash-Lite（避免 Pro Preview 回傳 HTTP 429）：
   TUTOR_MODEL_CHECK=gemini-3.8-flash
   TUTOR_MODEL_FAST=gemini-3.5-flash-lite
   ```
   > **額度說明**：Google AI Pro（網頁／App 訂閱）與 Gemini API（AI Studio 計費層級）分開計算。若專案尚在免費 API 層級，`gemini-3.1-pro-preview` 可能額度為 `0`（回傳 `HTTP 429`）；可在 AI Studio 的 **Rate Limit** 頁面確認各模型 RPM/RPD（例如 `gemini-3.8-flash` 約 20 RPD、`gemini-3.5-flash-lite` / `gemini-3.1-flash-lite` 約 500 RPD），或於 **Billing** 啟用帳單／領取每月開發者抵免額解鎖 Pro 模型。
   >
   > 只要 `GEMINI_API_KEY` 有設定且未填 `LLM_BASE_URL`，後端會自動使用 `https://generativelanguage.googleapis.com/v1beta/openai`。
   >
   > **重要**：`uvicorn --reload` 只會監看 `.py` 檔案，**修改 `.env` 後請按 `Ctrl+C` 重啟 `uvicorn`** 才會生效。

4. 啟動 FastAPI 伺服器：
   ```powershell
   uvicorn main:app --reload --host 0.0.0.0 --port 8000
   ```

5. 健康檢查（PowerShell）：
   ```powershell
   Invoke-RestMethod http://127.0.0.1:8000/health
   ```
   確認回傳 `provider : gemini`、`api_key_configured : True`、`model_check_configured : True`。

## 改用其他相容服務

若要改接 OpenAI、OpenRouter 或本機 Ollama，只需於 `.env` 設定：
```env
LLM_API_KEY=你的金鑰（本機免金鑰可填 local）
LLM_BASE_URL=https://api.openai.com/v1
TUTOR_MODEL_CHECK=...
TUTOR_MODEL_FAST=...
```
（既有的 `OPENROUTER_API_KEY` / `OPENROUTER_BASE_URL` 仍向後相容。）

## Android 連線位址與設定方式

在 App 中圈選筆跡點 **`批改`** → 於隱私對話框點 **`設定後端`**，或點 AI 批改卡片右上 **齒輪圖示** 開啟 **AI 助教後端設定** 對話框（支援即時測試 `/health` 與免重啟套用）：

- **Android 模擬器**：`http://10.0.2.2:8000`
- **實體平板（USB 連線，最推薦）**：在電腦執行：
  ```powershell
  & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" reverse tcp:8000 tcp:8000
  ```
  然後在 App 內填入 **`http://127.0.0.1:8000`**（注意是 **`http://`**，不是 `https://`；拔插 USB 或重開平板後需再執行一次 `adb reverse`）。
  （`app/src/debug/res/xml/network_security_config.xml` 已在 Debug 組建中僅對 `10.0.2.2`、`127.0.0.1`、`localhost` 開放明文 HTTP；Release 組建維持 HTTPS。）
- **實體平板（同區域網路）**：建議透過 HTTPS 反向代理連線，避免於 Release 開放明文 HTTP。
- 未設定後端網址時，App 會自動安全降級為 `OfflineMockAiTutorClient`，並於 UI 明確顯示「示範資料」。

## API 端點

- `GET /health`：檢查服務狀態、目前供應商與環境變數是否已配置（不回傳金鑰內容）。
- `POST /v1/tutor/check`：對應 Android `TutorRequest` / `TutorResponse` Pydantic Schema；若上游 gateway 拒絕 `json_schema`，會自動退回 `json_object` 重試並以 Pydantic 嚴格驗證。
