import os
import uuid
import json
from fastapi import APIRouter, Depends, HTTPException, UploadFile, File, Form
from sqlalchemy.orm import Session
from typing import Optional
from pydantic import BaseModel

from src.models.database import get_db
from src.dependencies import (
    export_case_service,
    document_generation_service,
    regulation_search_service,
    validation_service,
    risk_prediction_service,
    report_service,
    history_service,
    notification_service,
    ocr_provider,
)

router = APIRouter(prefix="/api/export-cases", tags=["Export Cases"])

UPLOAD_DIR = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(__file__))), "uploads")
os.makedirs(UPLOAD_DIR, exist_ok=True)


# === Pydantic Schemas ===

class ExportCaseCreate(BaseModel):
    title: str
    export_country: str
    import_country: str
    item_name: str
    hs_code: Optional[str] = None
    product_description: Optional[str] = None
    quantity: Optional[int] = None
    unit: Optional[str] = None
    total_price: Optional[float] = None
    currency: Optional[str] = "USD"
    origin_country: Optional[str] = None
    transport_mode: Optional[str] = None
    departure_port: Optional[str] = None
    arrival_port: Optional[str] = None
    exporter_info: Optional[str] = None  # JSON string
    importer_info: Optional[str] = None  # JSON string
    notes: Optional[str] = None


class ExportCaseUpdate(BaseModel):
    title: Optional[str] = None
    export_country: Optional[str] = None
    import_country: Optional[str] = None
    item_name: Optional[str] = None
    hs_code: Optional[str] = None
    product_description: Optional[str] = None
    quantity: Optional[int] = None
    unit: Optional[str] = None
    total_price: Optional[float] = None
    currency: Optional[str] = None
    origin_country: Optional[str] = None
    transport_mode: Optional[str] = None
    departure_port: Optional[str] = None
    arrival_port: Optional[str] = None
    exporter_info: Optional[str] = None
    importer_info: Optional[str] = None
    notes: Optional[str] = None
    status: Optional[str] = None


class DocumentUpdateBody(BaseModel):
    content: str


class CustomsHistoryCreate(BaseModel):
    submitted_at: Optional[str] = None
    cleared_at: Optional[str] = None
    actual_duration_days: Optional[int] = None
    has_correction_request: bool = False
    correction_reason: Optional[str] = None
    rejected: bool = False
    final_document_path: Optional[str] = None
    memo: Optional[str] = None


# === CRUD Endpoints ===

@router.post("")
def create_export_case(data: ExportCaseCreate, db: Session = Depends(get_db)):
    case = export_case_service.create(db, data.model_dump())
    return _case_to_dict(case)


@router.get("")
def list_export_cases(db: Session = Depends(get_db)):
    cases = export_case_service.get_all(db)
    return [_case_to_dict(c) for c in cases]


@router.get("/{case_id}")
def get_export_case(case_id: int, db: Session = Depends(get_db)):
    case = export_case_service.get_by_id(db, case_id)
    if not case:
        raise HTTPException(status_code=404, detail="수출 건을 찾을 수 없습니다.")
    return _case_to_dict(case)


@router.put("/{case_id}")
def update_export_case(case_id: int, data: ExportCaseUpdate, db: Session = Depends(get_db)):
    case = export_case_service.update(db, case_id, data.model_dump(exclude_unset=True))
    if not case:
        raise HTTPException(status_code=404, detail="수출 건을 찾을 수 없습니다.")
    return _case_to_dict(case)


# === Document Recommendation ===

@router.post("/{case_id}/recommend-documents")
async def recommend_documents(case_id: int, db: Session = Depends(get_db)):
    case = _get_case_or_404(db, case_id)
    docs = await regulation_search_service.recommend_documents(db, case)
    return [{"id": d.id, "document_type": d.document_type, "required": d.required,
             "reason": d.reason, "regulation_reference": d.regulation_reference} for d in docs]


# === Document Generation ===

