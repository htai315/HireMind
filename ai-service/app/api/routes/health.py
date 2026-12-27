from typing import Literal

from fastapi import APIRouter
from pydantic import BaseModel

router = APIRouter(tags=["health"])


class Health(BaseModel):
    status: Literal["UP"] = "UP"
    service: Literal["hiremind-ai"] = "hiremind-ai"


@router.get("/health", operation_id="internalHealth")
async def health() -> Health:
    """Process readiness only. No model or CV processing is started here."""
    return Health()
