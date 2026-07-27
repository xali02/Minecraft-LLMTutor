from dataclasses import dataclass
from typing import Literal, Sequence, TypedDict

import httpx
from pydantic import SecretStr

class ChatMessage(TypedDict):
    role: Literal["system", "user", "assistant"]
    content: str

class DeepSeekError(RuntimeError):      # Output HTTP 502 in main.py
    pass

@dataclass(frozen=True)
class DeepSeekClient:
    http_client: httpx.AsyncClient
    api_key: SecretStr | None       # Use get_secret_value() to get
    base_url: str
    model: str

    async def generate(self, messages: Sequence[ChatMessage]) -> str:
# 1. API exist?
        if self.api_key is None:
            raise DeepSeekError("DEEPSEEK_API_KEY is not configured")
# 2. Build, send HTTP POST request
        try:
            response = await self.http_client.post(
                f"{self.base_url.rstrip('/')}/chat/completions",
                headers={
                    "Authorization": f"Bearer {self.api_key.get_secret_value()}",   # Authorization: Bearer sk-xxx
                    "Content-Type": "application/json",
                },
                json={
                    "model": self.model,
                    "messages": list(messages),
                    "stream": False,
                },
            )
        except httpx.TimeoutException as error:
            raise DeepSeekError("DeepSeek request timed out") from error
        except httpx.RequestError as error:
            raise DeepSeekError(f"DeepSeek request failed: {error}") from error
# 3. Verify HTTP status code (401 Unauthorized, 429 exceeding frequency limit, 500 server crash)
        if not response.is_success:
            raise DeepSeekError(f"DeepSeek returned HTTP {response.status_code}")
# 4. Parse Response (OpenAI/DeepSeek)
        try:
            content = response.json()["choices"][0]["message"]["content"]
        except (ValueError, KeyError, IndexError, TypeError) as error:
            raise DeepSeekError("DeepSeek returned an invalid response") from error
# 5. Content Verification
        if not isinstance(content, str) or not content.strip():
            raise DeepSeekError("DeepSeek returned an empty answer")
        return content.strip()      # Clean line breaks/space
