from fastapi import FastAPI

from app.api.routes.health import router as health_router
from app.api.routes.ranking import router as ranking_router
from app.api.routes.embeddings import router as embedding_router
from app.api.routes.resumes import router as resumes_router

app = FastAPI(title="HireMind AI", version="0.1.0", docs_url=None, redoc_url=None)
app.include_router(health_router, prefix="/internal")
app.include_router(resumes_router, prefix="/internal")
app.include_router(embedding_router, prefix="/internal")
app.include_router(ranking_router, prefix="/internal")
