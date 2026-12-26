"""Standalone FastAPI proxy backend for MyNotes MVP 1 AI Proof Tutor.

Supports Google Gemini API (`GEMINI_API_KEY`, default OpenAI-compatible endpoint) as well as any
OpenAI-compatible Chat Completions endpoint (`LLM_API_KEY` + `LLM_BASE_URL`, or legacy
`OPENROUTER_API_KEY` + `OPENROUTER_BASE_URL`).

Keeps LLM API keys strictly server-side (never bundled into the Android APK).
"""

from __future__ import annotations

import json
import logging
import os
import re
from pathlib import Path
from typing import Any

import httpx
from dotenv import load_dotenv
from fastapi import FastAPI, HTTPException
from pydantic import ValidationError

from prompts import SYSTEM_PROMPT, build_user_prompt
from schemas import TutorMode, TutorRequest, TutorResponse

load_dotenv(dotenv_path=Path(__file__).resolve().parent / ".env")

logger = logging.getLogger("mynotes.tutor")
logging.basicConfig(level=logging.INFO)

GEMINI_OPENAI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/openai"
OPENROUTER_DEFAULT_BASE_URL = "https://openrouter.ai/api/v1"

app = FastAPI(
    title="MyNotes AI Proof Tutor Proxy",
    version="0.2.0",
    description="Opt-in multimodal math proof checking proxy for MyNotes (Gemini & OpenAI-compatible).",
)

CODE_FENCE_RE = re.compile(r"^```(?:json)?\s*(.*?)\s*```$", re.DOTALL | re.IGNORECASE)


def _resolve_provider_config() -> tuple[str, str, str]:
    """Resolves (provider_name, api_key, base_url) dynamically from environment variables."""
    gemini_key = os.getenv("GEMINI_API_KEY", "").strip()
    generic_key = os.getenv("LLM_API_KEY", "").strip()
    openrouter_key = os.getenv("OPENROUTER_API_KEY", "").strip()

    explicit_base_url = (
        os.getenv("LLM_BASE_URL", "").strip()
        or os.getenv("OPENROUTER_BASE_URL", "").strip()
    ).rstrip("/")

    if generic_key:
        provider = "custom" if explicit_base_url else "gemini"
        return provider, generic_key, explicit_base_url or GEMINI_OPENAI_BASE_URL

    if gemini_key:
        return "gemini", gemini_key, explicit_base_url or GEMINI_OPENAI_BASE_URL

    if openrouter_key:
        return "openrouter", openrouter_key, explicit_base_url or OPENROUTER_DEFAULT_BASE_URL

    return "unconfigured", "", explicit_base_url or GEMINI_OPENAI_BASE_URL


def _select_model(mode: TutorMode) -> str:
    model_check = os.getenv("TUTOR_MODEL_CHECK", "").strip()
    model_fast = os.getenv("TUTOR_MODEL_FAST", "").strip()
    if mode == TutorMode.CHECK_PROOF:
        return model_check or model_fast
    return model_fast or model_check


def _extract_json_object(raw_text: str) -> dict[str, Any]:
    text = raw_text.strip()
    match = CODE_FENCE_RE.match(text)
    if match:
        text = match.group(1).strip()

    try:
        parsed = json.loads(text)
        if isinstance(parsed, dict):
            return parsed
    except json.JSONDecodeError:
        pass

    start = text.find("{")
    end = text.rfind("}")
    if start != -1 and end > start:
        parsed = json.loads(text[start : end + 1])
        if isinstance(parsed, dict):
            return parsed

    raise ValueError("Model output did not contain a valid JSON object.")


def _sanitize_line_ids(response: TutorResponse, valid_line_ids: set[int]) -> TutorResponse:
    if not valid_line_ids:
        return response
    sanitized_steps = []
    for step in response.steps:
        if step.line_id is not None and step.line_id not in valid_line_ids:
            sanitized_steps.append(step.model_copy(update={"line_id": None}))
        else:
            sanitized_steps.append(step)
    return response.model_copy(update={"steps": sanitized_steps})


def _build_payload(
    model: str,
    user_prompt: str,
    image_png_base64: str,
    response_format: dict[str, Any],
) -> dict[str, Any]:
    return {
        "model": model,
        "temperature": 0.1,
        "messages": [
            {"role": "system", "content": SYSTEM_PROMPT},
            {
                "role": "user",
                "content": [
                    {"type": "text", "text": user_prompt},
                    {
                        "type": "image_url",
                        "image_url": {
                            "url": f"data:image/png;base64,{image_png_base64}",
                        },
                    },
                ],
            },
        ],
        "response_format": response_format,
    }


