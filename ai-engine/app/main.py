"""
HTTP Port 
Mod (POST /ask) -> 'ask' in main.py -> AnswerService -> DeepSeek -> Mod
"""
import logging
from contextlib import asynccontextmanager

import httpx
from fastapi import FastAPI, HTTPException, Request

from app.answer_service import AnswerService
from app.config import settings
from app.models import AskRequest, AskResponse
from llm.deepseek import DeepSeekClient, DeepSeekError

logger = logging.getLogger(__name__)

def create_answer_service(http_client: httpx.AsyncClient) -> AnswerService:
    llm_client = DeepSeekClient(
        http_client=http_client,
        api_key=settings.deepseek_api_key,
        base_url=settings.deepseek_base_url,
        model=settings.deepseek_model,
    )
    return AnswerService(llm_client=llm_client)

# Create Instance
@asynccontextmanager
async def lifespan(app: FastAPI):
    timeout = httpx.Timeout(settings.deepseek_timeout_seconds)
    async with httpx.AsyncClient(timeout=timeout) as http_client:   # Closed when timeout
        app.state.answer_service = create_answer_service(http_client)   # Activated
        yield       # Running


app = FastAPI(      # object, in run.py (app.main:app)
    title="MCTutor AI Engine",
    description="Local AI Engine with DeepSeek integration",
    version="0.2.0",
    lifespan=lifespan,
)

# Mod - Python, PromptEvidence [source, content], Now only provide request as source
@app.post("/ask", response_model=AskResponse)
async def ask(request: AskRequest, http_request: Request) -> AskResponse:
    logger.info(
        "POST /ask question=%r dimension=%s biome=%s inventory_items=%d mods=%d session_id=%r",
        request.question,
        request.context.dimension,
        request.context.biome,
        len(request.context.inventory),
        len(request.context.mods),
        request.session_id,
    )
    answer_service: AnswerService = http_request.app.state.answer_service
    try:
        return await answer_service.answer(request)
    except DeepSeekError as error:
        logger.exception("DeepSeek call failed")
        raise HTTPException(status_code=502, detail=str(error)) from error
