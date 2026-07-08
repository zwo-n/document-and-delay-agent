"""
Mock OCR Provider - 로컬 개발/데모용

실제 배포 시 Amazon Textract Provider로 교체.
교체 방법: TextractOCRProvider 클래스를 만들어 OCRProvider를 구현하고,
boto3 client로 textract.analyze_document()를 호출.
"""
from typing import Dict, Any
from src.providers.ocr_provider import OCRProvider


class MockOCRProvider(OCRProvider):

    async def extract_text(self, file_path: str, file_type: str) -> str:
        """Mock: 파일 경로 기반으로 샘플 OCR 텍스트 반환"""
        return (
            f"[Mock OCR Result for: {file_path}]\n\n"
            "COMMERCIAL INVOICE\n"
            "Invoice No: INV-2026-001\n"
            "Date: 2026-01-15\n\n"
            "Exporter: ABC Trading Co., Ltd.\n"
            "123 Export Street, Seoul, Korea\n\n"
            "Importer: XYZ Import Inc.\n"
            "456 Import Avenue, Tokyo, Japan\n\n"
            "Item: Cosmetic Cream (Moisturizing)\n"
            "HS Code: 3304.99\n"
            "Quantity: 1000 units\n"
            "Unit Price: USD 15.00\n"
            "Total: USD 15,000.00\n"
            "Origin: Republic of Korea\n"
        )

    async def extract_structured_data(self, file_path: str, file_type: str) -> Dict[str, Any]:
        """Mock: 구조화된 데이터 반환"""
        return {
            "document_type": "commercial_invoice",
            "fields": {
                "invoice_number": "INV-2026-001",
                "date": "2026-01-15",
                "exporter_name": "ABC Trading Co., Ltd.",
                "importer_name": "XYZ Import Inc.",
                "item_name": "Cosmetic Cream (Moisturizing)",
                "hs_code": "3304.99",
                "quantity": 1000,
                "unit_price": 15.00,
                "total_price": 15000.00,
                "currency": "USD",
                "origin_country": "Republic of Korea",
            },
            "tables": [],
            "confidence": 0.92,
        }