@router.post("/{case_id}/generate-documents")
async def generate_documents(case_id: int, db: Session = Depends(get_db)):
    case = _get_case_or_404(db, case_id)
    docs = await document_generation_service.generate_documents(db, case)
    return [{"id": d.id, "document_type": d.document_type, "content": d.content,
             "version": d.version, "created_at": d.created_at.isoformat()} for d in docs]


@router.get("/{case_id}/documents")
def get_documents(case_id: int, db: Session = Depends(get_db)):
    docs = document_generation_service.get_documents(db, case_id)
    return [{"id": d.id, "document_type": d.document_type, "content": d.content,
             "version": d.version, "created_at": d.created_at.isoformat()} for d in docs]


@router.put("/{case_id}/documents/{doc_id}")
def update_document(case_id: int, doc_id: int, body: DocumentUpdateBody, db: Session = Depends(get_db)):
    doc = document_generation_service.update_document(db, doc_id, body.content)
    if not doc:
        raise HTTPException(status_code=404, detail="문서를 찾을 수 없습니다.")
    return {"id": doc.id, "document_type": doc.document_type, "content": doc.content,
            "version": doc.version}


# === File Upload + OCR ===

@router.post("/{case_id}/upload-document")
async def upload_document(case_id: int, file: UploadFile = File(...), db: Session = Depends(get_db)):
    _get_case_or_404(db, case_id)

    ext = os.path.splitext(file.filename)[1] if file.filename else ""
    stored_name = f"{uuid.uuid4().hex}{ext}"
    file_path = os.path.join(UPLOAD_DIR, stored_name)

    content = await file.read()
    with open(file_path, "wb") as f:
        f.write(content)

    # OCR 실행
    ocr_text = await ocr_provider.extract_text(file_path, file.content_type or "")

    from src.models.uploaded_document import UploadedDocument
    doc = UploadedDocument(
        export_case_id=case_id,
        file_name=file.filename or "unknown",
        file_type=file.content_type,
        file_path=file_path,
        ocr_text=ocr_text,
    )
    db.add(doc)
    db.commit()
    db.refresh(doc)

    return {"id": doc.id, "file_name": doc.file_name, "file_type": doc.file_type,
            "ocr_text": doc.ocr_text, "uploaded_at": doc.uploaded_at.isoformat()}


@router.get("/{case_id}/uploaded-documents")
def get_uploaded_documents(case_id: int, db: Session = Depends(get_db)):
    from src.models.uploaded_document import UploadedDocument
    docs = db.query(UploadedDocument).filter(UploadedDocument.export_case_id == case_id).all()
    return [{"id": d.id, "file_name": d.file_name, "file_type": d.file_type,
             "ocr_text": d.ocr_text, "uploaded_at": d.uploaded_at.isoformat()} for d in docs]


# === Validation ===

@router.post("/{case_id}/validate")
async def validate_case(case_id: int, db: Session = Depends(get_db)):
    case = _get_case_or_404(db, case_id)
    case.status = "review_pending"
    db.commit()
    issues = await validation_service.validate(db, case)
    return [_issue_to_dict(i) for i in issues]


@router.get("/{case_id}/issues")
def get_issues(case_id: int, db: Session = Depends(get_db)):
    issues = validation_service.get_issues(db, case_id)
    return [_issue_to_dict(i) for i in issues]


@router.post("/{case_id}/issues/{issue_id}/fix")
async def fix_issue(case_id: int, issue_id: int, db: Session = Depends(get_db)):
    issue = await validation_service.apply_fix(db, issue_id)
    if not issue:
        raise HTTPException(status_code=404, detail="이슈를 찾을 수 없습니다.")
    return _issue_to_dict(issue)


# === Risk Prediction ===

@router.post("/{case_id}/predict-risk")
def predict_risk(case_id: int, db: Session = Depends(get_db)):
    case = _get_case_or_404(db, case_id)
    result = risk_prediction_service.predict(db, case)
    return result


# === Report ===

