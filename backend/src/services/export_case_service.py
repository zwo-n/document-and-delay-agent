from sqlalchemy.orm import Session
from typing import List, Optional
from src.models.export_case import ExportCase


class ExportCaseService:

    def create(self, db: Session, data: dict) -> ExportCase:
        case = ExportCase(**data)
        db.add(case)
        db.commit()
        db.refresh(case)
        return case

    def get_all(self, db: Session) -> List[ExportCase]:
        return db.query(ExportCase).order_by(ExportCase.created_at.desc()).all()

    def get_by_id(self, db: Session, case_id: int) -> Optional[ExportCase]:
        return db.query(ExportCase).filter(ExportCase.id == case_id).first()

    def update(self, db: Session, case_id: int, data: dict) -> Optional[ExportCase]:
        case = self.get_by_id(db, case_id)
        if not case:
            return None
        for key, value in data.items():
            if value is not None:
                setattr(case, key, value)
        db.commit()
        db.refresh(case)
        return case

    def update_status(self, db: Session, case_id: int, status: str) -> Optional[ExportCase]:
        return self.update(db, case_id, {"status": status})

    def search_templates(self, db: Session, import_country: str = None, hs_code: str = None, item_name: str = None) -> List[ExportCase]:
        """과거 통관 완료 건 검색 (템플릿 재사용)"""
        query = db.query(ExportCase).filter(ExportCase.status == "customs_cleared")
        if import_country:
            query = query.filter(ExportCase.import_country == import_country)
        if hs_code:
            query = query.filter(ExportCase.hs_code.like(f"{hs_code[:4]}%"))
        if item_name:
            query = query.filter(ExportCase.item_name.contains(item_name))
        return query.order_by(ExportCase.created_at.desc()).limit(10).all()