@app.get("/health")
async def health() -> dict[str, Any]:
    """Liveness and configuration readiness probe (never exposes secrets)."""
    provider, api_key, base_url = _resolve_provider_config()
    model_check = os.getenv("TUTOR_MODEL_CHECK", "").strip()
    model_fast = os.getenv("TUTOR_MODEL_FAST", "").strip()
    return {
        "status": "ok",
        "provider": provider,
        "base_url": base_url,
        "api_key_configured": bool(api_key),
        "model_check_configured": bool(model_check or model_fast),
        "model_fast_configured": bool(model_fast or model_check),
    }


@app.post("/v1/tutor/check", response_model=TutorResponse)
async def check_tutor(request: TutorRequest) -> TutorResponse:
    """Forwards a Set-of-Mark handwriting image + local transcripts to Gemini (or compatible LLM)."""
    provider, api_key, base_url = _resolve_provider_config()
    if not api_key:
        raise HTTPException(
            status_code=503,
            detail="後端尚未設定 GEMINI_API_KEY（或 LLM_API_KEY / OPENROUTER_API_KEY），請先於 backend/.env 設定金鑰。",
        )

    model = _select_model(request.mode)
    if not model:
        raise HTTPException(
            status_code=503,
            detail="後端尚未設定 TUTOR_MODEL_CHECK（或 TUTOR_MODEL_FAST）。",
        )

    user_prompt = build_user_prompt(request)
    response_schema = TutorResponse.model_json_schema()

    primary_format: dict[str, Any] = {
        "type": "json_schema",
        "json_schema": {
            "name": "tutor_response",
            "strict": False,
            "schema": response_schema,
        },
    }
    fallback_format: dict[str, Any] = {"type": "json_object"}

    headers = {
        "Authorization": f"Bearer {api_key}",
        "Content-Type": "application/json",
    }
    endpoint = f"{base_url}/chat/completions"

    logger.info(
        "Dispatching tutor request provider=%s mode=%s model=%s line_count=%d",
        provider,
        request.mode.value,
        model,
        len(request.lines),
    )

    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(60.0, connect=15.0)) as client:
            upstream = await client.post(
                endpoint,
                headers=headers,
                json=_build_payload(model, user_prompt, request.image_png_base64, primary_format),
            )
            # If an OpenAI-compatible gateway rejects Pydantic $defs/$ref json_schema with HTTP 400,
            # retry once using json_object mode and validate strictly with Pydantic locally.
            if upstream.status_code == 400 and "response_format" in upstream.text.lower():
                logger.info(
                    "Provider rejected json_schema response_format; retrying with json_object"
                )
                upstream = await client.post(
                    endpoint,
                    headers=headers,
                    json=_build_payload(model, user_prompt, request.image_png_base64, fallback_format),
                )
    except httpx.TimeoutException as exc:
        raise HTTPException(status_code=504, detail="上游模型服務回應逾時。") from exc
    except httpx.HTTPError as exc:
        raise HTTPException(status_code=502, detail=f"無法連線至上游模型服務：{exc}") from exc

    if upstream.status_code >= 400:
        snippet = upstream.text.strip()[:240]
        logger.warning("Upstream error provider=%s status=%d", provider, upstream.status_code)
        raise HTTPException(
            status_code=502,
            detail=f"上游模型服務回傳錯誤（HTTP {upstream.status_code}）：{snippet}",
        )

    try:
        data = upstream.json()
        raw_content = data["choices"][0]["message"]["content"]
        if isinstance(raw_content, list):
            raw_content = "".join(
                part.get("text", "") for part in raw_content if isinstance(part, dict)
            )
        parsed_obj = _extract_json_object(str(raw_content))
        validated = TutorResponse.model_validate(parsed_obj)
    except (KeyError, IndexError, TypeError, ValueError, ValidationError) as exc:
        logger.warning("Failed to parse/validate upstream tutor response: %s", exc)
        raise HTTPException(
            status_code=502,
            detail=f"模型回傳格式不符合 TutorResponse schema：{exc}",
        ) from exc

    valid_ids = {line.line_id for line in request.lines}
    return _sanitize_line_ids(validated, valid_ids)
