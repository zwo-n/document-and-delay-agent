"""
AI Provider Interface

AWS 매핑: Amazon Bedrock Foundation Models
- 문서 작성, 검토 설명 생성, 수정 제안 등에 사용
- Amazon Bedrock Guardrails로 안전한 응답 제어
"""
from abc import ABC, abstractmethod
from typing import Dict, Any


class AIProvider(ABC):
    """AI 서비스 추상 인터페이스. 나중에 Amazon Bedrock으로 교체 가능."""

    @abstractmethod
    async def generate_document(self, document_type: str, context: Dict[str, Any]) -> str:
        """수출 정보 기반으로 서류 초안 생성"""
        pass

    @abstractmethod
    async def analyze_document(self, document_content: str, rules: list) -> Dict[str, Any]:
        """서류 내용 분석 및 검토"""
        pass

    @abstractmethod
    async def generate_suggestion(self, issue: Dict[str, Any]) -> str:
        """검토 결과 기반 수정 제안 생성"""
        pass

    @abstractmethod
    async def generate_report_summary(self, case_data: Dict[str, Any], issues: list) -> str:
        """검토 보고서 요약 생성"""
        pass
