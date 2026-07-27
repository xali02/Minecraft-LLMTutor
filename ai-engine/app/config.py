from pathlib import Path
from pydantic import Field, SecretStr, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

_BASE_DIR = Path(__file__).resolve().parent.parent      # app/config.py -> app -> ai-engine/


class Settings(BaseSettings):       # Fill with .env
    model_config = SettingsConfigDict(
        env_file=_BASE_DIR / ".env",
        env_file_encoding="utf-8",
        extra="ignore",     # Ignore redundant variables
    )

    host: str = "127.0.0.1"
    port: int = 8000
    deepseek_api_key: SecretStr | None = None
    deepseek_base_url: str = "https://api.deepseek.com"
    deepseek_model: str = "deepseek-v4-flash"
    deepseek_timeout_seconds: float = Field(default=30.0, gt=0)

    @field_validator("deepseek_api_key", mode="before")
    @classmethod
    def empty_key_to_none(cls, value: object) -> object:        # "" -> None
        if value is None or value == "":
            return None
        return value

settings = Settings()