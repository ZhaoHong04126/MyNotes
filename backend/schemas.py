"""Pydantic models matching Android MyNotes `AiTutorModels.kt` wire schema exactly."""

from __future__ import annotations

from enum import Enum
from typing import Literal

from pydantic import BaseModel, Field


class TutorMode(str, Enum):
    CHECK_PROOF = "check_proof"
    EXPLAIN = "explain"
    CALCULATE = "calculate"
    GRAPH = "graph"


class ProofIssueType(str, Enum):
    CALCULATION = "calculation"
    LOGIC_GAP = "logic_gap"
    MISSING_HYPOTHESIS = "missing_hypothesis"
    QUANTIFIER_ERROR = "quantifier_error"
    SYMBOL_MISREAD = "symbol_misread"
    COUNTEREXAMPLE = "counterexample"


class TutorLinePayload(BaseModel):
    line_id: int = Field(ge=1, description="1-based Set-of-Mark line ID matching red margin labels L1, L2, ...")
    local_transcript: str = Field(default="", description="Optional local OCR hint from TeXlet / ML Kit")


class TutorRequest(BaseModel):
    mode: TutorMode
    image_png_base64: str = Field(min_length=1, description="Base64-encoded PNG image with L1, L2... labels")
    lines: list[TutorLinePayload] = Field(default_factory=list)
    pdf_context: str | None = None
    user_question: str | None = None


class TutorStepFeedback(BaseModel):
    line_id: int | None = Field(default=None, description="1-based line ID present in request.lines, or null")
    status: Literal["ok", "warning", "error"]
    issue_type: ProofIssueType | None = None
    you_wrote_latex: str | None = None
    should_be_latex: str | None = None
    counterexample_latex: str | None = None
    explanation: str = ""


class TutorResponse(BaseModel):
    question_latex: str = ""
    overall_verdict: Literal["valid", "has_gap", "invalid"]
    recognized_lines: list[str] = Field(default_factory=list)
    steps: list[TutorStepFeedback] = Field(default_factory=list)
    plot_expressions: list[str] = Field(default_factory=list)
