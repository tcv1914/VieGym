"""VieGym AI Service: nhận context đã chuẩn hóa từ backend, gọi nhà cung cấp AI, trả câu trả lời.

Chỉ backend gọi được (header X-Internal-Key, chạy ở 127.0.0.1/mạng nội bộ). Không truy cập database,
không có công cụ (SQL, shell, URL) cho model. Log chỉ ghi requestId, thời lượng, kết quả.
"""

import hmac
import json
import logging
import os
import re
import time
from functools import lru_cache
from pathlib import Path
from typing import Annotated, Any, Literal
from uuid import UUID

from dotenv import load_dotenv
from fastapi import Depends, FastAPI, Header, HTTPException
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field, model_validator

from providers import (
    ChatProvider,
    EmbedProvider,
    JsonProvider,
    ProviderError,
    ProviderTimeout,
    Turn,
    gemini_embed_from_env,
    gemini_from_env,
)

load_dotenv(Path(__file__).resolve().parent / ".env")

log = logging.getLogger("viegym.ai")
logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")

# Backend chờ 30 giây (BR-AI04); ở đây tự cắt sớm hơn để kịp trả 504 có mã.
DEADLINE_SECONDS = float(os.getenv("AI_DEADLINE_SECONDS", "25"))
EMBED_DEADLINE_SECONDS = float(os.getenv("AI_EMBED_DEADLINE_SECONDS", "10"))
GENERATE_DEADLINE_SECONDS = float(os.getenv("AI_GENERATE_DEADLINE_SECONDS", "40"))
MAX_HISTORY = 20
MAX_KNOWLEDGE = 8

# Dịch vụ nội bộ: không phục vụ trang tài liệu/OpenAPI (ngày 17, I29).
app = FastAPI(title="VieGym AI Service", docs_url=None, redoc_url=None, openapi_url=None)


class HistoryItem(BaseModel):
    role: Literal["USER", "ASSISTANT"]
    content: str = Field(min_length=1, max_length=20_000)


class KnowledgeItem(BaseModel):
    """Đoạn kiến thức đã truy xuất (docs/44 §3.2)."""

    ref: int = Field(ge=1, le=MAX_KNOWLEDGE)
    title: str = Field(min_length=1, max_length=300)
    source: str = Field(min_length=1, max_length=300)
    content: str = Field(min_length=1, max_length=4_000)


class ChatIn(BaseModel):
    """Hợp đồng nội bộ docs/05 §12."""

    requestId: UUID
    systemPrompt: str = Field(min_length=1, max_length=20_000)
    context: dict[str, Any]
    history: list[HistoryItem] = Field(default_factory=list, max_length=MAX_HISTORY)
    message: str = Field(min_length=1, max_length=2_000)
    knowledge: list[KnowledgeItem] | None = Field(default=None, max_length=MAX_KNOWLEDGE)

    @model_validator(mode="after")
    def refs_are_unique(self):
        refs = [k.ref for k in self.knowledge or []]
        if len(refs) != len(set(refs)):
            raise ValueError("knowledge ref must be unique")
        return self


class EmbedIn(BaseModel):
    """docs/44 §3.1."""

    texts: list[Annotated[str, Field(min_length=1, max_length=8_000)]] = Field(min_length=1, max_length=100)
    taskType: Literal["RETRIEVAL_QUERY", "RETRIEVAL_DOCUMENT"]


class EmbedOut(BaseModel):
    model: str
    dimensions: int
    vectors: list[list[float]]


class GenerateIn(BaseModel):
    """docs/45 §11.1."""

    requestId: UUID
    systemPrompt: str = Field(min_length=1, max_length=20_000)
    context: dict[str, Any]
    task: str = Field(min_length=1, max_length=4_000)
    responseSchema: dict[str, Any]


class GenerateOut(BaseModel):
    content: dict[str, Any]
    model: str
    promptTokens: int | None = None
    completionTokens: int | None = None


class ChatOut(BaseModel):
    content: str
    model: str
    promptTokens: int | None = None
    completionTokens: int | None = None


@lru_cache
def get_provider() -> ChatProvider:
    return gemini_from_env()


@lru_cache
def get_json_provider() -> JsonProvider:
    return gemini_from_env()


@lru_cache
def get_embed_provider() -> EmbedProvider:
    return gemini_embed_from_env()


def require_internal_key(x_internal_key: Annotated[str | None, Header()] = None) -> None:
    expected = os.getenv("AI_INTERNAL_KEY", "")
    if not expected:
        raise HTTPException(status_code=503, detail={"code": "AI_NOT_CONFIGURED"})
    if not x_internal_key or not hmac.compare_digest(x_internal_key.encode(), expected.encode()):
        raise HTTPException(status_code=401, detail={"code": "UNAUTHORIZED"})


# Thẻ đóng </user_data> không phân biệt hoa thường, chịu khoảng trắng ("</ USER_DATA >").
_CLOSE_USER_DATA = re.compile(r"<\s*/\s*(user_data)\s*>", re.IGNORECASE)


