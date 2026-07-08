from sqlalchemy import Column, Integer, String, Boolean, ForeignKey, Text
from src.models.database import Base


class RequiredDocument(Base):
    __tablename__ = "required_documents"

    id = Column(Integer, primary_key=True, index=True)
    export_case_id = Column(Integer, ForeignKey("export_cases.id"), nullable=False)
    document_type = Column(String(100), nullable=False)
    required = Column(Boolean, default=True)
    reason = Column(Text)
    regulation_reference = Column(Text)