@router.post("/{case_id}/generate-report")
async def generate_report(case_id: int, db: Session = Depends(get_db)):
    case = _get_case_or_404(db, case_id)
    report = await report_service.generate_report(db, case)
    await notification_service.notify_review_completed(case_id, case.title, report.risk_level)
    return {"id": report.id, "summary": report.summary, "risk_score": report.risk_score,
            "risk_level": report.risk_level, "final_decision": report.final_decision,
            "report_content": report.report_content, "created_at": report.created_at.isoformat()}


@router.get("/{case_id}/report")
def get_report(case_id: int, db: Session = Depends(get_db)):
    report = report_service.get_report(db, case_id)
    if not report:
        raise HTTPException(status_code=404, detail="보고서가 없습니다.")
    return {"id": report.id, "summary": report.summary, "risk_score": report.risk_score,
            "risk_level": report.risk_level, "final_decision": report.final_decision,
            "report_content": report.report_content, "created_at": report.created_at.isoformat()}


# === Customs History ===

@router.post("/{case_id}/customs-history")
def create_customs_history(case_id: int, data: CustomsHistoryCreate, db: Session = Depends(get_db)):
    _get_case_or_404(db, case_id)
    history_data = data.model_dump()
    # date string -> datetime 변환
    from datetime import datetime
    for field in ["submitted_at", "cleared_at"]:
        if history_data.get(field):
            history_data[field] = datetime.fromisoformat(history_data[field])
    history = history_service.create(db, case_id, history_data)
    return {"id": history.id, "export_case_id": history.export_case_id,
            "actual_duration_days": history.actual_duration_days,
            "has_correction_request": history.has_correction_request,
            "correction_reason": history.correction_reason, "memo": history.memo}


@router.get("/{case_id}/customs-history")
def get_customs_history(case_id: int, db: Session = Depends(get_db)):
    h = history_service.get_by_case(db, case_id)
    if not h:
        return None
    return {"id": h.id, "submitted_at": h.submitted_at.isoformat() if h.submitted_at else None,
            "cleared_at": h.cleared_at.isoformat() if h.cleared_at else None,
            "actual_duration_days": h.actual_duration_days,
            "has_correction_request": h.has_correction_request,
            "correction_reason": h.correction_reason, "rejected": h.rejected, "memo": h.memo}


# === Template Search ===

@router.get("/templates/search")
def search_templates(import_country: str = None, hs_code: str = None, item_name: str = None, db: Session = Depends(get_db)):
    cases = export_case_service.search_templates(db, import_country, hs_code, item_name)
    return [_case_to_dict(c) for c in cases]


# === Helpers ===

def _get_case_or_404(db: Session, case_id: int):
    case = export_case_service.get_by_id(db, case_id)
    if not case:
        raise HTTPException(status_code=404, detail="수출 건을 찾을 수 없습니다.")
    return case


def _case_to_dict(case):
    return {
        "id": case.id, "title": case.title, "export_country": case.export_country,
        "import_country": case.import_country, "item_name": case.item_name,
        "hs_code": case.hs_code, "product_description": case.product_description,
        "quantity": case.quantity, "unit": case.unit, "total_price": case.total_price,
        "currency": case.currency, "origin_country": case.origin_country,
        "transport_mode": case.transport_mode, "departure_port": case.departure_port,
        "arrival_port": case.arrival_port, "exporter_info": case.exporter_info,
        "importer_info": case.importer_info, "notes": case.notes, "status": case.status,
        "created_at": case.created_at.isoformat() if case.created_at else None,
        "updated_at": case.updated_at.isoformat() if case.updated_at else None,
    }


def _issue_to_dict(issue):
    return {
        "id": issue.id, "export_case_id": issue.export_case_id,
        "document_id": issue.document_id, "severity": issue.severity,
        "issue_type": issue.issue_type, "message": issue.message,
        "evidence": issue.evidence, "suggestion": issue.suggestion,
        "auto_fixable": issue.auto_fixable, "resolved": issue.resolved,
    }
