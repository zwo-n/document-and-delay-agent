from sqlalchemy import Column, Integer, String, ForeignKey, Text, DateTime
from datetime import datetime
from src.models.database import Base


class UploadedDocument(Base):
    __tablename__ = "uploaded_documents"

    id = Column(Integer, primary_key=True, index=True)
    export_case_id = Column(Integer, ForeignKey("export_cases.id"), nullable=False)
    file_name = Column(String(255), nullable=False)
    file_type = Column(String(50))
    file_path = Column(String(500), nullable=False)
    ocr_text = Column(Text)
    uploaded_at = Column(DateTime, default=datetime.utcnow)
