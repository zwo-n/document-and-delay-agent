from sqlalchemy import Column, Integer, String, ForeignKey, Text, DateTime
from datetime import datetime
from src.models.database import Base


class GeneratedDocument(Base):
    __tablename__ = "generated_documents"

    id = Column(Integer, primary_key=True, index=True)
    export_case_id = Column(Integer, ForeignKey("export_cases.id"), nullable=False)
    document_type = Column(String(100), nullable=False)
    content = Column(Text, nullable=False)  # JSON string of document content
    version = Column(Integer, default=1)
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)
