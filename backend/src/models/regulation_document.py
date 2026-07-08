from sqlalchemy import Column, Integer, String, Text, DateTime
from datetime import datetime
from src.models.database import Base


class RegulationDocument(Base):
    __tablename__ = "regulation_documents"

    id = Column(Integer, primary_key=True, index=True)
    country = Column(String(100), nullable=False)
    item_category = Column(String(100))
    hs_code_prefix = Column(String(10))
    title = Column(String(300), nullable=False)
    content = Column(Text, nullable=False)
    source = Column(String(300))
    updated_at = Column(DateTime, default=datetime.utcnow)
