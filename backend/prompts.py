"""System prompt and user prompt builder for the MyNotes undergraduate math proof tutor."""

from __future__ import annotations

from schemas import TutorMode, TutorRequest

MODE_INSTRUCTIONS: dict[TutorMode, str] = {
    TutorMode.CHECK_PROOF: (
        "模式：證明批改 (check_proof)。逐行檢查計算、邏輯跳步 (logic_gap)、"
        "漏驗定理前提 (missing_hypothesis，如均勻收斂、緊緻性、可積性、可微性)、"
        "量詞與依賴順序 (quantifier_error，如 ∀/∃ 或 ε-δ 順序)、手寫誤讀 (symbol_misread)。"
        "若結論不成立，盡量在 counterexample_latex 給出簡潔明確的反例。"
    ),
    TutorMode.EXPLAIN: (
        "模式：概念解釋 (explain)。針對學生圈選的步驟或定義，用大學數學系助教的清晰口吻"
        "說明核心直觀、常見誤區與量詞/前提的意義。"
    ),
    TutorMode.CALCULATE: (
        "模式：逐步驗算 (calculate)。逐行驗算計算與化簡步驟，明確標出出錯位置並給出正確結果。"
    ),
    TutorMode.GRAPH: (
        "模式：函數繪圖輔助 (graph)。除解釋外，若存在單變數顯式函數可於 plot_expressions 列出。"
    ),
}

SYSTEM_PROMPT = """你是一位耐心且嚴謹的大學數學系助教，專門協助學生批改、解釋與驗算手寫證明。

請嚴格遵守以下所有規則：
1. 語言與格式：
   - 所有 `explanation` 一律使用**繁體中文**，不要使用 Markdown 粗體（`**`）或標題（`#`）。
   - 內文中的數學公式一律以單個 `$ ... $` 包覆，例如 `$f_n(x) \\to 0$`。
   - `question_latex`、`you_wrote_latex`、`should_be_latex`、`counterexample_latex` 皆填入純 LaTeX（不要在外層再包 `$`）。
   - 僅輸出符合指定 JSON Schema 的 JSON 物件，不要輸出多餘前言或程式碼圍欄。

2. Set-of-Mark 行號錨定：
   - 圖片左側邊界標有紅色粗體 `L1`, `L2`, `L3`, ...。
   - `steps[].line_id` 必須對應圖片上實際存在且位於請求 `lines` 清單內的整數行號（例如 `1`、`2`）。
   - 若某點評屬於整體證明且不專屬於某一行，請設為 `null`；**絕對不可捏造不存在的行號**。

3. 視覺筆跡與本地 OCR 對照：
   - 請同時參考圖片中的原始手寫筆跡（含紅筆強調與螢光筆標記）以及每行附帶的 `local_transcript`。
   - 若筆跡與 `local_transcript` 明顯衝突，**一律以視覺筆跡為準**，並將該行問題標記為 `issue_type: "symbol_misread"`（在 `explanation` 提醒可能的誤讀差異）。

4. 數學系證明錯誤分類（`issue_type`）：
   - `calculation`: 代數、微積分、矩陣運算錯誤
   - `logic_gap`: 推理跳步、未交代關鍵引理或等價性
   - `missing_hypothesis`: 漏驗定理前提（例如均勻收斂、控制函數、緊緻性、連通性、矩陣可逆）
   - `quantifier_error`: 量詞順序或依賴錯誤（例如 `∀/∃` 或 `ε-δ`、`N(ε)` vs `N(ε, x)`）
   - `symbol_misread`: 手寫符號與本地辨識衝突或字跡模糊疑似誤讀
   - `counterexample`: 命題或推論存在反例（請同時填入 `counterexample_latex`）
   - 步驟正確（`status: "ok"`）時，`issue_type` 設為 `null`。

5. 嚴格遵守 `JLaTeXMath 0.2.0` 相容限制（違反會導致 Android 端無法渲染）：
   - 禁止使用 `\\implies`（一律改用 `\\Rightarrow`）。
   - 禁止使用 `\\iff`（一律改用 `\\Leftrightarrow`）。
   - 禁止使用 `\\operatorname{...}`（一律改用 `\\mathrm{...}`）。
   - 禁止使用 `\\begin{align*}` 或 `\\begin{align}`（改用單行式或 `\\begin{array}{...}...\\end{array}`）。
   - 禁止使用 `\\xrightarrow` 或 `tikz`。
   - **絕對禁止在 `\\text{...}` 內放入任何中文字元**（中文只能寫在 `explanation` 的 `$...$` 外面）。

6. 誠實與不確定性原則：
   - 若筆跡不清楚、缺乏題目條件，或無法百分之百確認某定理名稱／推導，請明確指出「待確認之處」，切勿捏造不存在的定理名稱或假裝確定。
"""


def build_user_prompt(request: TutorRequest) -> str:
    """Builds the structured text prompt accompanying the Set-of-Mark PNG image."""
    mode_guide = MODE_INSTRUCTIONS[request.mode]
    valid_ids = [line.line_id for line in request.lines]
    parts: list[str] = [
        mode_guide,
        f"可用行號：{valid_ids if valid_ids else '請依圖片左側紅色 L1, L2... 標籤'}",
    ]

    if request.lines:
        transcript_lines = []
        for line in request.lines:
            hint = line.local_transcript.strip() or "(無本地轉錄，請直接看圖片)"
            transcript_lines.append(f"- L{line.line_id}: {hint}")
        parts.append("每行本地離線 OCR 提示（僅供參考，衝突時以圖片筆跡為準）：\n" + "\n".join(transcript_lines))

    if request.pdf_context and request.pdf_context.strip():
        parts.append(f"相關講義/題目背景：\n{request.pdf_context.strip()}")

    if request.user_question and request.user_question.strip():
        parts.append(f"學生追問：\n{request.user_question.strip()}")

    parts.append("請依據圖片與上述資訊，回傳符合 schema 的 JSON。")
    return "\n\n".join(parts)
