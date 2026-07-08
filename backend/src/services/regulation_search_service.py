from sqlalchemy.orm import Session
from typing import List
from src.models.export_case import ExportCase
from src.models.required_document import RequiredDocument
from src.providers.regulation_search_provider import RegulationSearchProvider


class RegulationSearchService:

    def __init__(self, search_provider: RegulationSearchProvider):
        self.search_provider = search_provider

    async def recommend_documents(self, db: Session, case: ExportCase) -> List[RequiredDocument]:
        """수출 건 정보 기반 필요 서류 추천"""
        # 기존 추천 삭제
        db.query(RequiredDocument).filter(RequiredDocument.export_case_id == case.id).delete()
        db.commit()

        # Provider를 통해 필요 서류 조회
        docs = await self.search_provider.get_required_documents(
            export_country=case.export_country,
            import_country=case.import_country,
            item_category=case.item_name,
            hs_code=case.hs_code or "",
        )

        required_docs = []
        for doc in docs:
            rd = RequiredDocument(
                export_case_id=case.id,
                document_type=doc["document_type"],
                required=doc.get("required", True),
                reason=doc.get("reason", ""),
                regulation_reference=doc.get("regulation_reference", ""),
            )
            db.add(rd)
            required_docs.append(rd)

        db.commit()
        for rd in required_docs:
            db.refresh(rd)

        return required_docs

    def get_required_documents(self, db: Session, case_id: int) -> List[RequiredDocument]:
        return db.query(RequiredDocument).filter(RequiredDocument.export_case_id == case_id).all()

    async def search_regulations(self, import_country: str, item_category: str, hs_code: str):
        return await self.search_provider.search_regulations(import_country, item_category, hs_code)
