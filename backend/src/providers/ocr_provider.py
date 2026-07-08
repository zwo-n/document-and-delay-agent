"""
OCR Provider Interface

AWS 매핑: Amazon Textract
- 업로드된 PDF/이미지에서 텍스트 추출
- 구조화된 문서 데이터 파싱
"""
from abc import ABC, abstractmethod
from typing import Dict, Any


class OCRProvider(ABC):
    """OCR 서비스 추상 인터페이스. 나중에 Amazon Textract로 교체 가능."""

    @abstractmethod
    async def extract_text(self, file_path: str, file_type: str) -> str:
        """파일에서 텍스트 추출"""
        pass

    @abstractmethod
    async def extract_structured_data(self, file_path: str, file_type: str) -> Dict[str, Any]:
        """파일에서 구조화된 데이터 추출 (테이블, 필드 등)"""
        pass
