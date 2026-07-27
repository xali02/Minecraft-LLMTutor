"""Entry point: uvicorn app.main:app bound to loopback."""

import logging
import uvicorn
from app.config import settings

logging.basicConfig(
    level=logging.INFO,        # Filter Debug out of logs
    format="%(asctime)s %(levelname)s %(name)s: %(message)s",
)


def main() -> None:
    uvicorn.run(
        "app.main:app",
        host=settings.host,
        port=settings.port,
        reload=False,
    )


if __name__ == "__main__":
    main()