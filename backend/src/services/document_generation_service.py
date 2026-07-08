import json
from sqlalchemy.orm import Session
from typing import List
from src.models.export_case import ExportCase
from src.models.generated_document import GeneratedDocument
from src.providers.ai_provider import AIProvider


class DocumentGenerationService:

    def __init__(self, ai_provider: AIProvider):
        self.ai_provider = ai_provider

    async def generate_documents(self, db: Session, case: ExportCase, document_types: List[str] = None) -> List[GeneratedDocument]:
        """수출 건 정보 기반 서류 초안 생성"""
        if not document_types:
            document_types = ["commercial_invoice", "packing_list"]

        context = {
            "case_id": str(case.id),
            "title": case.title,
            "export_country": case.export_country,
            "import_country": case.import_country,
            "item_name": case.item_name,
            "hs_code": case.hs_code or "",
            "product_description": case.product_description or "",
            "quantity": case.quantity or 0,
            "unit": case.unit or "",
            "total_price": case.total_price or 0,
            "currency": case.currency or "USD",
            "origin_country": case.origin_country or "",
            "transport_mode": case.transport_mode or "",
            "departure_port": case.departure_port or "",
            "arrival_port": case.arrival_port or "",
            "exporter_info": json.loads(case.exporter_info) if case.exporter_info else {},
            "importer_info": json.loads(case.importer_info) if case.importer_info else {},
            "created_at": case.created_at.strftime("%Y-%m-%d") if case.created_at else "",
        }

        generated = []
        for doc_type in document_types:
            content = await self.ai_provider.generate_document(doc_type, context)

            # 기존 문서가 있으면 버전 업
            existing = db.query(GeneratedDocument).filter(
                GeneratedDocument.export_case_id == case.id,
                GeneratedDocument.document_type == doc_type
            ).first()

            if existing:
                existing.content = content
                existing.version += 1
                db.commit()
                db.refresh(existing)
                generated.append(existing)
            else:
                doc = GeneratedDocument(
                    export_case_id=case.id,
                    document_type=doc_type,
                    content=content,
                    version=1,
                )
                db.add(doc)
                db.commit()
                db.refresh(doc)
                generated.append(doc)

        return generated

    def get_documents(self, db: Session, case_id: int) -> List[GeneratedDocument]:
        return db.query(GeneratedDocument).filter(
            GeneratedDocument.export_case_id == case_id
        ).all()

    def update_document(self, db: Session, doc_id: int, content: str) -> GeneratedDocument:
        doc = db.query(GeneratedDocument).filter(GeneratedDocument.id == doc_id).first()
        if doc:
            doc.content = content
            doc.version += 1
            db.commit()
            db.refresh(doc)
        return doc
