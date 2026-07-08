from sqlalchemy import Column, Integer, String, Float, DateTime, Text
from datetime import datetime
from src.models.database import Base


class ExportCase(Base):
    __tablename__ = "export_cases"

    id = Column(Integer, primary_key=True, index=True)
    title = Column(String(200), nullable=False)
    export_country = Column(String(100), nullable=False)
    import_country = Column(String(100), nullable=False)
    item_name = Column(String(200), nullable=False)
    hs_code = Column(String(20))
    product_description = Column(Text)
    quantity = Column(Integer)
    unit = Column(String(50))
    total_price = Column(Float)
    currency = Column(String(10))
    origin_country = Column(String(100))
    transport_mode = Column(String(50))
    departure_port = Column(String(100))
    arrival_port = Column(String(100))
    exporter_info = Column(Text)  # JSON string
    importer_info = Column(Text)  # JSON string
    notes = Column(Text)
    status = Column(String(50), default="draft")
    # status: draft, review_pending, review_completed, needs_correction, customs_cleared
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)
