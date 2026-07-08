from sqlalchemy.orm import Session
from typing import Optional
from src.models.export_case import ExportCase
from src.models.customs_history import CustomsHistory


class HistoryService:

    def create(self, db: Session, case_id: int, data: dict) -> CustomsHistory:
        """통관 결과 저장"""
        history = CustomsHistory(export_case_id=case_id, **data)
        db.add(history)

        # 수출 건 상태 업데이트
        case = db.query(ExportCase).filter(ExportCase.id == case_id).first()
        if case:
            case.status = "customs_cleared"

        db.commit()
        db.refresh(history)
        return history

    def get_by_case(self, db: Session, case_id: int) -> Optional[CustomsHistory]:
        return db.query(CustomsHistory).filter(
            CustomsHistory.export_case_id == case_id
        ).first()

    def get_similar_histories(self, db: Session, import_country: str, hs_code: str):
        """유사 건 이력 검색"""
        hs_prefix = hs_code[:4] if hs_code else ""
        query = db.query(CustomsHistory).join(ExportCase)
        if import_country:
            query = query.filter(ExportCase.import_country == import_country)
        if hs_prefix:
            query = query.filter(ExportCase.hs_code.like(f"{hs_prefix}%"))
        return query.order_by(CustomsHistory.created_at.desc()).limit(10).all()
