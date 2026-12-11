"""Adapter nhà cung cấp AI. Backend không biết provider nào; đổi provider chỉ sửa file này."""

import asyncio
import math
import os
from dataclasses import dataclass
from typing import Protocol

import httpx
from google import genai
from google.genai import errors, types


@dataclass(frozen=True)
class Turn:
    """Một lượt hội thoại đã chuẩn hóa: role 'user' hoặc 'model'."""

    role: str
    text: str


@dataclass(frozen=True)
class ProviderReply:
    content: str
    model: str
    prompt_tokens: int | None = None
    completion_tokens: int | None = None


class ProviderTimeout(Exception):
    """Quá deadline nội bộ."""


class ProviderError(Exception):
    """Lỗi nhà cung cấp (429, 5xx, cấu hình, mạng). Không mang nội dung lỗi gốc ra ngoài."""


class ChatProvider(Protocol):
    async def generate(self, system: str, turns: list[Turn], deadline_seconds: float) -> ProviderReply: ...


class JsonProvider(Protocol):
    async def generate_json(
        self, system: str, turns: list[Turn], response_schema: dict, deadline_seconds: float
    ) -> ProviderReply: ...


class GeminiProvider:
    """Gemini qua SDK google-genai (cấu hình GEMINI_API_KEY, GEMINI_MODEL trong .env)."""

    def __init__(self, api_key: str, model: str, max_output_tokens: int, json_max_output_tokens: int = 8192):
        self._model = model
        self._max_output_tokens = max_output_tokens
        self._json_max_output_tokens = json_max_output_tokens
        self._client = genai.Client(api_key=api_key) if api_key else None

    async def generate(self, system: str, turns: list[Turn], deadline_seconds: float) -> ProviderReply:
        if self._client is None or not self._model:
            raise ProviderError("missing provider configuration")
        contents = [types.Content(role=t.role, parts=[types.Part(text=t.text)]) for t in turns]
        config = types.GenerateContentConfig(
            system_instruction=system,
            max_output_tokens=self._max_output_tokens,
            temperature=0.4,
        )
        return await self._call(contents, config, deadline_seconds)

    async def generate_json(
        self, system: str, turns: list[Turn], response_schema: dict, deadline_seconds: float
    ) -> ProviderReply:
        """Trả JSON theo schema (chế độ JSON của Gemini). content là chuỗi thô; nơi gọi tự parse."""
        if self._client is None or not self._model:
            raise ProviderError("missing provider configuration")
        contents = [types.Content(role=t.role, parts=[types.Part(text=t.text)]) for t in turns]
        config = types.GenerateContentConfig(
            system_instruction=system,
            max_output_tokens=self._json_max_output_tokens,
            temperature=0.4,
            response_mime_type="application/json",
            response_schema=response_schema,
        )
        return await self._call(contents, config, deadline_seconds)

    async def _call(self, contents, config, deadline_seconds: float) -> ProviderReply:
        try:
            response = await asyncio.wait_for(
                self._client.aio.models.generate_content(model=self._model, contents=contents, config=config),
                timeout=deadline_seconds,
            )
        except (asyncio.TimeoutError, httpx.TimeoutException) as exc:
            raise ProviderTimeout() from exc
        except (errors.APIError, httpx.HTTPError) as exc:
            raise ProviderError(type(exc).__name__) from exc

        try:
            text = (response.text or "").strip()
        except ValueError:
            # Bị chặn bởi bộ lọc an toàn: không có phần văn bản.
            text = ""
        usage = response.usage_metadata
        return ProviderReply(
            content=text,
            model=response.model_version or self._model,
            prompt_tokens=usage.prompt_token_count if usage else None,
            completion_tokens=usage.candidates_token_count if usage else None,
        )


def gemini_from_env() -> GeminiProvider:
    return GeminiProvider(
        api_key=os.getenv("GEMINI_API_KEY", "").strip(),
        model=os.getenv("GEMINI_MODEL", "").strip(),
        max_output_tokens=int(os.getenv("AI_MAX_OUTPUT_TOKENS", "2048")),
        json_max_output_tokens=int(os.getenv("AI_JSON_MAX_OUTPUT_TOKENS", "8192")),
    )


EMBED_DIMENSIONS = 768
EMBED_MAX_TEXTS = 100


@dataclass(frozen=True)
class EmbedResult:
    model: str
    dimensions: int
    vectors: list[list[float]]


class EmbedProvider(Protocol):
    async def embed(self, texts: list[str], task_type: str, deadline_seconds: float) -> EmbedResult: ...


def l2_normalize(vector: list[float]) -> list[float]:
    """Chuẩn hóa độ dài L2 = 1 (bắt buộc với vector rút gọn còn 768 chiều)."""
    norm = math.sqrt(sum(x * x for x in vector))
    if norm == 0:
        raise ProviderError("zero vector")
    return [x / norm for x in vector]


class GeminiEmbedProvider:
    """Embedding qua SDK google-genai (GEMINI_API_KEY, GEMINI_EMBED_MODEL trong .env)."""

    def __init__(self, api_key: str, model: str, dimensions: int = EMBED_DIMENSIONS):
        self._model = model
        self._dimensions = dimensions
        self._client = genai.Client(api_key=api_key) if api_key else None

    async def embed(self, texts: list[str], task_type: str, deadline_seconds: float) -> EmbedResult:
        if self._client is None or not self._model:
            raise ProviderError("missing provider configuration")
        if not texts or len(texts) > EMBED_MAX_TEXTS:
            raise ProviderError("invalid batch size")
        config = types.EmbedContentConfig(task_type=task_type, output_dimensionality=self._dimensions)
        try:
            response = await asyncio.wait_for(
                self._client.aio.models.embed_content(model=self._model, contents=texts, config=config),
                timeout=deadline_seconds,
            )
        except (asyncio.TimeoutError, httpx.TimeoutException) as exc:
            raise ProviderTimeout() from exc
        except (errors.APIError, httpx.HTTPError) as exc:
            raise ProviderError(type(exc).__name__) from exc

        embeddings = response.embeddings or []
        if len(embeddings) != len(texts):
            raise ProviderError("embedding count mismatch")
        vectors = []
        for item in embeddings:
            values = list(item.values or [])
            if len(values) != self._dimensions:
                raise ProviderError("embedding dimension mismatch")
            vectors.append(l2_normalize(values))
        return EmbedResult(model=self._model, dimensions=self._dimensions, vectors=vectors)


def gemini_embed_from_env() -> GeminiEmbedProvider:
    return GeminiEmbedProvider(
        api_key=os.getenv("GEMINI_API_KEY", "").strip(),
        model=os.getenv("GEMINI_EMBED_MODEL", "gemini-embedding-001").strip(),
    )
