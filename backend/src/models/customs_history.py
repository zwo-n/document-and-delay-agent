from sqlalchemy import Column, Integer, String, Boolean, ForeignKey, Text, DateTime
from datetime import datetime
from src.models.database import Base


class CustomsHistory(Base):
    __tablename__ = "customs_histories"

    id = Column(Integer, primary_key=True, index=True)
    export_case_id = Column(Integer, ForeignKey("export_cases.id"), nullable=False)
    submitted_at = Column(DateTime)
    cleared_at = Column(DateTime)
    actual_duration_days = Column(Integer)
    has_correction_request = Column(Boolean, default=False)
    correction_reason = Column(Text)
    rejected = Column(Boolean, default=False)
    final_document_path = Column(String(500))
    memo = Column(Text)
    created_at = Column(DateTime, default=datetime.utcnow)
