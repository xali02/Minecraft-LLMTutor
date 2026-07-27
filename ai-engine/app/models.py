"""Parse JSON from mods"""

from pydantic import BaseModel, Field


class Position(BaseModel):
    x: int
    y: int
    z: int


class InventoryEntry(BaseModel):
    item: str
    count: int = Field(ge=1)


class ModEntry(BaseModel):
    id: str
    version: str


class GameContext(BaseModel):
    position: Position
    dimension: str
    biome: str
    inventory: list[InventoryEntry]
    mods: list[ModEntry]


class AskRequest(BaseModel):
    question: str
    context: GameContext
    session_id: str | None = None


class AskResponse(BaseModel):
    answer: str
    sources: list[str]
    confidence: float = Field(ge=0.0, le=1.0)
    next_steps: list[str]
