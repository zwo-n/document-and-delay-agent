from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from src.models.database import engine, Base
from src.routes.export_cases import router as export_cases_router

# 테이블 생성
Base.metadata.create_all(bind=engine)

app = FastAPI(
    title="AI 기반 통관 서류 자동 작성 및 검토 서비스",
    description="수출 정보 기반 서류 자동 작성, 검토, 지연 위험도 예측 MVP",
    version="0.1.0",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["http://localhost:3000"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(export_cases_router)


@app.get("/")
def root():
    return {
        "service": "AI 기반 통관 서류 자동 작성 및 검토 서비스",
        "version": "0.1.0",
        "disclaimer": "본 서비스는 실제 법률/통관 판단을 대체하지 않는 검토 보조 도구입니다.",
    }
