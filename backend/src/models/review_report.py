from sqlalchemy import Column, Integer, String, Float, ForeignKey, Text, DateTime
from datetime import datetime
from src.models.database import Base


class ReviewReport(Base):
    __tablename__ = "review_reports"

    id = Column(Integer, primary_key=True, index=True)
    export_case_id = Column(Integer, ForeignKey("export_cases.id"), nullable=False)
    summary = Column(Text)
    risk_score = Column(Float)
    risk_level = Column(String(20))  # low, medium, high
    final_decision = Column(String(50))  # submittable, needs_correction, not_ready
    report_content = Column(Text)  # Full report in markdown
    created_at = Column(DateTime, default=datetime.utcnow)
