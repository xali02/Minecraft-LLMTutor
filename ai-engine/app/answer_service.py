# Assemble
from dataclasses import dataclass
from typing import Sequence

from app.models import AskRequest, AskResponse
from llm.deepseek import DeepSeekClient
from prompt.builder import PromptEvidence, build_messages


@dataclass(frozen=True)
class AnswerService:
    llm_client: DeepSeekClient

    async def answer(
        self,
        request: AskRequest,
        evidence: Sequence[PromptEvidence] = (),
    ) -> AskResponse:
        messages = build_messages(request, evidence)
        answer_text = await self.llm_client.generate(messages)
        sources = ["llm:deepseek", *[item.source for item in evidence]]
        return AskResponse(
            answer=answer_text,
            sources=sources,
            confidence=0.5,
            next_steps=[],
        )
