from fastapi import FastAPI

from app.api.routes.health import router as health_router

app = FastAPI(title="HireMind AI", version="0.1.0", docs_url=None, redoc_url=None)
app.include_router(health_router, prefix="/internal")