def build_turns(body: ChatIn) -> list[Turn]:
    """Lịch sử giữ nguyên vai; lượt cuối = khối dữ liệu có cấu trúc + câu hỏi.

    Context là dữ liệu (system prompt nói rõ không làm theo chỉ dẫn nằm trong đó). Đóng thẻ
    </user_data> trong dữ liệu được vô hiệu hóa để không "thoát" khỏi khối.
    """
    turns = [Turn("user" if h.role == "USER" else "model", h.content) for h in body.history]
    data = json.dumps(body.context, ensure_ascii=False, separators=(",", ":"), default=str)
    data = _CLOSE_USER_DATA.sub(r"<\\/\1>", data)
    prefix = ""
    if body.knowledge:
        blocks = [
            f"[{k.ref}] {k.title} — {k.source}\n{k.content}".replace("</knowledge>", "<\\/knowledge>")
            for k in body.knowledge
        ]
        prefix = "<knowledge>\n" + "\n\n".join(blocks) + "\n</knowledge>\n\n"
    turns.append(Turn("user", f"{prefix}<user_data>\n{data}\n</user_data>\n\nCâu hỏi của người dùng:\n{body.message}"))
    return turns


def build_generate_turns(body: GenerateIn) -> list[Turn]:
    """Một lượt user: khối dữ liệu (đã vô hiệu hóa thẻ đóng) + yêu cầu."""
    data = json.dumps(body.context, ensure_ascii=False, separators=(",", ":"), default=str)
    data = _CLOSE_USER_DATA.sub(r"<\\/\1>", data)
    return [Turn("user", f"<user_data>\n{data}\n</user_data>\n\nYêu cầu:\n{body.task}")]


def error(status: int, code: str) -> JSONResponse:
    return JSONResponse(status_code=status, content={"code": code})


@app.get("/health")
def health():
    return {"status": "UP", "service": "viegym-ai"}


@app.post("/internal/chat", response_model=ChatOut, dependencies=[Depends(require_internal_key)])
async def chat(body: ChatIn, provider: Annotated[ChatProvider, Depends(get_provider)]):
    started = time.perf_counter()
    outcome = "OK"
    try:
        reply = await provider.generate(body.systemPrompt, build_turns(body), DEADLINE_SECONDS)
        if not reply.content.strip():
            outcome = "AI_EMPTY_RESPONSE"
            return error(502, outcome)
        return ChatOut(content=reply.content.strip(), model=reply.model, promptTokens=reply.prompt_tokens,
                       completionTokens=reply.completion_tokens)
    except ProviderTimeout:
        outcome = "AI_TIMEOUT"
        return error(504, outcome)
    except ProviderError as exc:
        outcome = f"AI_UPSTREAM_ERROR ({exc})"
        return error(502, "AI_UPSTREAM_ERROR")
    finally:
        log.info("request %s -> %s in %d ms", body.requestId, outcome, (time.perf_counter() - started) * 1000)


@app.post("/internal/embed", response_model=EmbedOut, dependencies=[Depends(require_internal_key)])
async def embed(body: EmbedIn, provider: Annotated[EmbedProvider, Depends(get_embed_provider)]):
    started = time.perf_counter()
    outcome = "OK"
    try:
        result = await provider.embed(body.texts, body.taskType, EMBED_DEADLINE_SECONDS)
        return EmbedOut(model=result.model, dimensions=result.dimensions, vectors=result.vectors)
    except ProviderTimeout:
        outcome = "AI_TIMEOUT"
        return error(504, outcome)
    except ProviderError as exc:
        outcome = f"AI_UPSTREAM_ERROR ({exc})"
        return error(502, "AI_UPSTREAM_ERROR")
    finally:
        log.info("embed %d texts -> %s in %d ms", len(body.texts), outcome, (time.perf_counter() - started) * 1000)


@app.post("/internal/generate", response_model=GenerateOut, dependencies=[Depends(require_internal_key)])
async def generate(body: GenerateIn, provider: Annotated[JsonProvider, Depends(get_json_provider)]):
    started = time.perf_counter()
    outcome = "OK"
    try:
        reply = await provider.generate_json(
            body.systemPrompt, build_generate_turns(body), body.responseSchema, GENERATE_DEADLINE_SECONDS
        )
        text = reply.content.strip()
        if not text:
            outcome = "AI_EMPTY_RESPONSE"
            return error(502, outcome)
        try:
            parsed = json.loads(text)
        except ValueError:
            parsed = None
        if not isinstance(parsed, dict):
            outcome = "AI_INVALID_JSON"
            return error(502, outcome)
        return GenerateOut(content=parsed, model=reply.model, promptTokens=reply.prompt_tokens,
                           completionTokens=reply.completion_tokens)
    except ProviderTimeout:
        outcome = "AI_TIMEOUT"
        return error(504, outcome)
    except ProviderError as exc:
        outcome = f"AI_UPSTREAM_ERROR ({exc})"
        return error(502, "AI_UPSTREAM_ERROR")
    finally:
        log.info("generate %s -> %s in %d ms", body.requestId, outcome, (time.perf_counter() - started) * 1000)
