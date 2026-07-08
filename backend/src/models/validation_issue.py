from sqlalchemy import Column, Integer, String, Boolean, ForeignKey, Text
from src.models.database import Base


class ValidationIssue(Base):
    __tablename__ = "validation_issues"

    id = Column(Integer, primary_key=True, index=True)
    export_case_id = Column(Integer, ForeignKey("export_cases.id"), nullable=False)
    document_id = Column(Integer, nullable=True)  # references generated_documents.id
    severity = Column(String(20), nullable=False)  # high, medium, low
    issue_type = Column(String(100), nullable=False)
    message = Column(Text, nullable=False)
    evidence = Column(Text)
    suggestion = Column(Text)
    auto_fixable = Column(Boolean, default=False)
    resolved = Column(Boolean, default=False)
